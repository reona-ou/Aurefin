package dev.aurefin.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import coil3.SingletonImageLoader
import dev.aurefin.core.designsystem.AurefinTextInputFocus
import dev.aurefin.core.designsystem.createAurefinWindowIconPainter
import dev.aurefin.core.image.AurefinImageLoaderFactory
import dev.aurefin.core.image.MemoryTrimLevel
import dev.aurefin.core.image.create
import dev.aurefin.core.player.WindowsHwndHelper
import dev.aurefin.core.player.WindowsTabletModeObserver
import dev.aurefin.desktop.update.AurefinBuildInfo
import dev.aurefin.shared.AurefinApp
import org.jetbrains.skiko.SkikoProperties
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import java.awt.Dimension
import java.awt.EventQueue
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.event.WindowStateListener
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

private val VALID_RENDER_APIS = setOf("DIRECT3D", "OPENGL", "SOFTWARE")

/**
 * Parses `<API>|<appVersion>` from `render-api.override`.
 * Legacy unversioned files (e.g. plain `OPENGL`) or overrides written by an older Aurefin release
 * return `null` so upgrades automatically retry hardware `DIRECT3D` instead of staying pinned to
 * `OPENGL` forever after a single historical unclean exit.
 */
internal fun parseVersionedRenderApiOverride(raw: String?, currentVersion: String): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    val parts = trimmed.split('|', limit = 2)
    if (parts.size != 2) return null
    val api = parts[0].trim().uppercase(Locale.US)
    val savedVersion = parts[1].trim()
    if (api !in VALID_RENDER_APIS || savedVersion != currentVersion.trim()) return null
    return api
}

internal fun formatVersionedRenderApiOverride(api: String, currentVersion: String): String =
    "${api.trim().uppercase(Locale.US)}|${currentVersion.trim()}"

private object DesktopRenderApiGuard {
    private val appDataDir: Path by lazy {
        val localAppData = System.getenv("LOCALAPPDATA")?.takeIf { it.isNotBlank() }
        if (localAppData != null) {
            Paths.get(localAppData, "Aurefin")
        } else {
            Paths.get(System.getProperty("user.home"), ".aurefin")
        }
    }
    private val lockFile: Path by lazy { appDataDir.resolve("render-session.lock") }
    private val fallbackFile: Path by lazy { appDataDir.resolve("render-api.override") }

    fun resolveAndArm(currentVersion: String = AurefinBuildInfo.version): String {
        val explicit = System.getProperty("aurefin.renderApi")
            ?.trim()?.uppercase(Locale.US)?.takeIf { it in VALID_RENDER_APIS }
            ?: System.getenv("SKIKO_RENDER_API")
                ?.trim()?.uppercase(Locale.US)?.takeIf { it in VALID_RENDER_APIS }
            ?: System.getProperty("skiko.renderApi")
                ?.trim()?.uppercase(Locale.US)?.takeIf { it in VALID_RENDER_APIS }

        val rawOverride = runCatching {
            if (Files.isRegularFile(fallbackFile)) Files.readString(fallbackFile) else null
        }.getOrNull()
        val savedOverride = parseVersionedRenderApiOverride(rawOverride, currentVersion)
        if (rawOverride != null && savedOverride == null) {
            runCatching { Files.deleteIfExists(fallbackFile) }
        }

        var chosen = explicit ?: savedOverride ?: "DIRECT3D"

        // If the previous process exited abnormally (e.g., native Intel D3D12 driver crash
        // bypassing shutdown hooks), step down automatically to a safer Skiko backend.
        val previousUncleanApi = runCatching {
            if (Files.isRegularFile(lockFile)) {
                Files.readString(lockFile).trim().uppercase(Locale.US).takeIf { it in VALID_RENDER_APIS }
            } else {
                null
            }
        }.getOrNull()

        if (previousUncleanApi != null && explicit == null) {
            val nextFallback = when (previousUncleanApi) {
                "DIRECT3D" -> "OPENGL"
                "OPENGL" -> "SOFTWARE"
                else -> "SOFTWARE"
            }
            System.err.println(
                "[Aurefin][render-guard] Detected unclean shutdown under $previousUncleanApi; " +
                    "falling back to $nextFallback for v$currentVersion. Pass -Daurefin.renderApi=DIRECT3D to retry hardware D3D12.",
            )
            chosen = nextFallback
            runCatching {
                Files.createDirectories(appDataDir)
                Files.writeString(fallbackFile, formatVersionedRenderApiOverride(chosen, currentVersion))
            }
        }

        System.setProperty("skiko.renderApi", chosen)
        runCatching {
            Files.createDirectories(appDataDir)
            Files.writeString(lockFile, chosen)
        }
        return chosen
    }

    fun markCleanExit() {
        runCatching { Files.deleteIfExists(lockFile) }
    }
}

private fun scheduleExitForceWatchdog(graceMs: Long = 2_500L) {
    thread(isDaemon = true, name = "Aurefin-Exit-Watchdog") {
        Thread.sleep(graceMs)
        Runtime.getRuntime().halt(0)
    }
}

private fun requestGracefulExit(
    ownerWindow: java.awt.Window?,
    container: AppContainer,
    exitApplication: () -> Unit,
) {
    ownerWindow?.let { win ->
        WindowsHwndHelper.hideOwnedOverlayForOwner(win)
        WindowsHwndHelper.hideOverlayNative(win)
    }
    DesktopRenderApiGuard.markCleanExit()
    // Ensure lingering non-daemon HTTP/AWT threads can never leave Aurefin.exe running as an
    // invisible zombie background process after the user closes the window.
    scheduleExitForceWatchdog()
    container.close()
    exitApplication()
}

private fun startEdtStallWatchdog() {
    thread(isDaemon = true, name = "Aurefin-EDT-Watchdog") {
        var edtThread: Thread? = null
        while (true) {
            Thread.sleep(25)
            val latch = CountDownLatch(1)
            val startNs = System.nanoTime()
            EventQueue.invokeLater {
                if (edtThread == null) edtThread = Thread.currentThread()
                latch.countDown()
            }
            if (!latch.await(24, TimeUnit.MILLISECONDS)) {
                val sampleStack = edtThread?.stackTrace
                    ?.take(12)
                    ?.joinToString(" <- ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
                    ?: "unknown"
                latch.await(2000, TimeUnit.MILLISECONDS)
                val stallMs = (System.nanoTime() - startNs) / 1_000_000L
                println("[PERF][EDT-STALL] t=${System.currentTimeMillis() % 100000}ms stall=${stallMs}ms | $sampleStack")
                System.out.flush()
            }
        }
    }
}

fun main() {
    val startupT0Ns = System.nanoTime()
    // Runtime defense-in-depth: skip Compose Desktop's WindowsLookAndFeel init so Java2D
    // Win32FontManager.populateFontFileNameMap0 never scans system/user font directories on EDT.
    if (System.getProperty("aurefin.enableSwingGlobals") != "true") {
        System.setProperty("compose.application.configure.swing.globals", "false")
    }
    val logStartup = System.getProperty("aurefin.debug.startup") == "true"
    val aotTrainingMode = System.getProperty("aurefin.aot.trainingMode") == "true"
    fun markStartup(stage: String) {
        if (logStartup) {
            val elapsedMs = (System.nanoTime() - startupT0Ns) / 1_000_000L
            println("[Aurefin][STARTUP] +${elapsedMs}ms $stage")
        }
    }

    // Resolve Skiko render backend (supports -Daurefin.renderApi=DIRECT3D|OPENGL|SOFTWARE and
    // automatic fallback after a native driver crash) before touching SkikoProperties.
    // Skip lock/override file writes during isolated AOT training runs.
    val resolvedRenderApi = if (aotTrainingMode) {
        val explicit = System.getProperty("aurefin.renderApi")?.trim()?.uppercase(Locale.US)
            ?: System.getProperty("skiko.renderApi")?.trim()?.uppercase(Locale.US)
            ?: "DIRECT3D"
        System.setProperty("skiko.renderApi", explicit)
        explicit
    } else {
        DesktopRenderApiGuard.resolveAndArm().also {
            Runtime.getRuntime().addShutdownHook(
                Thread { DesktopRenderApiGuard.markCleanExit() },
            )
        }
    }
    if (System.getProperty("aurefin.debug.perf") == "true") {
        startEdtStallWatchdog()
    }
    markStartup("main_enter")

    // Dispatch SQLite snapshot + typography warmup immediately before touching SkikoProperties or AWT.
    val container = AppContainer(trainingMode = aotTrainingMode)
    container.warmUpAsync(startupT0Ns = startupT0Ns)
    markStartup("container_warmup_dispatched")

    SingletonImageLoader.setSafe { context ->
        AurefinImageLoaderFactory.create(context = context)
    }
    println(
        "[Aurefin] startup version=${AurefinBuildInfo.version} target=${AurefinBuildInfo.platformArch} " +
            "os=${System.getProperty("os.name")} arch=${System.getProperty("os.arch")} " +
            "java=${System.getProperty("java.version")} skiko.renderApi=$resolvedRenderApi " +
            "vsync=${SkikoProperties.vsyncEnabled}",
    )
    val defaultWindowSize = runCatching {
        val workArea = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        val w = minOf(1360, (workArea.width * 0.90).toInt()).coerceAtLeast(540)
        val h = minOf(860, (workArea.height * 0.90).toInt()).coerceAtLeast(600)
        DpSize(w.dp, h.dp)
    }.getOrElse { DpSize(1200.dp, 740.dp) }

    application {
        val windowState = rememberWindowState(
            size = defaultWindowSize,
            position = if (aotTrainingMode) {
                WindowPosition(x = (-3200).dp, y = (-3200).dp)
            } else {
                WindowPosition.Aligned(androidx.compose.ui.Alignment.Center)
            },
        )
        val windowIcon = remember { createAurefinWindowIconPainter() }
        val searchFocusRequester = remember { FocusRequester() }
        // Holder state objects (not `remember { null }` local vars): a recomposition of this
        // content lambda (e.g. on fullscreen toggle) must never wipe handlers registered by children.
        val backHandler = remember { mutableStateOf<(() -> Boolean)?>(null) }
        val activeKeyHandler = remember { mutableStateOf<((KeyEvent) -> Boolean)?>(null) }
        val globalSearchShortcut = remember { mutableStateOf<(() -> Unit)?>(null) }
        var isFullscreen by remember { mutableStateOf(false) }
        val setFullscreenAction = remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
        val mainWindowRef = remember { mutableStateOf<java.awt.Window?>(null) }

        Window(
            onCloseRequest = {
                requestGracefulExit(
                    ownerWindow = mainWindowRef.value,
                    container = container,
                    exitApplication = ::exitApplication,
                )
            },
            state = windowState,
            title = "Aurefin",
            icon = windowIcon,
            onPreviewKeyEvent = { event ->
                if (activeKeyHandler.value?.invoke(event) == true) {
                    true
                } else if (event.type == KeyEventType.KeyDown) {
                    when {
                        event.key == Key.Escape -> backHandler.value?.invoke() ?: false
                        event.isAltPressed && event.key == Key.DirectionLeft -> backHandler.value?.invoke() ?: false
                        event.key == Key.F11 -> {
                            setFullscreenAction.value?.invoke(!isFullscreen)
                            true
                        }
                        event.isCtrlPressed && event.key == Key.K -> {
                            val launchGlobal = globalSearchShortcut.value
                            if (launchGlobal != null) {
                                launchGlobal()
                            } else {
                                runCatching { searchFocusRequester.requestFocus() }
                            }
                            true
                        }
                        event.key == Key.Slash && !event.isCtrlPressed && !event.isAltPressed &&
                            activeKeyHandler.value == null && !AurefinTextInputFocus.isAnyFocused() -> {
                            val launchGlobal = globalSearchShortcut.value
                            if (launchGlobal != null) {
                                launchGlobal()
                            } else {
                                runCatching { searchFocusRequester.requestFocus() }
                            }
                            true
                        }
                        else -> false
                    }
                } else {
                    false
                }
            },
        ) {
            val windowScope = rememberCoroutineScope()
            val isWindowsOs = remember {
                System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)
            }
            var isMaximized by remember(window) {
                mutableStateOf((window.extendedState and Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH)
            }
            // Start enabled on Windows so Frame 0 already reserves the 34dp titlebar height without
            // triggering an extra full-tree relayout once the Win32 subclass installs.
            var customFrameInstalled by remember(window) { mutableStateOf(isWindowsOs) }
            DisposableEffect(window, container) {
                var minimizeTrimJob: Job? = null
                val listener = WindowStateListener { event ->
                    isMaximized = (event.newState and Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH ||
                        WindowsHwndHelper.isWindowMaximized(window)
                    val isIconified = (event.newState and Frame.ICONIFIED) != 0
                    if (isIconified) {
                        minimizeTrimJob?.cancel()
                        minimizeTrimJob = windowScope.launch {
                            delay(10_000L)
                            val stillIconified = (window.extendedState and Frame.ICONIFIED) != 0
                            if (stillIconified && !container.isActivelyPlaying()) {
                                container.dispatchMemoryTrim(MemoryTrimLevel.BACKGROUND)
                                // Give Compose a beat to clear Coil/parked tabs, then nudge G1GC off-EDT
                                // so Skia off-heap Bitmap Cleaners run and freed heap regions uncommit.
                                delay(250L)
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                    System.gc()
                                    WindowsHwndHelper.trimProcessWorkingSet()
                                }
                            }
                        }
                    } else {
                        minimizeTrimJob?.cancel()
                        minimizeTrimJob = null
                    }
                }
                window.addWindowStateListener(listener)
                onDispose {
                    minimizeTrimJob?.cancel()
                    window.removeWindowStateListener(listener)
                }
            }
            val applyFullscreen = remember(window, windowState) {
                { full: Boolean ->
                    if (full != isFullscreen) {
                        val handledNatively = WindowsHwndHelper.setBorderlessFullscreen(window, full)
                        if (!handledNatively) {
                            windowState.placement = if (full) {
                                WindowPlacement.Fullscreen
                            } else {
                                WindowPlacement.Floating
                            }
                        }
                        isFullscreen = full
                    }
                }
            }
            setFullscreenAction.value = applyFullscreen

            LaunchedEffect(window) {
                markStartup("window_first_effect")
                mainWindowRef.value = window
                window.minimumSize = Dimension(540, 600)
                // Paint the native AWT frame & content pane dark once so Windows WM_ERASEBKGND never
                // flashes a white box during maximize/restore before Skiko & MpvRenderCanvas catch up.
                val darkWindowBg = java.awt.Color(0x0E, 0x10, 0x15)
                window.background = darkWindowBg
                window.rootPane.background = darkWindowBg
                window.layeredPane.background = darkWindowBg
                window.contentPane.background = darkWindowBg
                WindowsHwndHelper.applyImmersiveDarkTitleBar(window, dark = true)
                // Single consolidated Win32 hook pass (includes WM_ERASEBKGND swallow + dark brush +
                // clip flags + custom borderless frame) before Frame 0 paint.
                val frameOk = WindowsHwndHelper.applyFladderCustomFrame(
                    window = window,
                    titleBarHeightDp = DESKTOP_TITLE_BAR_HEIGHT_DP,
                    captionButtonsWidthDp = DESKTOP_CAPTION_BUTTONS_WIDTH_DP,
                )
                if (!frameOk && isWindowsOs) {
                    WindowsHwndHelper.applyAntiFlickerFrameFix(window)
                }
                customFrameInstalled = frameOk
                // Wait until Compose applies the initial WindowState DpSize and presents Frame 0.
                kotlinx.coroutines.yield()
                androidx.compose.runtime.withFrameNanos { }
                markStartup("frame0_presented")
                container.onFirstFrameRendered()

                val scaleX = window.graphicsConfiguration?.defaultTransform?.scaleX ?: 1.0
                val physW = (window.width * scaleX).toInt()
                val physH = (window.height * scaleX).toInt()
                println(
                    "[Aurefin] active ComposeWindow renderApi=${window.renderApi} " +
                        "logicalSize=${window.width}x${window.height} physicalSize=${physW}x${physH} dpiScale=$scaleX",
                )

                val aotExitMs = System.getProperty("aurefin.aot.trainingExitMs")?.toLongOrNull()
                if (aotExitMs != null && aotExitMs > 0L) {
                    delay(aotExitMs)
                    println("[Aurefin] AOT training window elapsed (${aotExitMs}ms), exiting cleanly to finalize cache")
                    container.close()
                    exitApplication()
                    return@LaunchedEffect
                }

                // Defer non-Frame-0 Win32 setup (tablet mode polling + touch press-and-hold flags)
                // until after Frame 0 is on screen, then re-attach SkiaLayer child subclass once.
                WindowsTabletModeObserver.startMonitoring()
                WindowsHwndHelper.disableWindowsPressAndHold(window)
                delay(400L)
                WindowsHwndHelper.disableWindowsPressAndHold(window)
                if (WindowsHwndHelper.applyFladderCustomFrame(
                        window = window,
                        titleBarHeightDp = DESKTOP_TITLE_BAR_HEIGHT_DP,
                        captionButtonsWidthDp = DESKTOP_CAPTION_BUTTONS_WIDTH_DP,
                    )
                ) {
                    customFrameInstalled = true
                }
            }

            val platformHost = remember(window) { DesktopAurefinPlatformHost(window) }

            AurefinApp(
                container = container,
                platformHost = platformHost,
                isFullscreen = isFullscreen,
                onSetFullscreen = applyFullscreen,
                searchFocusRequester = searchFocusRequester,
                onRegisterBackHandler = { handler -> backHandler.value = handler },
                onRegisterKeyEventHandler = { handler -> activeKeyHandler.value = handler },
                onRegisterGlobalSearchShortcut = { handler -> globalSearchShortcut.value = handler },
                onExitApplication = {
                    requestGracefulExit(
                        ownerWindow = window,
                        container = container,
                        exitApplication = ::exitApplication,
                    )
                },
                windowTitleBar = if (customFrameInstalled) {
                    { isPlayerActive ->
                        AurefinDesktopTitleBar(
                            title = "Aurefin",
                            iconPainter = windowIcon,
                            isMaximized = isMaximized,
                            isPlayerActive = isPlayerActive,
                            onMinimize = { WindowsHwndHelper.minimizeWindow(window) },
                            onToggleMaximize = {
                                WindowsHwndHelper.toggleMaximizeWindow(window)
                            },
                            onClose = {
                                requestGracefulExit(
                                    ownerWindow = window,
                                    container = container,
                                    exitApplication = ::exitApplication,
                                )
                            },
                        )
                    }
                } else {
                    null
                },
            )
        }
    }
}
