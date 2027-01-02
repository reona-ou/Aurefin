package dev.aurefin.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import androidx.compose.ui.graphics.Color
import dev.aurefin.core.player.WindowsHwndHelper
import java.awt.Canvas
import java.awt.Cursor
import java.awt.EventQueue
import java.awt.Frame
import java.awt.Graphics
import java.awt.Window
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.HierarchyBoundsAdapter
import java.awt.event.HierarchyEvent
import java.awt.event.HierarchyListener
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseMotionAdapter
import java.awt.event.MouseWheelEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.event.WindowStateListener
import javax.swing.SwingUtilities
import kotlin.math.abs

private class MpvRenderCanvas : Canvas() {
    @Volatile
    var mpvAttached: Boolean = false

    init {
        background = java.awt.Color.BLACK
        isFocusable = false
    }

    override fun update(g: Graphics?) {
        // Skip Swing background erase so D3D11/mpv never flickers during resize
    }

    override fun paint(g: Graphics?) {
        // Once libmpv owns this HWND's D3D11 swapchain, never blast GDI black over the video
        // (otherwise AWT repaints on cross-monitor WM_DPICHANGED / maximize flash the video black).
        if (mpvAttached || g == null) return
        g.color = java.awt.Color.BLACK
        g.fillRect(0, 0, width, height)
    }
}

/**
 * Mounts a lightweight heavyweight AWT Canvas inside Compose's SwingPanel, resolves its
 * native Windows HWND for libmpv `wid` zero-copy rendering, and continuously synchronizes
 * its screen coordinates to the companion transparent OSD overlay Window.
 */
@Composable
fun MpvVideoSurface(
    ownerWindow: Window,
    onHwndReady: (Long) -> Unit,
    onBoundsChanged: (OverlayHostBounds) -> Unit,
    onPointerActivity: () -> Unit,
    onSingleClick: () -> Unit,
    onDoubleClick: () -> Unit,
    onScrollVolumeDelta: (Int) -> Unit,
    isTouchMode: Boolean = false,
    hideCursor: Boolean = false,
    touchGestureEngine: PlayerTouchGestureEngine? = null,
    onMiddleClick: () -> Unit = onDoubleClick,
    onRightClick: () -> Unit = onSingleClick,
    onSideButtonSeekDelta: (Double) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val latestHwndReady by rememberUpdatedState(onHwndReady)
    val latestBoundsChanged by rememberUpdatedState(onBoundsChanged)
    val latestPointerActivity by rememberUpdatedState(onPointerActivity)
    val latestSingleClick by rememberUpdatedState(onSingleClick)
    val latestDoubleClick by rememberUpdatedState(onDoubleClick)
    val latestScrollVolume by rememberUpdatedState(onScrollVolumeDelta)
    val latestTouchMode by rememberUpdatedState(isTouchMode)
    val latestTouchEngine by rememberUpdatedState(touchGestureEngine)
    val latestMiddleClick by rememberUpdatedState(onMiddleClick)
    val latestRightClick by rememberUpdatedState(onRightClick)
    val latestSideButtonSeek by rememberUpdatedState(onSideButtonSeekDelta)

    val canvas = remember { MpvRenderCanvas() }

    DisposableEffect(canvas, ownerWindow) {
        DesktopOsdBoundsCoordinator.registerCanvas(ownerWindow, canvas)
        var lastHwnd = 0L
        var lastBounds = OverlayHostBounds()
        var lastMouseX = -1
        var lastMouseY = -1

        fun publishState() {
            val isIconified = (ownerWindow as? Frame)?.extendedState?.and(Frame.ICONIFIED) != 0
            val visible = canvas.isShowing && ownerWindow.isVisible && !isIconified && canvas.width > 0 && canvas.height > 0
            if (visible) {
                val hwnd = WindowsHwndHelper.getComponentHwnd(canvas)
                if (hwnd != 0L && hwnd != lastHwnd) {
                    lastHwnd = hwnd
                    canvas.mpvAttached = true
                    WindowsHwndHelper.disableWindowsPressAndHold(canvas)
                    latestHwndReady(hwnd)
                }
                val loc = runCatching { canvas.locationOnScreen }.getOrNull()
                val next = if (loc != null) {
                    OverlayHostBounds(
                        x = loc.x,
                        y = loc.y,
                        width = canvas.width,
                        height = canvas.height,
                        isVisible = true,
                    )
                } else {
                    lastBounds.copy(isVisible = false)
                }
                DesktopOsdBoundsCoordinator.syncOverlayToCanvas(ownerWindow, next)
                if (next != lastBounds) {
                    val emitToCompose = DesktopOsdBoundsCoordinator.shouldEmitComposeBoundsUpdate(lastBounds, next)
                    lastBounds = next
                    if (emitToCompose) {
                        latestBoundsChanged(next)
                    }
                }
            } else {
                val hidden = lastBounds.copy(isVisible = false)
                DesktopOsdBoundsCoordinator.updateBounds(ownerWindow, hidden)
                if (hidden != lastBounds) {
                    lastBounds = hidden
                    latestBoundsChanged(hidden)
                }
            }
        }

        val componentListener = object : ComponentAdapter() {
            override fun componentResized(e: ComponentEvent?) = publishState()
            override fun componentMoved(e: ComponentEvent?) = publishState()
            override fun componentShown(e: ComponentEvent?) = publishState()
            override fun componentHidden(e: ComponentEvent?) = publishState()
        }

        val hierarchyListener = HierarchyListener {
            EventQueue.invokeLater { publishState() }
        }

        val hierarchyBoundsListener = object : HierarchyBoundsAdapter() {
            override fun ancestorMoved(e: HierarchyEvent?) = publishState()
            override fun ancestorResized(e: HierarchyEvent?) = publishState()
        }

        val windowListener = object : WindowAdapter() {
            override fun windowIconified(e: WindowEvent?) = publishState()
            override fun windowDeiconified(e: WindowEvent?) = EventQueue.invokeLater { publishState() }
            override fun windowActivated(e: WindowEvent?) = EventQueue.invokeLater { publishState() }
            override fun windowOpened(e: WindowEvent?) = EventQueue.invokeLater { publishState() }
        }

        val windowStateListener = WindowStateListener {
            EventQueue.invokeLater { publishState() }
        }

        val debugOsd = System.getProperty("aurefin.debug.osd") == "true"
        val mouseMotionListener = object : MouseMotionAdapter() {
            override fun mouseMoved(e: MouseEvent) {
                // In touch mode, never auto-poke OSD on synthetic WM_MOUSEMOVE (prevents tap-to-pause race)
                if (latestTouchMode) return
                if (lastMouseX < 0 || lastMouseY < 0) {
                    lastMouseX = e.x
                    lastMouseY = e.y
                    if (debugOsd) println("[Aurefin][OSD] canvas.mouseMoved(init) t=${System.currentTimeMillis() % 100000}ms")
                    latestPointerActivity()
                    return
                }
                if (abs(e.x - lastMouseX) >= 2 || abs(e.y - lastMouseY) >= 2) {
                    lastMouseX = e.x
                    lastMouseY = e.y
                    if (debugOsd) println("[Aurefin][OSD] canvas.mouseMoved t=${System.currentTimeMillis() % 100000}ms")
                    latestPointerActivity()
                }
            }

            override fun mouseDragged(e: MouseEvent) {
                latestTouchEngine?.onPointerMove(
                    x = e.x.toFloat(),
                    y = e.y.toFloat(),
                    width = canvas.width.toFloat(),
                    height = canvas.height.toFloat(),
                )
            }
        }

        val mouseListener = object : MouseAdapter() {
            override fun mouseEntered(e: MouseEvent) {
                // Re-sync coordinates whenever the canvas is re-exposed (e.g. after OSD overlay hides)
                // so a synthetic WM_MOUSEMOVE at the stationary cursor does not bounce the OSD open.
                lastMouseX = e.x
                lastMouseY = e.y
            }

            override fun mousePressed(e: MouseEvent) {
                if (!ownerWindow.isFocused) {
                    WindowsHwndHelper.activateWindowFromUserClick(ownerWindow)
                    EventQueue.invokeLater { focusComposeContent(ownerWindow) }
                }
                if (SwingUtilities.isLeftMouseButton(e)) {
                    latestTouchEngine?.onPointerDown(
                        x = e.x.toFloat(),
                        y = e.y.toFloat(),
                        width = canvas.width.toFloat(),
                        height = canvas.height.toFloat(),
                    )
                }
            }

            override fun mouseReleased(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    latestTouchEngine?.onPointerUp(
                        x = e.x.toFloat(),
                        y = e.y.toFloat(),
                        width = canvas.width.toFloat(),
                        height = canvas.height.toFloat(),
                    )
                }
            }

            override fun mouseClicked(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e) && latestTouchEngine != null) {
                    // Left-button tap/double-tap/drag/long-press unified in PlayerTouchGestureEngine
                    return
                }
                when {
                    SwingUtilities.isLeftMouseButton(e) -> {
                        if (e.clickCount >= 2) {
                            latestDoubleClick()
                        } else {
                            latestSingleClick()
                        }
                    }

                    SwingUtilities.isMiddleMouseButton(e) -> {
                        latestMiddleClick()
                    }

                    SwingUtilities.isRightMouseButton(e) -> {
                        latestRightClick()
                    }

                    e.button == 4 -> {
                        latestSideButtonSeek(-10.0)
                    }

                    e.button == 5 -> {
                        latestSideButtonSeek(+10.0)
                    }
                }
            }

            override fun mouseWheelMoved(e: MouseWheelEvent) {
                val delta = if (e.wheelRotation < 0) +5 else -5
                latestScrollVolume(delta)
            }
        }

        canvas.addComponentListener(componentListener)
        canvas.addHierarchyListener(hierarchyListener)
        canvas.addHierarchyBoundsListener(hierarchyBoundsListener)
        canvas.addMouseMotionListener(mouseMotionListener)
        canvas.addMouseListener(mouseListener)
        canvas.addMouseWheelListener(mouseListener)
        ownerWindow.addComponentListener(componentListener)
        ownerWindow.addWindowListener(windowListener)
        ownerWindow.addWindowStateListener(windowStateListener)

        EventQueue.invokeLater {
            canvas.mousePosition?.let { pt ->
                lastMouseX = pt.x
                lastMouseY = pt.y
            }
            publishState()
        }

        onDispose {
            canvas.mpvAttached = false
            DesktopOsdBoundsCoordinator.unregisterCanvas(ownerWindow, canvas)
            canvas.cursor = Cursor.getDefaultCursor()
            canvas.removeComponentListener(componentListener)
            canvas.removeHierarchyListener(hierarchyListener)
            canvas.removeHierarchyBoundsListener(hierarchyBoundsListener)
            canvas.removeMouseMotionListener(mouseMotionListener)
            canvas.removeMouseListener(mouseListener)
            canvas.removeMouseWheelListener(mouseListener)
            ownerWindow.removeComponentListener(componentListener)
            ownerWindow.removeWindowListener(windowListener)
            ownerWindow.removeWindowStateListener(windowStateListener)
            latestBoundsChanged(OverlayHostBounds(isVisible = false))
        }
    }

    LaunchedEffect(canvas, hideCursor) {
        val target = if (hideCursor) AurefinBlankAwtCursor else Cursor.getDefaultCursor()
        EventQueue.invokeLater {
            if (canvas.cursor != target) {
                canvas.cursor = target
            }
        }
    }

    SwingPanel(
        background = Color.Black,
        factory = { canvas },
        modifier = modifier,
    )
}
