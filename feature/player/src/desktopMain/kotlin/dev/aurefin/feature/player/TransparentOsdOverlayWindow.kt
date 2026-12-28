package dev.aurefin.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.KeyEvent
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
import java.awt.Window as AwtWindow
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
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
private fun focusComposeContent(ownerWindow: AwtWindow) {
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

    LaunchedEffect(contentRequested, boundsOk) {
        when {
            !boundsOk -> windowAlive = false // player closed/minimized/surface gone: never float a stale OSD
            contentRequested -> windowAlive = true
            windowAlive -> {
                // Keep window and Compose nodes alive so inner exit animations play to completion
                delay(OsdWindowLifecycle.EXIT_GRACE_MILLIS)
                windowAlive = false
            }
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
            ownerWindow.addWindowFocusListener(ownerListener)
            onDispose {
                ownerWindow.removeWindowFocusListener(ownerListener)
                DesktopOsdBoundsCoordinator.unregisterOverlay(ownerWindow, window)
                WindowsHwndHelper.restoreImeForWindow(window)
            }
        }

        LaunchedEffect(window, ownerWindow, bounds.width, bounds.height, windowAlive) {
            if (windowAlive && bounds.width > 0 && bounds.height > 0) {
                DesktopOsdBoundsCoordinator.syncOverlayToCanvas(ownerWindow)
            }
        }

        if (windowAlive) {
            content()
        }
    }
}
