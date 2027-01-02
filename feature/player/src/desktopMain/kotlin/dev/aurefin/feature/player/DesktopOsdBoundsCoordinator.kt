package dev.aurefin.feature.player

import dev.aurefin.core.player.WindowsHwndHelper
import java.awt.Component
import java.awt.EventQueue
import java.awt.Window
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import javax.swing.Timer

/**
 * Direct synchronous EDT bridge between [MpvVideoSurface] (heavyweight mpv Canvas) and
 * [TransparentOsdOverlayWindow] for a given [ownerWindow].
 *
 * Moving the overlay HWND directly via Win32 `SetWindowPos` inside AWT move/resize listeners
 * bypasses the multi-hop Compose state -> recomposition -> LaunchedEffect -> AWT `setBounds`
 * pipeline that caused severe drag lag and ghosting.
 */
internal object DesktopOsdBoundsCoordinator {
    private const val SETTLE_DEBOUNCE_MS = 100
    private const val SETTLE_MAX_WAIT_MS = 260L
    private const val QUICK_RESIZE_DEBOUNCE_MS = 90
    private const val QUICK_RESIZE_MAX_WAIT_MS = 220L

    private class Entry {
        var canvasRef: WeakReference<Component>? = null
        var overlayRef: WeakReference<Window>? = null
        var overlayAlive: Boolean = false
        var latestBounds: OverlayHostBounds = OverlayHostBounds()
        var dragStateListener: ((Boolean) -> Unit)? = null
        var transitionHiddenListener: ((Boolean) -> Unit)? = null
        var isDragging: Boolean = false
        var isSettling: Boolean = false
        var settleStartedAtMs: Long = 0L
        var pendingRestoreAfterSettle: Boolean = false
        var settleTimer: Timer? = null
    }

    private val entries = WeakHashMap<Window, Entry>()

    private fun getOrCreate(ownerWindow: Window): Entry =
        entries.getOrPut(ownerWindow) { Entry() }

    /**
     * Returns true when Compose state (`overlayBounds`) should be updated.
     * Pure (x, y) translations during a drag are handled synchronously by Win32 `SetWindowPos`
     * without triggering Compose recomposition across `PlayerScreen` and `PersistentPlayerOsdHost`.
     */
    fun shouldEmitComposeBoundsUpdate(previous: OverlayHostBounds, next: OverlayHostBounds): Boolean {
        if (previous == next) return false
        if (previous.isVisible != next.isVisible) return true
        if (!next.isVisible) return true
        return previous.width != next.width || previous.height != next.height
    }

    fun registerCanvas(ownerWindow: Window, canvas: Component) {
        val overlay = synchronized(this) {
            val entry = getOrCreate(ownerWindow)
            entry.canvasRef = WeakReference(canvas)
            entry.overlayRef?.get()
        }
        if (overlay != null && overlay.isDisplayable && canvas.isDisplayable) {
            attachNativeSubclass(ownerWindow, overlay, canvas)
        }
    }

    fun unregisterCanvas(ownerWindow: Window, canvas: Component) {
        val (shouldDetach, overlayToHide) = synchronized(this) {
            val entry = entries[ownerWindow] ?: return
            if (entry.canvasRef?.get() === canvas) {
                entry.canvasRef = null
                entry.latestBounds = entry.latestBounds.copy(isVisible = false)
                entry.isDragging = false
                entry.isSettling = false
                entry.pendingRestoreAfterSettle = false
                entry.settleTimer?.stop()
                entry.settleTimer = null
                true to entry.overlayRef?.get()
            } else {
                false to null
            }
        }
        if (shouldDetach) {
            overlayToHide?.let { WindowsHwndHelper.hideOverlayNative(it) }
            WindowsHwndHelper.detachOverlaySyncSubclass(ownerWindow)
        }
    }

    fun registerOverlay(ownerWindow: Window, overlayWindow: Window, alive: Boolean) {
        val (canvas, needsAttach) = synchronized(this) {
            val entry = getOrCreate(ownerWindow)
            val sameOverlay = entry.overlayRef?.get() === overlayWindow
            entry.overlayRef = WeakReference(overlayWindow)
            entry.overlayAlive = alive
            val c = entry.canvasRef?.get()
            c to (!sameOverlay || !alive)
        }
        if (needsAttach && canvas != null && canvas.isDisplayable && overlayWindow.isDisplayable) {
            attachNativeSubclass(ownerWindow, overlayWindow, canvas)
        }
    }

    fun unregisterOverlay(ownerWindow: Window, overlayWindow: Window) {
        val shouldDetach = synchronized(this) {
            val entry = entries[ownerWindow] ?: return
            if (entry.overlayRef?.get() === overlayWindow) {
                entry.overlayRef = null
                entry.overlayAlive = false
                true
            } else {
                false
            }
        }
        if (shouldDetach) {
            WindowsHwndHelper.detachOverlaySyncSubclass(ownerWindow)
        }
    }

    fun registerDragStateListener(ownerWindow: Window, listener: (Boolean) -> Unit) {
        synchronized(this) {
            getOrCreate(ownerWindow).dragStateListener = listener
        }
    }

    fun unregisterDragStateListener(ownerWindow: Window, listener: (Boolean) -> Unit) {
        synchronized(this) {
            val entry = entries[ownerWindow] ?: return
            if (entry.dragStateListener === listener) {
                entry.dragStateListener = null
            }
        }
    }

    fun registerTransitionHiddenListener(ownerWindow: Window, listener: (Boolean) -> Unit) {
        synchronized(this) {
            getOrCreate(ownerWindow).transitionHiddenListener = listener
        }
    }

    fun unregisterTransitionHiddenListener(ownerWindow: Window, listener: (Boolean) -> Unit) {
        synchronized(this) {
            val entry = entries[ownerWindow] ?: return
            if (entry.transitionHiddenListener === listener) {
                entry.transitionHiddenListener = null
            }
        }
    }

    fun isTransitioning(ownerWindow: Window): Boolean = synchronized(this) {
        val entry = entries[ownerWindow] ?: return false
        entry.isDragging || entry.isSettling
    }

    private fun notifyTransitionHidden(ownerWindow: Window, hidden: Boolean) {
        val listener = synchronized(this) { entries[ownerWindow]?.transitionHiddenListener }
        listener?.invoke(hidden)
    }

    private fun notifyDragState(ownerWindow: Window, dragging: Boolean) {
        val listener = synchronized(this) { entries[ownerWindow]?.dragStateListener }
        listener?.invoke(dragging)
    }

    private fun attachNativeSubclass(ownerWindow: Window, overlay: Window, canvas: Component) {
        WindowsHwndHelper.attachOverlaySyncSubclass(
            ownerWindow = ownerWindow,
            overlayWindow = overlay,
            canvas = canvas,
            onDragStart = {
                EventQueue.invokeLater {
                    synchronized(this) {
                        val entry = getOrCreate(ownerWindow)
                        entry.isDragging = true
                        entry.isSettling = false
                        entry.settleTimer?.stop()
                    }
                    notifyTransitionHidden(ownerWindow, true)
                    notifyDragState(ownerWindow, true)
                }
            },
            onSizeMoveExit = { restoreHiddenByDrag ->
                EventQueue.invokeLater {
                    synchronized(this) {
                        getOrCreate(ownerWindow).isDragging = false
                    }
                    notifyDragState(ownerWindow, false)
                    scheduleSettledSync(
                        ownerWindow = ownerWindow,
                        restoreAfterSettle = restoreHiddenByDrag,
                        debounceMs = SETTLE_DEBOUNCE_MS,
                        maxWaitMs = SETTLE_MAX_WAIT_MS,
                    )
                }
            },
            onNonDragResize = { wasVisible ->
                EventQueue.invokeLater {
                    if (wasVisible) {
                        notifyTransitionHidden(ownerWindow, true)
                    }
                    scheduleSettledSync(
                        ownerWindow = ownerWindow,
                        restoreAfterSettle = wasVisible,
                        debounceMs = QUICK_RESIZE_DEBOUNCE_MS,
                        maxWaitMs = QUICK_RESIZE_MAX_WAIT_MS,
                    )
                }
            },
            onDpiChanged = { wasVisible ->
                EventQueue.invokeLater {
                    if (wasVisible) {
                        notifyTransitionHidden(ownerWindow, true)
                    }
                    scheduleSettledSync(
                        ownerWindow = ownerWindow,
                        restoreAfterSettle = wasVisible,
                        debounceMs = SETTLE_DEBOUNCE_MS,
                        maxWaitMs = SETTLE_MAX_WAIT_MS,
                    )
                }
            },
        )
    }

    /**
     * Keeps the overlay hidden while AWT/SwingPanel/Skiko finish resizing or switching monitor DPI
     * (`GraphicsConfiguration`), updating AWT bounds silently in the background and only revealing
     * the overlay once the canvas rectangle has settled.
     */
    private fun scheduleSettledSync(
        ownerWindow: Window,
        restoreAfterSettle: Boolean,
        debounceMs: Int = SETTLE_DEBOUNCE_MS,
        maxWaitMs: Long = SETTLE_MAX_WAIT_MS,
    ) {
        // Trigger an immediate silent AWT bounds sync while hidden so Skiko starts resizing its
        // backing swapchain / DPI density off-screen before the overlay becomes visible again.
        syncOverlayStateFromCanvas(ownerWindow, restoreHiddenByDrag = false)

        val now = System.currentTimeMillis()
        synchronized(this) {
            val entry = getOrCreate(ownerWindow)
            if (restoreAfterSettle) {
                entry.pendingRestoreAfterSettle = true
            }
            if (!entry.isSettling) {
                entry.isSettling = true
                entry.settleStartedAtMs = now
            }
            val elapsed = now - entry.settleStartedAtMs
            val delayMs = (maxWaitMs - elapsed)
                .coerceIn(16L, debounceMs.toLong())
                .toInt()
            entry.settleTimer?.stop()
            val timer = Timer(delayMs) {
                val shouldRestore = synchronized(this) {
                    val cur = entries[ownerWindow]
                    val restore = cur?.pendingRestoreAfterSettle == true
                    if (cur != null) {
                        cur.isSettling = false
                        cur.pendingRestoreAfterSettle = false
                        cur.settleTimer = null
                    }
                    restore
                }
                syncOverlayStateFromCanvas(ownerWindow, restoreHiddenByDrag = shouldRestore)
                notifyTransitionHidden(ownerWindow, false)
            }.apply {
                isRepeats = false
                start()
            }
            entry.settleTimer = timer
        }
    }

    /**
     * Reconciles AWT overlay bounds and cached [latestBounds] against the canvas after a native
     * drag/resize finishes (`WM_EXITSIZEMOVE`, `WM_DPICHANGED`, or non-drag `WM_SIZE`), then
     * re-snaps exact Win32 physical pixels and optionally restores the overlay without stealing focus.
     */
    fun syncOverlayStateFromCanvas(ownerWindow: Window, restoreHiddenByDrag: Boolean = false) {
        val snapshot = synchronized(this) {
            val entry = entries[ownerWindow] ?: return
            Triple(entry.canvasRef?.get(), entry.overlayRef?.get(), entry.overlayAlive)
        }
        val canvas = snapshot.first ?: return
        val overlay = snapshot.second ?: return
        val alive = snapshot.third
        if (!canvas.isDisplayable) return
        val loc = runCatching { canvas.locationOnScreen }.getOrNull() ?: return
        val next = OverlayHostBounds(
            x = loc.x,
            y = loc.y,
            width = canvas.width,
            height = canvas.height,
            isVisible = canvas.isShowing && canvas.width > 0 && canvas.height > 0,
        )
        synchronized(this) {
            getOrCreate(ownerWindow).latestBounds = next
        }
        if (restoreHiddenByDrag) {
            // Release transition suppression so TransparentOsdOverlayWindow cleanly re-opens via
            // AWT Window(visible = true) directly at the settled monitor DPI & exact new bounds,
            // avoiding stale Monitor-1 bitmaps and raw SW_SHOWNOACTIVATE white-box flashes.
            notifyTransitionHidden(ownerWindow, false)
            return
        }
        if (!alive && !overlay.isVisible) return
        if (!overlay.isDisplayable || !next.isVisible) return
        if (overlay.x != next.x ||
            overlay.y != next.y ||
            overlay.width != next.width ||
            overlay.height != next.height
        ) {
            overlay.setBounds(next.x, next.y, next.width, next.height)
            overlay.validate()
        }
        WindowsHwndHelper.syncOverlayBoundsToCanvas(overlay, canvas)
    }

    @Synchronized
    fun updateBounds(ownerWindow: Window, bounds: OverlayHostBounds) {
        getOrCreate(ownerWindow).latestBounds = bounds
    }

    @Synchronized
    fun getLatestBounds(ownerWindow: Window): OverlayHostBounds =
        entries[ownerWindow]?.latestBounds ?: OverlayHostBounds()

    /**
     * Synchronously aligns the registered overlay window (if alive/visible) to the registered mpv
     * canvas. Should be invoked on the AWT Event Dispatch Thread.
     */
    fun syncOverlayToCanvas(ownerWindow: Window, bounds: OverlayHostBounds? = null) {
        var shouldRescheduleSettle = false
        val snapshot = synchronized(this) {
            val entry = getOrCreate(ownerWindow)
            if (bounds != null) {
                entry.latestBounds = bounds
            }
            if (entry.isDragging) return
            if (entry.isSettling) {
                shouldRescheduleSettle = true
                null
            } else {
                Triple(entry.canvasRef?.get(), entry.overlayRef?.get(), entry.overlayAlive to entry.latestBounds)
            }
        }
        if (shouldRescheduleSettle) {
            scheduleSettledSync(ownerWindow, restoreAfterSettle = false)
            return
        }
        if (snapshot == null) return
        val canvas = snapshot.first
        val overlay = snapshot.second ?: return
        val (alive, targetBounds) = snapshot.third
        if (!alive) return
        if (!overlay.isDisplayable) return

        val awtSizeMatches = targetBounds.isVisible &&
            targetBounds.width > 0 &&
            targetBounds.height > 0 &&
            overlay.width == targetBounds.width &&
            overlay.height == targetBounds.height

        val win32Result = if (canvas != null && canvas.isDisplayable) {
            WindowsHwndHelper.syncOverlayBoundsToCanvas(overlay, canvas)
        } else {
            WindowsHwndHelper.OverlaySyncResult.SKIPPED
        }

        // Pure position moves are already complete via Win32 SetWindowPos (SWP_NOSIZE) with zero
        // Skiko surface churn. Always fall through to AWT setBounds whenever AWT's logical size
        // differs from targetBounds so Skiko resizes its backing swapchain and Compose recalculates
        // BoxWithConstraints (preventing right seams, stale narrow layout, and layered ghosting).
        if (awtSizeMatches &&
            (win32Result == WindowsHwndHelper.OverlaySyncResult.MOVED_ONLY ||
                win32Result == WindowsHwndHelper.OverlaySyncResult.UNCHANGED)
        ) {
            return
        }

        if (targetBounds.isVisible && targetBounds.width > 0 && targetBounds.height > 0) {
            if (overlay.x != targetBounds.x ||
                overlay.y != targetBounds.y ||
                overlay.width != targetBounds.width ||
                overlay.height != targetBounds.height
            ) {
                overlay.setBounds(targetBounds.x, targetBounds.y, targetBounds.width, targetBounds.height)
                overlay.validate()
                overlay.repaint()
            }
            if (canvas != null && canvas.isDisplayable) {
                // Re-snap exact physical client pixels after AWT setBounds to eliminate HiDPI drift
                WindowsHwndHelper.syncOverlayBoundsToCanvas(overlay, canvas)
            }
        }
    }
}
