package dev.aurefin.feature.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.delay
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.rememberWindowState
import dev.aurefin.core.player.WindowsHwndHelper
import java.awt.Component
import java.awt.Container
import java.awt.EventQueue
import java.awt.Frame
import java.awt.Window as AwtWindow
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.event.WindowStateListener
import javax.swing.RootPaneContainer

/** Window title shared by every OSD overlay instance; used to route keyboard input to the player. */
internal const val OSD_WINDOW_TITLE: String = "Aurefin OSD"

internal fun shouldRedirectComposeFocus(ownerVisible: Boolean, ownerFocused: Boolean): Boolean =
    ownerVisible && ownerFocused

/**
 * Returns keyboard focus to the owner window's Compose content component when the owner window is
 * already focused in the foreground. Focusing the AWT frame directly leaves the Compose layer
 * without a focus owner, which disables window-level `onPreviewKeyEvent` shortcuts until clicked.
 *
 * Never invokes `requestFocus()` on a background/unfocused window: on Windows that calls
 * `SetForegroundWindow`, which the foreground lock blocks and turns into a persistent red-orange
 * taskbar flash.
 */
internal fun focusComposeContent(ownerWindow: AwtWindow) {
    if (!shouldRedirectComposeFocus(ownerWindow.isVisible, ownerWindow.isFocused)) return
    val content = (ownerWindow as? RootPaneContainer)?.contentPane ?: return
    val candidates = mutableListOf<Component>()
    collectFocusableComponents(content, candidates)
    // Prefer the component Compose attaches its key handling to (the Skia surface carries AWT key
    // listeners); this skips wrapper panels and Compose's internal InvisibleComponent focus helper.
    val target = candidates.firstOrNull { it.keyListeners.isNotEmpty() } ?: candidates.lastOrNull() ?: return
    if (!target.isFocusOwner) {
        target.requestFocusInWindow()
    }
}

private fun collectFocusableComponents(component: Component, out: MutableList<Component>) {
    if (component is Container) {
        for (child in component.components) {
            collectFocusableComponents(child, out)
        }
    }
    if (component.isFocusable && component.isVisible && component.isEnabled) {
        out.add(component)
    }
}

/**
 * Opts every AWT component of [window] in or out of input-method processing. While the player is
 * mounted there is no text input, but single-letter shortcuts (I / N / M / A / S / C / V / P / H)
 * would otherwise be swallowed by an active IME into a composition popup instead of reaching
 * Compose's key handler. Restore with `enabled = true` once text entry is possible again.
 */
internal fun setWindowInputMethodsEnabled(window: AwtWindow, enabled: Boolean) {
    val content = (window as? RootPaneContainer)?.contentPane ?: return
    fun visit(component: Component) {
        runCatching { component.enableInputMethods(enabled) }
        if (component is Container) {
            for (child in component.components) visit(child)
        }
    }
    visit(content)
}

/**
 * Two-phase OSD window lifecycle:
 * 1. [visible] drives inner content transitions (AnimatedVisibility enter/exit) inside the window.
 * 2. [alive] keeps the OS window on screen until inner exit transitions have finished playing, then
 *    hides the OS window and unmounts its content (0fps, 0 Compose nodes during steady playback).
 */
internal object OsdWindowLifecycle {
    /** Longest OSD child exit transition (slowed drawer/bar slide or fade) plus safety margin. */
    const val EXIT_GRACE_MILLIS: Long = 420L

    fun shouldKeepAlive(contentVisible: Boolean, boundsVisible: Boolean): Boolean =
        boundsVisible && contentVisible
}

/**
 * Independent undecorated transparent Compose Window synchronized to the heavyweight mpv HWND.
 * The OS window stays alive while inner content fades/slides out, then hides after [OsdWindowLifecycle.EXIT_GRACE_MILLIS].
 */
@Composable
fun TransparentOsdOverlayWindow(
    ownerWindow: AwtWindow,
    bounds: OverlayHostBounds,
    visible: Boolean,
    isFullscreen: Boolean,
    clickThrough: Boolean = false,
    onCloseRequest: () -> Unit,
    onPreviewKeyEvent: (KeyEvent) -> Boolean,
    content: @Composable () -> Unit,
) {
    val boundsOk = bounds.isVisible && bounds.width > 0 && bounds.height > 0
    val contentRequested = visible && boundsOk
    var windowAlive by remember { mutableStateOf(false) }
    var suppressedForTransition by remember { mutableStateOf(false) }

    DisposableEffect(ownerWindow) {
        val transitionListener: (Boolean) -> Unit = { hidden ->
            suppressedForTransition = hidden
        }
        DesktopOsdBoundsCoordinator.registerTransitionHiddenListener(ownerWindow, transitionListener)
        onDispose {
            DesktopOsdBoundsCoordinator.unregisterTransitionHiddenListener(ownerWindow, transitionListener)
        }
    }

    val initialBounds = remember(ownerWindow) {
        val latest = DesktopOsdBoundsCoordinator.getLatestBounds(ownerWindow)
        if (latest.isVisible && latest.width > 0 && latest.height > 0) latest else bounds
    }

    val overlayState = rememberWindowState(
        position = WindowPosition(
            initialBounds.x.dp,
            initialBounds.y.dp,
        ),
        size = DpSize(
            initialBounds.width.coerceAtLeast(1).dp,
            initialBounds.height.coerceAtLeast(1).dp,
        ),
    )

    LaunchedEffect(contentRequested, boundsOk, suppressedForTransition) {
        when {
            !boundsOk || suppressedForTransition -> windowAlive = false
            contentRequested -> {
                if (!windowAlive) {
                    val latest = DesktopOsdBoundsCoordinator.getLatestBounds(ownerWindow)
                    val effective = if (latest.isVisible && latest.width > 0 && latest.height > 0) latest else bounds
                    if (effective.width > 0 && effective.height > 0) {
                        overlayState.position = WindowPosition(effective.x.dp, effective.y.dp)
                        overlayState.size = DpSize(effective.width.coerceAtLeast(1).dp, effective.height.coerceAtLeast(1).dp)
                    }
                }
                windowAlive = true
            }
            windowAlive -> {
                // Keep window and Compose nodes alive so inner exit animations play to completion
                delay(OsdWindowLifecycle.EXIT_GRACE_MILLIS)
                windowAlive = false
            }
        }
    }

    Window(
        onCloseRequest = onCloseRequest,
        state = overlayState,
        visible = windowAlive,
        title = OSD_WINDOW_TITLE,
        undecorated = true,
        transparent = true,
        resizable = false,
        focusable = false,
        alwaysOnTop = false,
        onPreviewKeyEvent = onPreviewKeyEvent,
    ) {
        LaunchedEffect(window, ownerWindow, windowAlive, isFullscreen, clickThrough) {
            DesktopOsdBoundsCoordinator.registerOverlay(ownerWindow, window, windowAlive)
            if (windowAlive) {
                WindowsHwndHelper.attachOverlayToOwner(window, ownerWindow)
                WindowsHwndHelper.disableWindowsPressAndHold(window)
                WindowsHwndHelper.disableImeForWindow(window)
                setWindowInputMethodsEnabled(window, false)
                WindowsHwndHelper.setOverlayClickThrough(window, clickThrough)
                val latest = DesktopOsdBoundsCoordinator.getLatestBounds(ownerWindow)
                val effectiveBounds = if (latest.isVisible && latest.width > 0 && latest.height > 0) latest else bounds
                if (effectiveBounds.width > 0 && effectiveBounds.height > 0 &&
                    (window.x != effectiveBounds.x || window.y != effectiveBounds.y ||
                        window.width != effectiveBounds.width || window.height != effectiveBounds.height)
                ) {
                    window.setBounds(effectiveBounds.x, effectiveBounds.y, effectiveBounds.width, effectiveBounds.height)
                }
                DesktopOsdBoundsCoordinator.syncOverlayToCanvas(ownerWindow, effectiveBounds)
            }
        }

        var isOwnerMaximized by remember(ownerWindow) {
            mutableStateOf(((ownerWindow as? Frame)?.extendedState ?: 0) and Frame.MAXIMIZED_BOTH == Frame.MAXIMIZED_BOTH)
        }

        // Keep Compose's key listener focused whenever the owner window gains focus in the
        // foreground. Because the OSD overlay is non-focusable (`focusable = false` +
        // `WS_EX_NOACTIVATE`), showing/hiding or clicking the OSD never steals activation from the
        // owner window and never triggers background taskbar flashing.
        DisposableEffect(window, ownerWindow) {
            DesktopOsdBoundsCoordinator.registerOverlay(ownerWindow, window, windowAlive)
            val ownerListener = object : WindowAdapter() {
                override fun windowGainedFocus(e: WindowEvent?) {
                    EventQueue.invokeLater { focusComposeContent(ownerWindow) }
                }
            }
            val ownerStateListener = WindowStateListener { event ->
                isOwnerMaximized = (event.newState and Frame.MAXIMIZED_BOTH) == Frame.MAXIMIZED_BOTH
            }
            ownerWindow.addWindowFocusListener(ownerListener)
            ownerWindow.addWindowStateListener(ownerStateListener)
            onDispose {
                ownerWindow.removeWindowFocusListener(ownerListener)
                ownerWindow.removeWindowStateListener(ownerStateListener)
                DesktopOsdBoundsCoordinator.unregisterOverlay(ownerWindow, window)
                WindowsHwndHelper.restoreImeForWindow(window)
            }
        }

        LaunchedEffect(window, ownerWindow, bounds.x, bounds.y, bounds.width, bounds.height, windowAlive) {
            if (windowAlive && bounds.width > 0 && bounds.height > 0 &&
                !DesktopOsdBoundsCoordinator.isTransitioning(ownerWindow)
            ) {
                // Keep DesktopOsdBoundsCoordinator as the single source of truth for bounds so
                // Compose's overlayState.position/size never overwrites Win32 physical pixel alignment.
                DesktopOsdBoundsCoordinator.syncOverlayToCanvas(ownerWindow, bounds)
            }
        }

        if (windowAlive) {
            // Match Windows 11's 8dp rounded bottom window corners when floating (non-maximized,
            // non-fullscreen) so the dark bottom scrim never sticks out as square corners.
            val isWindows11 = remember {
                System.getProperty("os.name").orEmpty().contains("Windows 11", ignoreCase = true)
            }
            val cornerClipShape = if (isWindows11 && !isFullscreen && !isOwnerMaximized) {
                RoundedCornerShape(bottomStart = 8.dp, bottomEnd = 8.dp)
            } else {
                RectangleShape
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(cornerClipShape)
                    .pointerInput(ownerWindow) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Press && !ownerWindow.isFocused) {
                                    WindowsHwndHelper.activateWindowFromUserClick(ownerWindow)
                                    EventQueue.invokeLater { focusComposeContent(ownerWindow) }
                                }
                            }
                        }
                    },
            ) {
                content()
            }
        }
    }
}
