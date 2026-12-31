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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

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
    val logStartup = System.getProperty("aurefin.debug.startup") == "true"
    fun markStartup(stage: String) {
        if (logStartup) {
            val elapsedMs = (System.nanoTime() - startupT0Ns) / 1_000_000L
            println("[Aurefin][STARTUP] +${elapsedMs}ms $stage")
        }
    }

    // Enforce Direct3D 12 Skiko pipeline on Windows unless explicitly overridden
    if (System.getProperty("skiko.renderApi").isNullOrBlank()) {
        System.setProperty("skiko.renderApi", "DIRECT3D")
    }
    if (System.getProperty("aurefin.debug.perf") == "true") {
        startEdtStallWatchdog()
    }
    markStartup("main_enter")
    println(
        "[Aurefin] startup version=${AurefinBuildInfo.version} target=${AurefinBuildInfo.platformArch} " +
            "os=${System.getProperty("os.name")} arch=${System.getProperty("os.arch")} " +
            "java=${System.getProperty("java.version")} skiko.renderApi=${SkikoProperties.renderApi} " +
            "vsync=${SkikoProperties.vsyncEnabled}",
    )

    SingletonImageLoader.setSafe { context ->
        AurefinImageLoaderFactory.create(context = context)
    }

    val container = AppContainer()
    container.warmUpAsync()
    markStartup("container_warmup_dispatched")
    val defaultWindowSize = runCatching {
        val workArea = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        val w = minOf(1360, (workArea.width * 0.90).toInt()).coerceAtLeast(540)
        val h = minOf(860, (workArea.height * 0.90).toInt()).coerceAtLeast(600)
        DpSize(w.dp, h.dp)
    }.getOrElse { DpSize(1200.dp, 740.dp) }

    application {
        val windowState = rememberWindowState(
            size = defaultWindowSize,
            position = WindowPosition.Aligned(androidx.compose.ui.Alignment.Center),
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
                mainWindowRef.value?.let { win ->
                    WindowsHwndHelper.hideOwnedOverlayForOwner(win)
                    WindowsHwndHelper.hideOverlayNative(win)
                }
                container.close()
                exitApplication()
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
            window.minimumSize = Dimension(540, 600)
            // Paint the native AWT frame & content pane dark so Windows WM_ERASEBKGND never
            // flashes a white box during maximize/restore before Skiko & MpvRenderCanvas catch up.
            val darkWindowBg = java.awt.Color(0x0E, 0x10, 0x15)
            window.background = darkWindowBg
            window.rootPane.background = darkWindowBg
            window.layeredPane.background = darkWindowBg
            window.contentPane.background = darkWindowBg
            mainWindowRef.value = window
            val windowScope = rememberCoroutineScope()
            var isMaximized by remember(window) {
                mutableStateOf((window.extendedState and Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH)
            }
            var customFrameInstalled by remember(window) { mutableStateOf(false) }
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
            LaunchedEffect(window) {
                WindowsTabletModeObserver.startMonitoring()
                WindowsHwndHelper.disableWindowsPressAndHold(window)
                WindowsHwndHelper.applyAntiFlickerFrameFix(window)
                customFrameInstalled = WindowsHwndHelper.applyFladderCustomFrame(
                    window = window,
                    titleBarHeightDp = DESKTOP_TITLE_BAR_HEIGHT_DP,
                    captionButtonsWidthDp = DESKTOP_CAPTION_BUTTONS_WIDTH_DP,
                )
                // Re-apply after SkiaLayer heavyweight child HWND finishes mounting
                delay(400L)
                WindowsHwndHelper.disableWindowsPressAndHold(window)
                WindowsHwndHelper.applyAntiFlickerFrameFix(window)
                if (WindowsHwndHelper.applyFladderCustomFrame(
                        window = window,
                        titleBarHeightDp = DESKTOP_TITLE_BAR_HEIGHT_DP,
                        captionButtonsWidthDp = DESKTOP_CAPTION_BUTTONS_WIDTH_DP,
                    )
                ) {
                    customFrameInstalled = true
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
                WindowsHwndHelper.applyImmersiveDarkTitleBar(window, dark = true)
                // Wait until Compose applies the initial WindowState DpSize so startup telemetry
                // reflects the real opened window dimensions rather than minimumSize (540x600).
                kotlinx.coroutines.yield()
                androidx.compose.runtime.withFrameNanos { }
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
                    container.close()
                    exitApplication()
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
                                WindowsHwndHelper.hideOwnedOverlayForOwner(window)
                                WindowsHwndHelper.hideOverlayNative(window)
                                container.close()
                                exitApplication()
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
