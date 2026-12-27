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

/**
 * Returns keyboard focus to the window's Compose content component instead of the AWT frame
 * itself. Focusing the frame directly leaves the Compose layer without a focus owner, which
 * silently disables window-level `onPreviewKeyEvent` shortcuts until the user clicks again.
 */
private fun focusComposeContent(ownerWindow: AwtWindow) {
    val content = (ownerWindow as? RootPaneContainer)?.contentPane
    val candidates = mutableListOf<Component>()
    content?.let { collectFocusableComponents(it, candidates) }
    // Prefer the component Compose attaches its key handling to (the Skia surface carries AWT key
    // listeners); this skips wrapper panels and Compose's internal InvisibleComponent focus helper.
    val target = candidates.firstOrNull { it.keyListeners.isNotEmpty() } ?: candidates.lastOrNull()
    val ok = target?.requestFocusInWindow() ?: false
    if (target == null) {
        ownerWindow.requestFocus()
    } else if (!ok && !target.isFocusOwner) {
        // requestFocusInWindow can return false while the window is still activating; retry with
        // the plain requestFocus, but never fall back to focusing the frame itself (that is the
        // state that silently disables Compose key handling).
        target.requestFocus()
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
    var wasAlive by remember { mutableStateOf(false) }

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

    // Return keyboard focus to owner window only once the overlay OS window actually disappears
    LaunchedEffect(windowAlive, ownerWindow) {
        if (!windowAlive && wasAlive) {
            EventQueue.invokeLater {
                if (ownerWindow.isVisible && !ownerWindow.isFocused) {
                    focusComposeContent(ownerWindow)
                }
            }
        }
        wasAlive = windowAlive
    }

    val overlayState = rememberWindowState(
        position = WindowPosition(
            bounds.x.dp,
            bounds.y.dp,
        ),
        size = DpSize(
            bounds.width.coerceAtLeast(1).dp,
            bounds.height.coerceAtLeast(1).dp,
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
        focusable = true,
        alwaysOnTop = false,
        onPreviewKeyEvent = onPreviewKeyEvent,
    ) {
        LaunchedEffect(window, ownerWindow, windowAlive, isFullscreen, clickThrough) {
            if (windowAlive) {
                WindowsHwndHelper.attachOverlayToOwner(window, ownerWindow)
                WindowsHwndHelper.disableWindowsPressAndHold(window)
                WindowsHwndHelper.disableImeForWindow(window)
                setWindowInputMethodsEnabled(window, false)
                WindowsHwndHelper.setOverlayClickThrough(window, clickThrough)
                if (bounds.width > 0 && bounds.height > 0 &&
                    (window.x != bounds.x || window.y != bounds.y || window.width != bounds.width || window.height != bounds.height)
                ) {
                    window.setBounds(bounds.x, bounds.y, bounds.width, bounds.height)
                }
            }
        }

        // Windows hands keyboard focus to the AWT frame itself when the OSD window is shown and
        // when the owner window regains focus after the OSD hides. In that state Compose's
        // window-level `onPreviewKeyEvent` never fires (it listens on the Compose layer), so
        // shortcuts like I / N / Esc appear dead until the user clicks the video. Redirect focus
        // to the Compose content component whenever either window gains focus.
        DisposableEffect(window, ownerWindow) {
            val overlayListener = object : WindowAdapter() {
                override fun windowGainedFocus(e: WindowEvent?) {
                    EventQueue.invokeLater { focusComposeContent(window) }
                }
            }
            val ownerListener = object : WindowAdapter() {
                override fun windowGainedFocus(e: WindowEvent?) {
                    EventQueue.invokeLater { focusComposeContent(ownerWindow) }
                }
            }
            window.addWindowFocusListener(overlayListener)
            ownerWindow.addWindowFocusListener(ownerListener)
            onDispose {
                window.removeWindowFocusListener(overlayListener)
                ownerWindow.removeWindowFocusListener(ownerListener)
                WindowsHwndHelper.restoreImeForWindow(window)
            }
        }

        LaunchedEffect(window, bounds.x, bounds.y, bounds.width, bounds.height, windowAlive) {
            if (windowAlive && bounds.width > 0 && bounds.height > 0) {
                if (window.x != bounds.x || window.y != bounds.y || window.width != bounds.width || window.height != bounds.height) {
                    window.setBounds(bounds.x, bounds.y, bounds.width, bounds.height)
                }
            }
        }

        if (windowAlive) {
            content()
        }
    }
}
