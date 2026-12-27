package dev.aurefin.core.player

/**
 * Desktop-only extension of [AurefinPlayerController] for native window handle (`HWND`)
 * attachment used by Windows `libmpv` (`wid` direct rendering).
 */
interface DesktopHwndPlayerController : AurefinPlayerController {
    fun attachWindow(hwnd: Long)
    fun detachWindow()
}
