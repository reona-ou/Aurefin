package dev.aurefin.feature.player

import androidx.compose.runtime.Composable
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
import java.awt.EventQueue
import java.awt.Window as AwtWindow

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
                    ownerWindow.requestFocus()
                }
            }
        }
        wasAlive = windowAlive
    }

    val overlayState = rememberWindowState(
        position = WindowPosition(bounds.x.dp, bounds.y.dp),
        size = DpSize(bounds.width.coerceAtLeast(1).dp, bounds.height.coerceAtLeast(1).dp),
    )

    Window(
        onCloseRequest = onCloseRequest,
        state = overlayState,
        visible = windowAlive,
        title = "Aurefin OSD",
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
                WindowsHwndHelper.setOverlayClickThrough(window, clickThrough)
                if (bounds.width > 0 && bounds.height > 0 &&
                    (window.x != bounds.x || window.y != bounds.y || window.width != bounds.width || window.height != bounds.height)
                ) {
                    window.setBounds(bounds.x, bounds.y, bounds.width, bounds.height)
                }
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
