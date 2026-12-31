package dev.aurefin.core.player

/**
 * Desktop-only extension of [AurefinPlayerController] for native window handle (`HWND`)
 * attachment used by Windows `libmpv` (`wid` direct rendering).
 */
interface DesktopHwndPlayerController : AurefinPlayerController {
    fun attachWindow(hwnd: Long)
    fun detachWindow()
    fun setAssOverlay(id: Int, assData: String, resX: Int = 1920, resY: Int = 1080, zOrder: Int = 10) = Unit
    fun clearAssOverlay(id: Int) = Unit
}
