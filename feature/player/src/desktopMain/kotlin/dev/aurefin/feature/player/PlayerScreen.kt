package dev.aurefin.feature.player

import dev.aurefin.core.designsystem.aurefinStrings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.unit.dp
import dev.aurefin.core.designsystem.InputMode
import dev.aurefin.core.designsystem.LocalAurefinStrings
import dev.aurefin.core.designsystem.LocalInputMode
import dev.aurefin.core.player.DesktopHwndPlayerController
import dev.aurefin.core.player.WindowsHwndHelper
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.awt.Window

/**
 * Persistent single-instance transparent OSD window host owned by the top-level shell.
 * Created lazily on the first playback session and simply hidden (visible=false, 0fps, 0 nodes)
 * between videos instead of calling ComposeWindow.dispose() (eliminating the ~189ms exit stall
 * and ~118ms layered-window re-creation cost on subsequent videos).
 */
@Composable
fun PersistentPlayerOsdHost(
    ownerWindow: Window,
    hostState: PlayerOsdHostState?,
) {
    var everActivated by remember { mutableStateOf(false) }
    if (hostState != null && !everActivated) {
        everActivated = true
    }
    if (!everActivated) return

    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val shapes = MaterialTheme.shapes
    val strings = LocalAurefinStrings.current

    TransparentOsdOverlayWindow(
        ownerWindow = ownerWindow,
        bounds = hostState?.bounds ?: OverlayHostBounds(isVisible = false),
        visible = hostState?.visible == true,
        isFullscreen = hostState?.isFullscreen == true,
        clickThrough = hostState?.clickThrough == true,
        onCloseRequest = { hostState?.onBack?.invoke() },
        onPreviewKeyEvent = { keyEvent ->
            val current = hostState ?: return@TransparentOsdOverlayWindow false
            current.controller.handleKeyEvent(
                event = keyEvent,
                isFullscreen = current.isFullscreen,
                onToggleFullscreen = current.onToggleFullscreen,
                onExitPlayer = current.onBack,
            )
        },
    ) {
        val current = hostState
        if (current != null) {
            CompositionLocalProvider(
                LocalInputMode provides current.inputMode,
                LocalAurefinStrings provides strings,
            ) {
                MaterialTheme(
                    colorScheme = colorScheme,
                    typography = typography,
                    shapes = shapes,
                ) {
                    PlayerOsdContent(
                        controller = current.controller,
                        isFullscreen = current.isFullscreen,
                        onToggleFullscreen = current.onToggleFullscreen,
                        onBack = current.onBack,
                        touchGestureEngine = current.touchGestureEngine,
                        renderPassiveOverlays = !current.useNativePassiveOsd,
                    )
                }
            }
        }
    }
}

internal enum class DesktopSingleClickAction {
    POKE_UNLOCK,
    CLOSE_DRAWER,
    CLOSE_SHORTCUTS_HELP,
    TOGGLE_PLAY_PAUSE,
}

internal fun resolveDesktopSingleClickAction(
    isScreenLocked: Boolean,
    hasActiveDrawer: Boolean,
    showShortcutsHelp: Boolean,
): DesktopSingleClickAction = when {
    isScreenLocked -> DesktopSingleClickAction.POKE_UNLOCK
    hasActiveDrawer -> DesktopSingleClickAction.CLOSE_DRAWER
    showShortcutsHelp -> DesktopSingleClickAction.CLOSE_SHORTCUTS_HELP
    else -> DesktopSingleClickAction.TOGGLE_PLAY_PAUSE
}

/**
 * Full-screen Phase 3 Player Screen:
 * - When libmpv is available: mounts [MpvVideoSurface] (heavyweight AWT Canvas -> Windows HWND ->
 *   libmpv `wid` zero-copy D3D11/d3d11va rendering) and synchronizes [TransparentOsdOverlayWindow]
 *   (or a persistent shell-owned [PersistentPlayerOsdHost]) on top of it.
 * - When libmpv-2.dll is missing: renders a clean in-window M3E fallback card without crashing.
 */
@Composable
fun PlayerScreen(
    controller: PlayerSessionController,
    ownerWindow: Window,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onBack: () -> Unit,
    onRegisterKeyEventHandler: (((KeyEvent) -> Boolean)?) -> Unit = {},
    onUpdateExternalOsdHost: ((PlayerOsdHostState?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val inputMode = LocalInputMode.current
    val latestInputMode by rememberUpdatedState(inputMode)
    val latestToggleFullscreen by rememberUpdatedState(onToggleFullscreen)
    val scope = rememberCoroutineScope()

    val touchGestureEngine = remember(controller) {
        PlayerTouchGestureEngine(
            scope = scope,
            actions = object : PlayerTouchGestureActions {
                override fun isTabletMode(): Boolean = latestInputMode.isTouchLike
                override fun isLocked(): Boolean = controller.uiState.value.isScreenLocked
                override fun currentPositionSeconds(): Double = controller.timeState.value.positionSeconds
                override fun currentDurationSeconds(): Double = controller.timeState.value.durationSeconds
                override fun currentVolumePercent(): Int = controller.mpvState.value.volume
                override fun currentSpeed(): Double = controller.mpvState.value.speed

                override fun onLockedScreenTap() = controller.pokeUnlockButton()
                override fun onSingleTap() = controller.toggleOsdFromTouch()
                override fun onDesktopSingleClick() {
                    val ui = controller.uiState.value
                    when (
                        resolveDesktopSingleClickAction(
                            isScreenLocked = ui.isScreenLocked,
                            hasActiveDrawer = ui.activeDrawer != null,
                            showShortcutsHelp = ui.showShortcutsHelp,
                        )
                    ) {
                        DesktopSingleClickAction.POKE_UNLOCK -> controller.pokeUnlockButton()
                        DesktopSingleClickAction.CLOSE_DRAWER -> controller.closeDrawer()
                        DesktopSingleClickAction.CLOSE_SHORTCUTS_HELP -> controller.closeShortcutsHelp()
                        DesktopSingleClickAction.TOGGLE_PLAY_PAUSE -> controller.togglePlayPause()
                    }
                }
                override fun onDesktopDoubleClick() {
                    latestToggleFullscreen()
                    controller.pokeOsd()
                }
                override fun onCenterDoubleTap() = controller.togglePlayPauseFromGesture()
                override fun onSideDoubleTapSeek(deltaSeconds: Double, accumulatedSeconds: Int) {
                    controller.seekRelativeFromGesture(deltaSeconds)
                }
                override fun onCommitSeek(targetSeconds: Double) = controller.seekAbsoluteFromGesture(targetSeconds)
                override fun onGestureVolumeChange(percent: Int) = controller.setVolumeFromGesture(percent)
                override fun onTempSpeedStart(boostSpeed: Double) = controller.setTempSpeedFromGesture(boostSpeed)
                override fun onTempSpeedEnd(restoreSpeed: Double) = controller.setTempSpeedFromGesture(restoreSpeed)
                override fun onHudUpdate(hud: PlayerGestureHud?) = controller.setGestureHud(hud)
            },
        )
    }

    val isNativeAvailable by remember(controller) {
        controller.mpvState.map { it.isNativeAvailable }.distinctUntilChanged()
    }.collectAsState(initial = controller.mpvState.value.isNativeAvailable)

    val desktopMpv = controller.mpvController as? DesktopHwndPlayerController
    val useNativePassiveOsd = isNativeAvailable && desktopMpv != null

    val showOverlay by remember(controller, useNativePassiveOsd) {
        combine(controller.mpvState, controller.uiState, controller.firstFrameReady) { mpv, ui, firstFrameReady ->
            controller.shouldKeepOsdVisible(
                mpv = mpv,
                ui = ui,
                useNativePassiveOsd = useNativePassiveOsd,
                firstFrameReady = firstFrameReady,
            )
        }.distinctUntilChanged()
    }.collectAsState(
        initial = controller.shouldKeepOsdVisible(
            mpv = controller.mpvState.value,
            ui = controller.uiState.value,
            useNativePassiveOsd = useNativePassiveOsd,
            firstFrameReady = controller.firstFrameReady.value,
        ),
    )

    val overlayClickThrough by remember(controller, useNativePassiveOsd) {
        combine(controller.mpvState, controller.uiState) { mpv, ui ->
            controller.shouldOverlayClickThrough(
                mpv = mpv,
                ui = ui,
                useNativePassiveOsd = useNativePassiveOsd,
            )
        }.distinctUntilChanged()
    }.collectAsState(
        initial = controller.shouldOverlayClickThrough(
            mpv = controller.mpvState.value,
            ui = controller.uiState.value,
            useNativePassiveOsd = useNativePassiveOsd,
        ),
    )

    val hideCursor by remember(controller) {
        combine(controller.mpvState, controller.uiState) { mpv, ui ->
            controller.shouldHideCursor(mpv, ui)
        }.distinctUntilChanged()
    }.collectAsState(initial = controller.shouldHideCursor(controller.mpvState.value, controller.uiState.value))

    var overlayBounds by remember { mutableStateOf(OverlayHostBounds()) }

    val colorScheme = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val shapes = MaterialTheme.shapes
    val strings = LocalAurefinStrings.current

    LaunchedEffect(controller, ownerWindow) {
        controller.start()
        val ownerHwnd = WindowsHwndHelper.getComponentHwnd(ownerWindow)
        if (ownerHwnd != 0L) {
            controller.attachOwnerWindow(ownerHwnd)
        }
    }

    // Player shortcuts are single letters (I / N / M / A / S / C / V / P / H / J / L / K), so an
    // active Chinese IME would swallow them into a composition popup. The player screen has no text
    // input, so detach the IME from the owner window while it is mounted and restore it on exit.
    DisposableEffect(ownerWindow) {
        WindowsHwndHelper.disableImeForWindow(ownerWindow)
        setWindowInputMethodsEnabled(ownerWindow, false)
        onDispose {
            setWindowInputMethodsEnabled(ownerWindow, true)
            WindowsHwndHelper.restoreImeForWindow(ownerWindow)
        }
    }

    DisposableEffect(controller, isFullscreen) {
        onRegisterKeyEventHandler { keyEvent ->
            controller.handleKeyEvent(
                event = keyEvent,
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                onExitPlayer = onBack,
            )
        }
        onDispose {
            onRegisterKeyEventHandler(null)
        }
    }

    val shouldKeepScreenOn by remember(controller) {
        controller.mpvState.map { it.shouldKeepScreenOn }.distinctUntilChanged()
    }.collectAsState(initial = controller.mpvState.value.shouldKeepScreenOn)

    LaunchedEffect(shouldKeepScreenOn) {
        WindowsHwndHelper.setKeepScreenOn(shouldKeepScreenOn)
    }

    DisposableEffect(controller) {
        onDispose {
            WindowsHwndHelper.setKeepScreenOn(false)
            controller.stop()
        }
    }

    DisposableEffect(ownerWindow, controller) {
        val dragListener: (Boolean) -> Unit = { dragging ->
            controller.setWindowDragging(dragging)
        }
        DesktopOsdBoundsCoordinator.registerDragStateListener(ownerWindow, dragListener)
        onDispose {
            DesktopOsdBoundsCoordinator.unregisterDragStateListener(ownerWindow, dragListener)
            controller.setWindowDragging(false)
        }
    }

    if (useNativePassiveOsd && desktopMpv != null) {
        MpvNativePassiveOsdEffect(
            controller = controller,
            desktopMpv = desktopMpv,
            bounds = overlayBounds,
            isTouch = inputMode.isTouchLike,
        )
    }

    if (isNativeAvailable && onUpdateExternalOsdHost != null) {
        val nextHostState = remember(
            controller,
            overlayBounds,
            showOverlay,
            overlayClickThrough,
            inputMode,
            touchGestureEngine,
            isFullscreen,
            onToggleFullscreen,
            onBack,
            useNativePassiveOsd,
        ) {
            PlayerOsdHostState(
                controller = controller,
                bounds = overlayBounds,
                visible = showOverlay,
                clickThrough = overlayClickThrough,
                inputMode = inputMode,
                touchGestureEngine = touchGestureEngine,
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                onBack = onBack,
                useNativePassiveOsd = useNativePassiveOsd,
            )
        }
        val lastPushedHostState = remember { arrayOfNulls<PlayerOsdHostState>(1) }
        // Push synchronously via SideEffect instead of LaunchedEffect so mouse-move OSD reveals
        // propagate to PersistentPlayerOsdHost without an extra async coroutine frame hop.
        SideEffect {
            if (lastPushedHostState[0] != nextHostState) {
                lastPushedHostState[0] = nextHostState
                onUpdateExternalOsdHost(nextHostState)
            }
        }
        DisposableEffect(onUpdateExternalOsdHost) {
            onDispose {
                lastPushedHostState[0] = null
                onUpdateExternalOsdHost(null)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        if (isNativeAvailable) {
            MpvVideoSurface(
                    ownerWindow = ownerWindow,
                    onHwndReady = { hwnd -> (controller.mpvController as? DesktopHwndPlayerController)?.attachWindow(hwnd) },
                    onBoundsChanged = { bounds -> overlayBounds = bounds },
                    onPointerActivity = { controller.pokeOsd() },
                    onSingleClick = {
                        val ui = controller.uiState.value
                        when (
                            resolveDesktopSingleClickAction(
                                isScreenLocked = ui.isScreenLocked,
                                hasActiveDrawer = ui.activeDrawer != null,
                                showShortcutsHelp = ui.showShortcutsHelp,
                            )
                        ) {
                            DesktopSingleClickAction.POKE_UNLOCK -> controller.pokeUnlockButton()
                            DesktopSingleClickAction.CLOSE_DRAWER -> controller.closeDrawer()
                            DesktopSingleClickAction.CLOSE_SHORTCUTS_HELP -> controller.closeShortcutsHelp()
                            DesktopSingleClickAction.TOGGLE_PLAY_PAUSE -> controller.togglePlayPause()
                        }
                    },
                    onDoubleClick = {
                        if (!controller.uiState.value.isScreenLocked) {
                            onToggleFullscreen()
                            controller.pokeOsd()
                        }
                    },
                    isTouchMode = inputMode.isTouchLike,
                    hideCursor = hideCursor && !inputMode.isTouchLike,
                    touchGestureEngine = touchGestureEngine,
                    onMiddleClick = {
                        if (!controller.uiState.value.isScreenLocked) {
                            onToggleFullscreen()
                            controller.pokeOsd()
                        }
                    },
                    onRightClick = {
                        if (!controller.uiState.value.isScreenLocked) {
                            controller.togglePlayPause()
                        }
                    },
                    onSideButtonSeekDelta = { delta ->
                        if (!controller.uiState.value.isScreenLocked) {
                            controller.seekRelative(delta)
                        }
                    },
                    onScrollVolumeDelta = { delta ->
                        if (!controller.uiState.value.isScreenLocked) {
                            controller.adjustVolume(delta)
                        }
                    },
                    modifier = Modifier.fillMaxSize(),
                )

                if (onUpdateExternalOsdHost == null) {
                    TransparentOsdOverlayWindow(
                        ownerWindow = ownerWindow,
                        bounds = overlayBounds,
                        visible = showOverlay,
                        isFullscreen = isFullscreen,
                        clickThrough = overlayClickThrough,
                        onCloseRequest = onBack,
                        onPreviewKeyEvent = { keyEvent ->
                            controller.handleKeyEvent(
                                event = keyEvent,
                                isFullscreen = isFullscreen,
                                onToggleFullscreen = onToggleFullscreen,
                                onExitPlayer = onBack,
                            )
                        },
                    ) {
                        CompositionLocalProvider(
                            LocalInputMode provides inputMode,
                            LocalAurefinStrings provides strings,
                        ) {
                            MaterialTheme(
                                colorScheme = colorScheme,
                                typography = typography,
                                shapes = shapes,
                            ) {
                                PlayerOsdContent(
                                    controller = controller,
                                    isFullscreen = isFullscreen,
                                    onToggleFullscreen = onToggleFullscreen,
                                    onBack = onBack,
                                    touchGestureEngine = touchGestureEngine,
                                    renderPassiveOverlays = !useNativePassiveOsd,
                                )
                            }
                        }
                    }
                }
        } else {
            val uiState by controller.uiState.collectAsState()
            val mpvState by controller.mpvState.collectAsState()
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
            ) {
                MpvUnavailableCard(
                    title = uiState.launch.title,
                    reason = mpvState.unavailableReason ?: aurefinStrings().player.libmpvMissing,
                    planUrl = uiState.plan?.streamUrl,
                    onBack = onBack,
                )
            }
        }
    }
}
