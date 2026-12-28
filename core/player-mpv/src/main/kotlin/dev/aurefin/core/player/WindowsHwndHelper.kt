package dev.aurefin.core.player

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import java.awt.Component
import java.awt.Window
import java.util.WeakHashMap
import javax.swing.SwingUtilities

/**
 * Win32 HWND helpers backed by JNA (zero illegal reflective access to sun.awt.windows).
 * Supports both Windows x64 and Windows ARM64.
 */
object WindowsHwndHelper {
    private val isWindows: Boolean = System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)

    // WinUser constants for owner-window attachment, borderless fullscreen, and taskbar suppression
    private const val GWLP_HWNDPARENT = -8
    private const val WS_EX_TRANSPARENT = 0x00000020
    private const val WS_EX_TOOLWINDOW = 0x00000080
    private const val WS_EX_APPWINDOW = 0x00040000
    private const val WS_EX_NOACTIVATE = 0x08000000
    private const val WS_OVERLAPPEDWINDOW = 0x00CF0000
    private const val WS_MAXIMIZE = 0x01000000
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE_BEFORE_20H1 = 19

    // MicrosoftTabletPenServiceProperty flags:
    // Disable Windows press-and-hold right-click emulation (0x01), tap feedback (0x08),
    // barrel feedback (0x10), and system flicks (0x10000) so long-press 2x speed works cleanly.
    private const val TABLET_PEN_SERVICE_PROP = "MicrosoftTabletPenServiceProperty"
    private const val TABLET_DISABLE_PRESS_AND_HOLD_FLAGS = 0x00010019L
    private const val GC_ALLGESTURES = 0x00000001

    // Win32 SetThreadExecutionState flags
    internal const val ES_SYSTEM_REQUIRED = 0x00000001
    internal const val ES_DISPLAY_REQUIRED = 0x00000002
    internal const val ES_CONTINUOUS = 0x80000000.toInt()

    @Structure.FieldOrder("dwID", "dwWant", "dwBlock")
    class GestureConfig : Structure() {
        @JvmField var dwID: Int = 0
        @JvmField var dwWant: Int = 0
        @JvmField var dwBlock: Int = 0
    }

    private interface DwmapiLibrary : StdCallLibrary {
        fun DwmSetWindowAttribute(
            hwnd: WinDef.HWND,
            dwAttribute: Int,
            pvAttribute: IntByReference,
            cbAttribute: Int,
        ): Int
    }

    private interface Imm32Library : StdCallLibrary {
        fun ImmAssociateContext(hWnd: WinDef.HWND, hIMC: Pointer?): Pointer?
    }

    private interface Kernel32PowerLibrary : StdCallLibrary {
        fun SetThreadExecutionState(esFlags: Int): Int
        fun GetCurrentProcess(): Pointer
        fun K32EmptyWorkingSet(hProcess: Pointer): Boolean
    }

    private interface User32TouchLibrary : StdCallLibrary {
        fun SetPropW(
            hWnd: WinDef.HWND,
            lpString: com.sun.jna.WString,
            hData: Pointer,
        ): Boolean

        fun SetGestureConfig(
            hWnd: WinDef.HWND,
            dwReserved: Int,
            cIDs: Int,
            pGestureConfig: GestureConfig,
            cbSize: Int,
        ): Boolean
    }

    private val user32Touch: User32TouchLibrary? by lazy {
        if (!isWindows) null
        else runCatching { Native.load("user32", User32TouchLibrary::class.java, W32APIOptions.DEFAULT_OPTIONS) }.getOrNull()
    }

    private val dwmapi: DwmapiLibrary? by lazy {
        if (!isWindows) null
        else runCatching { Native.load("dwmapi", DwmapiLibrary::class.java, W32APIOptions.DEFAULT_OPTIONS) }.getOrNull()
    }

    private val imm32: Imm32Library? by lazy {
        if (!isWindows) null
        else runCatching { Native.load("imm32", Imm32Library::class.java, W32APIOptions.DEFAULT_OPTIONS) }.getOrNull()
    }

    private val kernel32Power: Kernel32PowerLibrary? by lazy {
        if (!isWindows) null
        else runCatching { Native.load("kernel32", Kernel32PowerLibrary::class.java, W32APIOptions.DEFAULT_OPTIONS) }.getOrNull()
    }

    /** Tracked strictly on the AWT EDT so SetThreadExecutionState acquire/release stay thread-affine. */
    private var keepScreenOnActive: Boolean = false

    /** IME contexts detached by [disableImeForWindow], restored by [restoreImeForWindow]. */
    private val savedImeContexts = WeakHashMap<Window, Pointer>()

    /**
     * Hints Windows to trim clean/unused pages from the process working set (e.g. after
     * tearing down libmpv/D3D11 playback or after background minimize GC).
     */
    fun trimProcessWorkingSet(): Boolean {
        if (!isWindows) return false
        val api = kernel32Power ?: return false
        return runCatching {
            api.K32EmptyWorkingSet(api.GetCurrentProcess())
        }.getOrDefault(false)
    }

    /**
     * Enables Windows 10/11 native dark title bar (`DWMWA_USE_IMMERSIVE_DARK_MODE`) so the
     * system window chrome blends cleanly with Aurefin's dark Material 3 Expressive surfaces.
     */
    fun applyImmersiveDarkTitleBar(window: Window, dark: Boolean = true): Boolean {
        if (!isWindows || !window.isDisplayable) return false
        val api = dwmapi ?: return false
        return runCatching {
            val ptr = Native.getWindowPointer(window) ?: return false
            val hwnd = WinDef.HWND(ptr)
            val enabled = IntByReference(if (dark) 1 else 0)
            val hr = api.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE, enabled, 4)
            if (hr >= 0) {
                true
            } else {
                api.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE_BEFORE_20H1, enabled, 4) >= 0
            }
        }.getOrDefault(false)
    }

    private data class SavedWindowPlacement(
        val style: Int,
        val placement: WinUser.WINDOWPLACEMENT,
    )

    private val savedFullscreenStates = WeakHashMap<Window, SavedWindowPlacement>()

    /**
     * Resolves the native OS window handle (Windows HWND) for a displayable heavyweight AWT Component
     * (such as a java.awt.Canvas mounted inside SwingPanel).
     */
    fun getComponentHwnd(component: Component): Long {
        if (!component.isDisplayable) return 0L
        return runCatching { Native.getComponentID(component) }.getOrDefault(0L)
    }

    /**
     * Native Win32 borderless windowed fullscreen (Raymond Chen standard pattern):
     * - Zero AWT peer recreation (main HWND stays intact for libmpv & transparent OSD owner).
     * - Entering strips WS_OVERLAPPEDWINDOW/WS_MAXIMIZE and spans the current monitor's rcMonitor.
     * - Exiting restores GWL_STYLE + WINDOWPLACEMENT in one atomic DWM frame — directly back to
     *   Maximized or exact previous Floating bounds with zero shrink-then-expand flicker.
     *
     * @return true if handled natively on Windows, false on non-Windows platforms.
     */
    fun setBorderlessFullscreen(window: Window, fullscreen: Boolean): Boolean {
        if (!isWindows || !window.isDisplayable) return false
        return runCatching {
            val ptr = Native.getWindowPointer(window) ?: return false
            val hwnd = WinDef.HWND(ptr)
            val user32 = User32.INSTANCE

            if (fullscreen) {
                if (savedFullscreenStates.containsKey(window)) return true

                val placement = WinUser.WINDOWPLACEMENT()
                placement.length = placement.size()
                user32.GetWindowPlacement(hwnd, placement)
                val style = user32.GetWindowLong(hwnd, WinUser.GWL_STYLE)
                savedFullscreenStates[window] = SavedWindowPlacement(style = style, placement = placement)

                val monitor = user32.MonitorFromWindow(hwnd, WinUser.MONITOR_DEFAULTTONEAREST)
                val monitorInfo = WinUser.MONITORINFO()
                monitorInfo.cbSize = monitorInfo.size()
                user32.GetMonitorInfo(monitor, monitorInfo)
                val rc = monitorInfo.rcMonitor

                val fullscreenStyle = style and (WS_OVERLAPPEDWINDOW or WS_MAXIMIZE).inv()
                user32.SetWindowLong(hwnd, WinUser.GWL_STYLE, fullscreenStyle)
                user32.SetWindowPos(
                    hwnd,
                    WinDef.HWND(Pointer.createConstant(0L)), // HWND_TOP
                    rc.left,
                    rc.top,
                    rc.right - rc.left,
                    rc.bottom - rc.top,
                    WinUser.SWP_NOOWNERZORDER or WinUser.SWP_FRAMECHANGED,
                )
            } else {
                val saved = savedFullscreenStates.remove(window) ?: return true
                user32.SetWindowLong(hwnd, WinUser.GWL_STYLE, saved.style)
                user32.SetWindowPlacement(hwnd, saved.placement)
                user32.SetWindowPos(
                    hwnd,
                    null,
                    0,
                    0,
                    0,
                    0,
                    WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE or WinUser.SWP_NOZORDER or
                        WinUser.SWP_NOOWNERZORDER or WinUser.SWP_FRAMECHANGED,
                )
            }
            window.revalidate()
            true
        }.getOrDefault(false)
    }

    /**
     * Configures a transparent Compose OSD overlay Window on Windows so that:
     * 1. It is owned by [ownerWindow] (stays strictly above the owner's mpv HWND in Z-order,
     *    without floating over unrelated apps like alwaysOnTop would).
     * 2. It carries WS_EX_TOOLWINDOW so it never pollutes the Windows taskbar or Alt+Tab switcher.
     */
    fun attachOverlayToOwner(overlayWindow: Window, ownerWindow: Window) {
        if (!isWindows || !overlayWindow.isDisplayable || !ownerWindow.isDisplayable) return
        runCatching {
            val overlayPtr = Native.getWindowPointer(overlayWindow) ?: return
            val ownerPtr = Native.getWindowPointer(ownerWindow) ?: return
            val overlayHwnd = WinDef.HWND(overlayPtr)
            if (Pointer.nativeValue(ownerPtr) != 0L) {
                User32.INSTANCE.SetWindowLongPtr(
                    overlayHwnd,
                    GWLP_HWNDPARENT,
                    ownerPtr,
                )
            }
            val exStyle = User32.INSTANCE.GetWindowLong(overlayHwnd, WinUser.GWL_EXSTYLE)
            val desiredExStyle = (exStyle or WS_EX_TOOLWINDOW) and WS_EX_APPWINDOW.inv()
            if (desiredExStyle != exStyle) {
                User32.INSTANCE.SetWindowLong(overlayHwnd, WinUser.GWL_EXSTYLE, desiredExStyle)
            }
            User32.INSTANCE.SetWindowPos(
                overlayHwnd,
                WinDef.HWND(Pointer.createConstant(0L)), // HWND_TOP
                0,
                0,
                0,
                0,
                WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE or WinUser.SWP_NOACTIVATE or WinUser.SWP_FRAMECHANGED,
            )
        }
    }

    /**
     * Dynamically toggles Win32 click-through (`WS_EX_TRANSPARENT | WS_EX_NOACTIVATE`) on the
     * transparent OSD overlay window so lightweight gesture HUDs never steal pointer capture
     * from an in-progress drag or long-press on the underlying `MpvRenderCanvas`.
     */
    fun setOverlayClickThrough(overlayWindow: Window, clickThrough: Boolean) {
        if (!isWindows || !overlayWindow.isDisplayable) return
        runCatching {
            val overlayPtr = Native.getWindowPointer(overlayWindow) ?: return
            val overlayHwnd = WinDef.HWND(overlayPtr)
            val exStyle = User32.INSTANCE.GetWindowLong(overlayHwnd, WinUser.GWL_EXSTYLE)
            val flags = WS_EX_TRANSPARENT or WS_EX_NOACTIVATE
            val desired = if (clickThrough) {
                exStyle or flags
            } else {
                exStyle and flags.inv()
            }
            if (desired != exStyle) {
                User32.INSTANCE.SetWindowLong(overlayHwnd, WinUser.GWL_EXSTYLE, desired)
                User32.INSTANCE.SetWindowPos(
                    overlayHwnd,
                    null,
                    0,
                    0,
                    0,
                    0,
                    WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE or WinUser.SWP_NOZORDER or
                        WinUser.SWP_NOACTIVATE or WinUser.SWP_FRAMECHANGED,
                )
            }
        }
    }

    /**
     * Detaches the Windows IME from [window] so single-letter player shortcuts (I / N / M / A / S /
     * C / V / P / H ...) arrive as plain key events instead of starting an IME composition that
     * swallows the key and pops up the candidate window. Only safe for windows without any text
     * input; call [restoreImeForWindow] when text entry becomes possible again.
     */
    fun disableImeForWindow(window: Window) {
        if (!isWindows || !window.isDisplayable) return
        if (synchronized(savedImeContexts) { savedImeContexts.containsKey(window) }) return
        runCatching {
            val windowPtr = Native.getWindowPointer(window) ?: return
            val hwnd = WinDef.HWND(windowPtr)
            val previous = imm32?.ImmAssociateContext(hwnd, null) ?: return
            synchronized(savedImeContexts) { savedImeContexts[window] = previous }
        }
    }

    /** Re-attaches the IME context that [disableImeForWindow] detached, if any. */
    fun restoreImeForWindow(window: Window) {
        if (!isWindows || !window.isDisplayable) return
        runCatching {
            val previous = synchronized(savedImeContexts) { savedImeContexts.remove(window) } ?: return
            val windowPtr = Native.getWindowPointer(window) ?: return
            imm32?.ImmAssociateContext(WinDef.HWND(windowPtr), previous)
        }
    }

    internal fun computeExecutionStateFlags(keepOn: Boolean): Int = if (keepOn) {
        ES_CONTINUOUS or ES_DISPLAY_REQUIRED or ES_SYSTEM_REQUIRED
    } else {
        ES_CONTINUOUS
    }

    /**
     * Prevents or restores automatic Windows display sleep / system idle sleep via
     * `kernel32.SetThreadExecutionState`. Because execution state flags are per-thread in Win32,
     * all calls are serialized onto the AWT Event Dispatch Thread so acquire and release always
     * execute on the same long-lived thread.
     */
    fun setKeepScreenOn(keepOn: Boolean) {
        if (!isWindows) return
        val apply = {
            if (keepScreenOnActive != keepOn) {
                val api = kernel32Power
                if (api != null) {
                    val prev = runCatching {
                        api.SetThreadExecutionState(computeExecutionStateFlags(keepOn))
                    }.getOrDefault(0)
                    if (prev != 0) {
                        keepScreenOnActive = keepOn
                    }
                }
            }
        }
        if (SwingUtilities.isEventDispatchThread()) {
            apply()
        } else {
            SwingUtilities.invokeLater(apply)
        }
    }

    /**
     * Disables Windows touch press-and-hold right-click emulation, system flicks, and legacy
     * `WM_GESTURE` hold-back across [component] AND all of its heavyweight child HWNDs
     * (including Skiko's internal `SkiaLayer` canvas and `libmpv` child windows), so Windows
     * delivers `WM_LBUTTONDOWN` immediately on finger contact and `WM_LBUTTONUP` on lift.
     */
    fun disableWindowsPressAndHold(component: Component): Boolean {
        if (!isWindows || !component.isDisplayable) return false
        val api = user32Touch ?: return false
        return runCatching {
            val hwndPtr = if (component is Window) {
                Native.getWindowPointer(component)
            } else {
                val id = getComponentHwnd(component)
                if (id != 0L) Pointer.createConstant(id) else null
            } ?: return false
            val rootHwnd = WinDef.HWND(hwndPtr)
            applyDirectTouchFlagsToHwnd(api, rootHwnd)
            User32.INSTANCE.EnumChildWindows(
                rootHwnd,
                { childHwnd, _ ->
                    applyDirectTouchFlagsToHwnd(api, childHwnd)
                    true
                },
                null,
            )
            true
        }.getOrDefault(false)
    }

    private fun applyDirectTouchFlagsToHwnd(api: User32TouchLibrary, hwnd: WinDef.HWND) {
        runCatching {
            api.SetPropW(
                hwnd,
                com.sun.jna.WString(TABLET_PEN_SERVICE_PROP),
                Pointer.createConstant(TABLET_DISABLE_PRESS_AND_HOLD_FLAGS),
            )
        }
        runCatching {
            val cfg = GestureConfig().apply {
                dwID = 0
                dwWant = 0
                dwBlock = GC_ALLGESTURES
                write()
            }
            api.SetGestureConfig(hwnd, 0, 1, cfg, cfg.size())
        }
    }
}
