package dev.aurefin.feature.player

import dev.aurefin.core.player.WindowsHwndHelper
import java.awt.Component
import java.awt.Window
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * Direct synchronous EDT bridge between [MpvVideoSurface] (heavyweight mpv Canvas) and
 * [TransparentOsdOverlayWindow] for a given [ownerWindow].
 *
 * Moving the overlay HWND directly via Win32 `SetWindowPos` inside AWT move/resize listeners
 * bypasses the multi-hop Compose state -> recomposition -> LaunchedEffect -> AWT `setBounds`
 * pipeline that caused severe drag lag and ghosting.
 */
internal object DesktopOsdBoundsCoordinator {
    private class Entry {
        var canvasRef: WeakReference<Component>? = null
        var overlayRef: WeakReference<Window>? = null
        var overlayAlive: Boolean = false
        var latestBounds: OverlayHostBounds = OverlayHostBounds()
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

    @Synchronized
    fun registerCanvas(ownerWindow: Window, canvas: Component) {
        getOrCreate(ownerWindow).canvasRef = WeakReference(canvas)
    }

    @Synchronized
    fun unregisterCanvas(ownerWindow: Window, canvas: Component) {
        val entry = entries[ownerWindow] ?: return
        if (entry.canvasRef?.get() === canvas) {
            entry.canvasRef = null
            entry.latestBounds = entry.latestBounds.copy(isVisible = false)
        }
    }

    @Synchronized
    fun registerOverlay(ownerWindow: Window, overlayWindow: Window, alive: Boolean) {
        val entry = getOrCreate(ownerWindow)
        entry.overlayRef = WeakReference(overlayWindow)
        entry.overlayAlive = alive
    }

    @Synchronized
    fun unregisterOverlay(ownerWindow: Window, overlayWindow: Window) {
        val entry = entries[ownerWindow] ?: return
        if (entry.overlayRef?.get() === overlayWindow) {
            entry.overlayRef = null
            entry.overlayAlive = false
        }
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
        val snapshot = synchronized(this) {
            val entry = getOrCreate(ownerWindow)
            if (bounds != null) {
                entry.latestBounds = bounds
            }
            Triple(entry.canvasRef?.get(), entry.overlayRef?.get(), entry.overlayAlive to entry.latestBounds)
        }
        val canvas = snapshot.first
        val overlay = snapshot.second ?: return
        val (alive, targetBounds) = snapshot.third
        if (!alive && !overlay.isVisible) return
        if (!overlay.isDisplayable) return

        val win32Result = if (canvas != null && canvas.isDisplayable) {
            WindowsHwndHelper.syncOverlayBoundsToCanvas(overlay, canvas)
        } else {
            WindowsHwndHelper.OverlaySyncResult.SKIPPED
        }

        // Pure position moves are already complete on the GPU via Win32 SetWindowPos (SWP_NOSIZE)
        // with zero Skiko surface churn. Only invoke AWT setBounds when size changed (so Skiko
        // resizes its backing swapchain) or when Win32 sync was skipped (e.g. non-Windows).
        if (win32Result == WindowsHwndHelper.OverlaySyncResult.MOVED_ONLY ||
            win32Result == WindowsHwndHelper.OverlaySyncResult.UNCHANGED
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
            }
            if (canvas != null && canvas.isDisplayable) {
                // Re-snap exact physical pixels after AWT setBounds to eliminate HiDPI rounding drift
                WindowsHwndHelper.syncOverlayBoundsToCanvas(overlay, canvas)
            }
        }
    }
}
