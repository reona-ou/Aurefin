package dev.aurefin.core.player

import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinDef
import com.sun.jna.platform.win32.WinUser
import com.sun.jna.ptr.IntByReference
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.StdCallLibrary.StdCallCallback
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
    private const val GCLP_HBRBACKGROUND = -10
    private const val GCL_STYLE = -26
    private const val CS_VREDRAW = 0x0001
    private const val CS_HREDRAW = 0x0002
    internal const val WS_EX_TRANSPARENT = 0x00000020
    internal const val WS_EX_TOOLWINDOW = 0x00000080
    internal const val WS_EX_APPWINDOW = 0x00040000
    internal const val WS_EX_NOACTIVATE = 0x08000000
    private const val WS_OVERLAPPEDWINDOW = 0x00CF0000
    private const val WS_MAXIMIZE = 0x01000000
    private const val WS_CLIPCHILDREN = 0x02000000
    private const val WS_CLIPSIBLINGS = 0x04000000
    private const val DWMWA_NCRENDERING_POLICY = 2
    private const val DWMWA_TRANSITIONS_FORCEDISABLED = 3
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE = 20
    private const val DWMWA_USE_IMMERSIVE_DARK_MODE_BEFORE_20H1 = 19
    private const val DWMWA_WINDOW_CORNER_PREFERENCE = 33
    private const val DWMWA_BORDER_COLOR = 34
    private const val DWMWA_CAPTION_COLOR = 35
    private const val DWMWCP_ROUND = 2
    private const val DWMNCRP_ENABLED = 2
    private const val DWMWA_COLOR_DEFAULT = 0xFFFFFFFF.toInt()
    private const val DARK_CAPTION_COLORREF = 0x0015100E // #0E1015 in 0x00BBGGRR
    private const val DARK_BORDER_COLORREF = 0x0026221F
    private const val WM_DESTROY = 0x0002
    private const val WM_MOVE = 0x0003
    private const val WM_SIZE = 0x0005
    private const val WM_CLOSE = 0x0010
    private const val WM_ERASEBKGND = 0x0014
    private const val WM_WINDOWPOSCHANGED = 0x0047
    private const val WM_NCDESTROY = 0x0082
    private const val WM_NCCALCSIZE = 0x0083
    private const val WM_NCHITTEST = 0x0084
    private const val WM_NCACTIVATE = 0x0086
    private const val WM_SYSCOMMAND = 0x0112
    private const val SC_MINIMIZE = 0xF020L
    private const val SC_MAXIMIZE = 0xF030L
    private const val SC_RESTORE = 0xF120L
    private const val WM_MOVING = 0x0216
    private const val WM_ENTERSIZEMOVE = 0x0231
    private const val WM_EXITSIZEMOVE = 0x0232
    private const val WM_DPICHANGED = 0x02E0
    private const val WM_APP_INSTALL_NOERASE = 0x8041
    private const val WM_APP_INSTALL_CUSTOM_FRAME = 0x8042
    private const val SIZE_MINIMIZED = 1
    private const val SM_CXSIZEFRAME = 32
    private const val SM_CYSIZEFRAME = 33
    private const val SM_CXPADDEDBORDER = 92
    internal const val HTTRANSPARENT = -1
    internal const val HTCLIENT = 1
    internal const val HTCAPTION = 2
    internal const val HTLEFT = 10
    internal const val HTRIGHT = 11
    internal const val HTTOP = 12
    internal const val HTTOPLEFT = 13
    internal const val HTTOPRIGHT = 14
    internal const val HTBOTTOM = 15
    internal const val HTBOTTOMLEFT = 16
    internal const val HTBOTTOMRIGHT = 17
    private const val SWP_NOREDRAW = 0x0008
    private const val SWP_HIDEWINDOW = 0x0080
    private const val SWP_NOSENDCHANGING = 0x0400
    private const val SILENT_HIDE_FLAGS =
        SWP_HIDEWINDOW or WinUser.SWP_NOACTIVATE or WinUser.SWP_NOZORDER or
            WinUser.SWP_NOOWNERZORDER or WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE or
            SWP_NOSENDCHANGING
    private const val OSD_SUBCLASS_ID = 0x41555246L // 'AURF'
    private const val NOERASE_SUBCLASS_ID = 0x41555247L // 'AURG'
    private const val CUSTOM_FRAME_SUBCLASS_ID = 0x41555248L // 'AURH'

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

    @Structure.FieldOrder("cxLeftWidth", "cxRightWidth", "cyTopHeight", "cyBottomHeight")
    class DwmMargins(
        @JvmField var cxLeftWidth: Int = 0,
        @JvmField var cxRightWidth: Int = 0,
        @JvmField var cyTopHeight: Int = 0,
        @JvmField var cyBottomHeight: Int = 0,
    ) : Structure()

    private interface DwmapiLibrary : StdCallLibrary {
        fun DwmSetWindowAttribute(
            hwnd: WinDef.HWND,
            dwAttribute: Int,
            pvAttribute: IntByReference,
            cbAttribute: Int,
        ): Int

        fun DwmExtendFrameIntoClientArea(
            hWnd: WinDef.HWND,
            pMarInset: DwmMargins,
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

        fun ClientToScreen(
            hWnd: WinDef.HWND,
            lpPoint: WinDef.POINT,
        ): Boolean
    }

    private const val WH_CALLWNDPROC = 4

    @Structure.FieldOrder("lParam", "wParam", "message", "hwnd")
    class CwpStruct(p: Pointer? = null) : Structure(p) {
        @JvmField var lParam: WinDef.LPARAM = WinDef.LPARAM(0)
        @JvmField var wParam: WinDef.WPARAM = WinDef.WPARAM(0)
        @JvmField var message: Int = 0
        @JvmField var hwnd: WinDef.HWND? = null

        init {
            if (p != null) {
                read()
            }
        }
    }

    private interface CallWndProc : StdCallCallback {
        fun callback(nCode: Int, wParam: WinDef.WPARAM, lParam: Pointer?): WinDef.LRESULT
    }

    private interface NoEraseSubclassProc : StdCallCallback {
        fun callback(
            hWnd: WinDef.HWND,
            uMsg: Int,
            wParam: WinDef.WPARAM,
            lParam: WinDef.LPARAM,
            uIdSubclass: Pointer?,
            dwRefData: Pointer?,
        ): WinDef.LRESULT
    }

    private interface Comctl32SubclassLibrary : StdCallLibrary {
        fun SetWindowSubclass(
            hWnd: WinDef.HWND,
            pfnSubclass: NoEraseSubclassProc,
            uIdSubclass: Pointer,
            dwRefData: Pointer?,
        ): Boolean

        fun RemoveWindowSubclass(
            hWnd: WinDef.HWND,
            pfnSubclass: NoEraseSubclassProc,
            uIdSubclass: Pointer,
        ): Boolean

        fun DefSubclassProc(
            hWnd: WinDef.HWND,
            uMsg: Int,
            wParam: WinDef.WPARAM,
            lParam: WinDef.LPARAM,
        ): WinDef.LRESULT
    }

    private interface Gdi32BrushLibrary : StdCallLibrary {
        fun CreateSolidBrush(crColor: Int): Pointer?
    }

    private interface User32HookLibrary : StdCallLibrary {
        fun SetWindowsHookExW(
            idHook: Int,
            lpfn: CallWndProc,
            hmod: Pointer?,
            dwThreadId: Int,
        ): Pointer?

        fun UnhookWindowsHookEx(hhk: Pointer): Boolean

        fun CallNextHookEx(
            hhk: Pointer?,
            nCode: Int,
            wParam: WinDef.WPARAM,
            lParam: Pointer?,
        ): WinDef.LRESULT

        fun SendMessageW(
            hWnd: WinDef.HWND,
            msg: Int,
            wParam: WinDef.WPARAM,
            lParam: WinDef.LPARAM,
        ): WinDef.LRESULT

        fun PostMessageW(
            hWnd: WinDef.HWND,
            msg: Int,
            wParam: WinDef.WPARAM,
            lParam: WinDef.LPARAM,
        ): Boolean

        fun SetClassLongPtrW(
            hWnd: WinDef.HWND,
            nIndex: Int,
            dwNewLong: Pointer?,
        ): Pointer?

        fun GetClassLongPtrW(
            hWnd: WinDef.HWND,
            nIndex: Int,
        ): Pointer?

        fun IsZoomed(hWnd: WinDef.HWND): Boolean

        fun IsIconic(hWnd: WinDef.HWND): Boolean

        fun GetDpiForWindow(hWnd: WinDef.HWND): Int

        fun GetSystemMetricsForDpi(nIndex: Int, dpi: Int): Int
    }

    private class OverlaySubclassRegistration(
        val hookHandle: Pointer,
        val callback: CallWndProc,
        val ownerHwndPtr: Long,
        val overlayHwndPtr: Long,
        val canvasHwndPtr: Long,
        @Volatile var isDragging: Boolean = false,
        @Volatile var hiddenByDrag: Boolean = false,
        @Volatile var lastOwnerClientSize: Long = -1L,
    )

    private val user32Hook: User32HookLibrary? by lazy {
        if (!isWindows) null
        else runCatching { Native.load("user32", User32HookLibrary::class.java, W32APIOptions.DEFAULT_OPTIONS) }.getOrNull()
    }

    private val comctl32: Comctl32SubclassLibrary? by lazy {
        if (!isWindows) null
        else runCatching { Native.load("comctl32", Comctl32SubclassLibrary::class.java, W32APIOptions.DEFAULT_OPTIONS) }.getOrNull()
    }

    private val gdi32Brush: Gdi32BrushLibrary? by lazy {
        if (!isWindows) null
        else runCatching { Native.load("gdi32", Gdi32BrushLibrary::class.java, W32APIOptions.DEFAULT_OPTIONS) }.getOrNull()
    }

    private val darkFrameBrush: Pointer? by lazy {
        gdi32Brush?.let { runCatching { it.CreateSolidBrush(DARK_CAPTION_COLORREF) }.getOrNull() }
    }

    private val activeNoEraseSubclasses = WeakHashMap<Window, NoEraseSubclassProc>()
    private val activeCustomFrameSubclasses = WeakHashMap<Window, Pair<NoEraseSubclassProc, NoEraseSubclassProc>>()
    private val fullscreenHwndPtrs = java.util.concurrent.ConcurrentHashMap.newKeySet<Long>()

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

    private val activeOverlaySubclasses = WeakHashMap<Window, OverlaySubclassRegistration>()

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
            // Also lock Win11 22H2+ native caption and border color so maximize/restore transitions
            // never flash a light caption bar.
            val captionColor = IntByReference(if (dark) DARK_CAPTION_COLORREF else DWMWA_COLOR_DEFAULT)
            val borderColor = IntByReference(if (dark) DARK_BORDER_COLORREF else DWMWA_COLOR_DEFAULT)
            runCatching { api.DwmSetWindowAttribute(hwnd, DWMWA_CAPTION_COLOR, captionColor, 4) }
            runCatching { api.DwmSetWindowAttribute(hwnd, DWMWA_BORDER_COLOR, borderColor, 4) }
            if (hr >= 0) {
                true
            } else {
                api.DwmSetWindowAttribute(hwnd, DWMWA_USE_IMMERSIVE_DARK_MODE_BEFORE_20H1, enabled, 4) >= 0
            }
        }.getOrDefault(false)
    }

    /**
     * Mitigates the 1-frame classic/white flash when maximizing or restoring an AWT `JFrame`
     * (`ComposeWindow`) on Windows 10/11:
     * 1. Locks DWM non-client rendering (`DWMWA_NCRENDERING_POLICY = ENABLED`) and disables the
     *    DWM zoom transition animation (`DWMWA_TRANSITIONS_FORCEDISABLED = 1`) that otherwise
     *    snapshots a half-resized GDI/Skiko frame.
     * 2. Uses a synchronous `WH_CALLWNDPROC` + `SendMessageW` trampoline onto the `AWT-Windows`
     *    owning thread so `comctl32.SetWindowSubclass` actually succeeds on `topHwnd` and its
     *    heavyweight `SunAwtCanvas` (`SkiaLayer`) child HWNDs, swallowing `WM_ERASEBKGND`.
     * 3. Replaces `SunAwtFrame`'s class background brush with a dark solid brush, sets
     *    `SunAwtCanvas`'s class brush to NULL (preserving transparent overlay windows), and adds
     *    `WS_CLIPCHILDREN | WS_CLIPSIBLINGS`.
     */
    fun applyAntiFlickerFrameFix(window: Window, disableTransitions: Boolean = false): Boolean {
        if (!isWindows || !window.isDisplayable) return false
        val hookApi = user32Hook ?: return false
        val subApi = comctl32 ?: return false
        val dwm = dwmapi
        return runCatching {
            val ptr = Native.getWindowPointer(window) ?: return false
            val topHwnd = WinDef.HWND(ptr)
            val topPtrVal = Pointer.nativeValue(ptr)
            if (topPtrVal == 0L) return false

            if (dwm != null) {
                runCatching {
                    dwm.DwmSetWindowAttribute(topHwnd, DWMWA_NCRENDERING_POLICY, IntByReference(DWMNCRP_ENABLED), 4)
                }
                if (disableTransitions) {
                    runCatching {
                        dwm.DwmSetWindowAttribute(topHwnd, DWMWA_TRANSITIONS_FORCEDISABLED, IntByReference(1), 4)
                    }
                }
            }

            val ownerThreadId = User32.INSTANCE.GetWindowThreadProcessId(topHwnd, null)
            if (ownerThreadId == 0) return false

            val subclassIdPtr = Pointer.createConstant(NOERASE_SUBCLASS_ID)
            val proc = synchronized(activeNoEraseSubclasses) {
                activeNoEraseSubclasses.getOrPut(window) {
                    lateinit var self: NoEraseSubclassProc
                    self = object : NoEraseSubclassProc {
                        override fun callback(
                            hWnd: WinDef.HWND,
                            uMsg: Int,
                            wParam: WinDef.WPARAM,
                            lParam: WinDef.LPARAM,
                            uIdSubclass: Pointer?,
                            dwRefData: Pointer?,
                        ): WinDef.LRESULT {
                            if (uMsg == WM_ERASEBKGND) {
                                return WinDef.LRESULT(1L)
                            }
                            if (uMsg == WM_NCDESTROY) {
                                runCatching { subApi.RemoveWindowSubclass(hWnd, self, subclassIdPtr) }
                            }
                            return subApi.DefSubclassProc(hWnd, uMsg, wParam, lParam)
                        }
                    }
                    self
                }
            }

            val msgOffset = Native.POINTER_SIZE.toLong() * 2L
            var installedCount = 0
            val trampoline = object : CallWndProc {
                override fun callback(nCode: Int, wParam: WinDef.WPARAM, lParam: Pointer?): WinDef.LRESULT {
                    if (nCode >= 0 && lParam != null && lParam.getInt(msgOffset) == WM_APP_INSTALL_NOERASE) {
                        val cwp = CwpStruct(lParam)
                        val msgHwndVal = cwp.hwnd?.pointer?.let { Pointer.nativeValue(it) } ?: 0L
                        if (msgHwndVal == topPtrVal) {
                            // Patch top-level SunAwtFrame with dark class brush + clip flags + WM_ERASEBKGND swallow
                            runCatching {
                                darkFrameBrush?.let { brush ->
                                    hookApi.SetClassLongPtrW(topHwnd, GCLP_HBRBACKGROUND, brush)
                                }
                                val style = User32.INSTANCE.GetWindowLong(topHwnd, WinUser.GWL_STYLE)
                                User32.INSTANCE.SetWindowLong(
                                    topHwnd,
                                    WinUser.GWL_STYLE,
                                    style or WS_CLIPCHILDREN or WS_CLIPSIBLINGS,
                                )
                                if (subApi.SetWindowSubclass(topHwnd, proc, subclassIdPtr, null)) {
                                    installedCount++
                                }
                            }
                            // Patch heavyweight child HWNDs (SkiaLayer / SunAwtCanvas) with NULL class brush
                            // (never opaque brush, so TransparentOsdOverlayWindow's SunAwtCanvas stays transparent)
                            runCatching {
                                User32.INSTANCE.EnumChildWindows(
                                    topHwnd,
                                    { childHwnd, _ ->
                                        runCatching {
                                            hookApi.SetClassLongPtrW(childHwnd, GCLP_HBRBACKGROUND, null)
                                            val cStyle = User32.INSTANCE.GetWindowLong(childHwnd, WinUser.GWL_STYLE)
                                            User32.INSTANCE.SetWindowLong(
                                                childHwnd,
                                                WinUser.GWL_STYLE,
                                                cStyle or WS_CLIPCHILDREN or WS_CLIPSIBLINGS,
                                            )
                                            if (subApi.SetWindowSubclass(childHwnd, proc, subclassIdPtr, null)) {
                                                installedCount++
                                            }
                                        }
                                        true
                                    },
                                    null,
                                )
                            }
                        }
                    }
                    return hookApi.CallNextHookEx(null, nCode, wParam, lParam)
                }
            }

            val hHook = hookApi.SetWindowsHookExW(WH_CALLWNDPROC, trampoline, null, ownerThreadId)
            if (hHook != null) {
                try {
                    hookApi.SendMessageW(topHwnd, WM_APP_INSTALL_NOERASE, WinDef.WPARAM(0), WinDef.LPARAM(0))
                } finally {
                    runCatching { hookApi.UnhookWindowsHookEx(hHook) }
                }
            }
            installedCount > 0
        }.getOrDefault(false)
    }

    private fun getWindowDpi(hwnd: WinDef.HWND): Int {
        val hookApi = user32Hook ?: return 96
        val dpi = runCatching { hookApi.GetDpiForWindow(hwnd) }.getOrDefault(96)
        return if (dpi in 48..576) dpi else 96
    }

    private fun getMetricForDpi(index: Int, dpi: Int): Int {
        val hookApi = user32Hook
        if (hookApi != null) {
            val v = runCatching { hookApi.GetSystemMetricsForDpi(index, dpi) }.getOrDefault(-1)
            if (v >= 0) return v
        }
        return runCatching { User32.INSTANCE.GetSystemMetrics(index) }.getOrDefault(0)
    }

    /**
     * Pure hit-test resolver for our Fladder-style custom title bar (`WM_NCHITTEST`).
     * Supports 8-direction edge/corner resize when floating, caption dragging excluding the
     * top-right caption buttons, and full client passthrough in borderless fullscreen.
     */
    internal fun resolveCustomFrameHitTest(
        x: Int,
        y: Int,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int,
        isMaximized: Boolean,
        isFullscreen: Boolean,
        resizeBorderPx: Int,
        titleBarHeightPx: Int,
        captionButtonsWidthPx: Int,
        maximizedTopInsetPx: Int = 0,
        maximizedRightInsetPx: Int = 0,
    ): Int {
        if (isFullscreen) return HTCLIENT
        if (!isMaximized) {
            val onLeft = x < left + resizeBorderPx
            val onRight = x >= right - resizeBorderPx
            val onTop = y < top + resizeBorderPx
            val onBottom = y >= bottom - resizeBorderPx
            when {
                onTop && onLeft -> return HTTOPLEFT
                onTop && onRight -> return HTTOPRIGHT
                onBottom && onLeft -> return HTBOTTOMLEFT
                onBottom && onRight -> return HTBOTTOMRIGHT
                onLeft -> return HTLEFT
                onRight -> return HTRIGHT
                onTop -> return HTTOP
                onBottom -> return HTBOTTOM
            }
        }
        val effectiveTop = if (isMaximized) top + maximizedTopInsetPx else top
        val effectiveRight = if (isMaximized) right - maximizedRightInsetPx else right
        if (y >= effectiveTop &&
            y < effectiveTop + titleBarHeightPx &&
            x < effectiveRight - captionButtonsWidthPx
        ) {
            return HTCAPTION
        }
        return HTCLIENT
    }

    /**
     * Installs a Fladder-style Win32 custom borderless frame (`WM_NCCALCSIZE` = 0 + DWM shadow/
     * Win11 rounded corners + `WM_NCHITTEST` + `WM_NCACTIVATE` + synchronous child `SkiaLayer`
     * resize in `WM_SIZE`) while preserving `WS_OVERLAPPEDWINDOW` (Aero Snap, taskbar animations,
     * and native maximize/restore). Eliminates the standard OpenJDK AWT classic/white window-frame
     * flash on maximize and restore.
     */
    fun applyFladderCustomFrame(
        window: Window,
        titleBarHeightDp: Int = 34,
        captionButtonsWidthDp: Int = 138,
    ): Boolean {
        if (!isWindows || !window.isDisplayable) return false
        val hookApi = user32Hook ?: return false
        val subApi = comctl32 ?: return false
        val dwm = dwmapi
        return runCatching {
            val ptr = Native.getWindowPointer(window) ?: return false
            val topHwnd = WinDef.HWND(ptr)
            val topPtrVal = Pointer.nativeValue(ptr)
            if (topPtrVal == 0L) return false

            if (dwm != null) {
                runCatching {
                    dwm.DwmSetWindowAttribute(topHwnd, DWMWA_NCRENDERING_POLICY, IntByReference(DWMNCRP_ENABLED), 4)
                }
                // Keep native DWM maximize/restore/minimize zoom transition animations enabled
                runCatching {
                    dwm.DwmSetWindowAttribute(topHwnd, DWMWA_TRANSITIONS_FORCEDISABLED, IntByReference(0), 4)
                }
                runCatching {
                    dwm.DwmSetWindowAttribute(topHwnd, DWMWA_WINDOW_CORNER_PREFERENCE, IntByReference(DWMWCP_ROUND), 4)
                }
                runCatching {
                    dwm.DwmExtendFrameIntoClientArea(topHwnd, DwmMargins(0, 0, 0, 1))
                }
            }

            val ownerThreadId = User32.INSTANCE.GetWindowThreadProcessId(topHwnd, null)
            if (ownerThreadId == 0) return false

            val subclassIdPtr = Pointer.createConstant(CUSTOM_FRAME_SUBCLASS_ID)
            val primarySkiaHwndRef = java.util.concurrent.atomic.AtomicReference<WinDef.HWND?>(null)

            fun hitTestForTop(lParam: WinDef.LPARAM): Int {
                val packed = lParam.toInt()
                val x = (packed and 0xFFFF).toShort().toInt()
                val y = ((packed ushr 16) and 0xFFFF).toShort().toInt()
                val rect = WinDef.RECT()
                if (!User32.INSTANCE.GetWindowRect(topHwnd, rect)) return HTCLIENT
                val isFullscreen = fullscreenHwndPtrs.contains(topPtrVal)
                val isZoomed = runCatching { hookApi.IsZoomed(topHwnd) }.getOrDefault(false)
                val dpi = getWindowDpi(topHwnd)
                val scale = dpi / 96.0
                val resizeBorderPx = (6.0 * scale).toInt().coerceAtLeast(4)
                val titleBarPx = (titleBarHeightDp * scale).toInt().coerceAtLeast(24)
                val buttonsPx = (captionButtonsWidthDp * scale).toInt().coerceAtLeast(96)
                val pad = if (isZoomed) getMetricForDpi(SM_CXPADDEDBORDER, dpi) else 0
                val maxTopInset = if (isZoomed) getMetricForDpi(SM_CYSIZEFRAME, dpi) + pad else 0
                val maxRightInset = if (isZoomed) getMetricForDpi(SM_CXSIZEFRAME, dpi) + pad else 0
                return resolveCustomFrameHitTest(
                    x = x,
                    y = y,
                    left = rect.left,
                    top = rect.top,
                    right = rect.right,
                    bottom = rect.bottom,
                    isMaximized = isZoomed,
                    isFullscreen = isFullscreen,
                    resizeBorderPx = resizeBorderPx,
                    titleBarHeightPx = titleBarPx,
                    captionButtonsWidthPx = buttonsPx,
                    maximizedTopInsetPx = maxTopInset,
                    maximizedRightInsetPx = maxRightInset,
                )
            }

            val (topProc, childProc) = synchronized(activeCustomFrameSubclasses) {
                activeCustomFrameSubclasses.getOrPut(window) {
                    lateinit var selfTop: NoEraseSubclassProc
                    selfTop = object : NoEraseSubclassProc {
                        override fun callback(
                            hWnd: WinDef.HWND,
                            uMsg: Int,
                            wParam: WinDef.WPARAM,
                            lParam: WinDef.LPARAM,
                            uIdSubclass: Pointer?,
                            dwRefData: Pointer?,
                        ): WinDef.LRESULT {
                            when (uMsg) {
                                WM_ERASEBKGND -> {
                                    return WinDef.LRESULT(1L)
                                }

                                WM_NCCALCSIZE -> {
                                    val calcValidRects = wParam.toLong() != 0L
                                    if (calcValidRects && lParam.toLong() != 0L) {
                                        val isFullscreen = fullscreenHwndPtrs.contains(topPtrVal)
                                        val isZoomed = runCatching { hookApi.IsZoomed(hWnd) }.getOrDefault(false)
                                        if (isZoomed && !isFullscreen) {
                                            val dpi = getWindowDpi(hWnd)
                                            val pad = getMetricForDpi(SM_CXPADDEDBORDER, dpi)
                                            val frameX = getMetricForDpi(SM_CXSIZEFRAME, dpi) + pad
                                            val frameY = getMetricForDpi(SM_CYSIZEFRAME, dpi) + pad
                                            val p = Pointer(lParam.toLong())
                                            p.setInt(0, p.getInt(0) + frameX)
                                            p.setInt(4, p.getInt(4) + frameY)
                                            p.setInt(8, p.getInt(8) - frameX)
                                            p.setInt(12, p.getInt(12) - frameY)
                                        }
                                    }
                                    return WinDef.LRESULT(0L)
                                }

                                WM_NCACTIVATE -> {
                                    val iconic = runCatching { hookApi.IsIconic(hWnd) }.getOrDefault(false)
                                    if (!iconic) {
                                        return WinDef.LRESULT(1L)
                                    }
                                }

                                WM_NCHITTEST -> {
                                    return WinDef.LRESULT(hitTestForTop(lParam).toLong())
                                }

                                WM_SIZE -> {
                                    val sizeType = wParam.toInt()
                                    if (sizeType != SIZE_MINIMIZED) {
                                        val packed = lParam.toInt()
                                        val w = packed and 0xFFFF
                                        val h = (packed ushr 16) and 0xFFFF
                                        val skiaHwnd = primarySkiaHwndRef.get()
                                        if (skiaHwnd != null && w > 0 && h > 0) {
                                            runCatching {
                                                User32.INSTANCE.SetWindowPos(
                                                    skiaHwnd,
                                                    null,
                                                    0,
                                                    0,
                                                    w,
                                                    h,
                                                    WinUser.SWP_NOZORDER or WinUser.SWP_NOACTIVATE,
                                                )
                                            }
                                        }
                                    }
                                }

                                WM_NCDESTROY -> {
                                    fullscreenHwndPtrs.remove(topPtrVal)
                                    runCatching { subApi.RemoveWindowSubclass(hWnd, selfTop, subclassIdPtr) }
                                }
                            }
                            return subApi.DefSubclassProc(hWnd, uMsg, wParam, lParam)
                        }
                    }

                    lateinit var selfChild: NoEraseSubclassProc
                    selfChild = object : NoEraseSubclassProc {
                        override fun callback(
                            hWnd: WinDef.HWND,
                            uMsg: Int,
                            wParam: WinDef.WPARAM,
                            lParam: WinDef.LPARAM,
                            uIdSubclass: Pointer?,
                            dwRefData: Pointer?,
                        ): WinDef.LRESULT {
                            if (uMsg == WM_ERASEBKGND) {
                                return WinDef.LRESULT(1L)
                            } else if (uMsg == WM_NCHITTEST) {
                                val ht = hitTestForTop(lParam)
                                if (ht != HTCLIENT) {
                                    return WinDef.LRESULT(HTTRANSPARENT.toLong())
                                }
                            } else if (uMsg == WM_NCDESTROY) {
                                runCatching { subApi.RemoveWindowSubclass(hWnd, selfChild, subclassIdPtr) }
                            }
                            return subApi.DefSubclassProc(hWnd, uMsg, wParam, lParam)
                        }
                    }
                    selfTop to selfChild
                }
            }

            val msgOffset = Native.POINTER_SIZE.toLong() * 2L
            var installedCount = 0
            val trampoline = object : CallWndProc {
                override fun callback(nCode: Int, wParam: WinDef.WPARAM, lParam: Pointer?): WinDef.LRESULT {
                    if (nCode >= 0 && lParam != null && lParam.getInt(msgOffset) == WM_APP_INSTALL_CUSTOM_FRAME) {
                        val cwp = CwpStruct(lParam)
                        val msgHwndVal = cwp.hwnd?.pointer?.let { Pointer.nativeValue(it) } ?: 0L
                        if (msgHwndVal == topPtrVal) {
                            runCatching {
                                // Apply dark class brush + clip flags + strip CS_HREDRAW|CS_VREDRAW
                                // in one consolidated hook pass (avoids a second WH_CALLWNDPROC trampoline).
                                darkFrameBrush?.let { brush ->
                                    hookApi.SetClassLongPtrW(topHwnd, GCLP_HBRBACKGROUND, brush)
                                }
                                val style = User32.INSTANCE.GetWindowLong(topHwnd, WinUser.GWL_STYLE)
                                User32.INSTANCE.SetWindowLong(
                                    topHwnd,
                                    WinUser.GWL_STYLE,
                                    style or WS_CLIPCHILDREN or WS_CLIPSIBLINGS,
                                )
                                val clsStyle = Pointer.nativeValue(hookApi.GetClassLongPtrW(topHwnd, GCL_STYLE))
                                val cleaned = clsStyle and (CS_HREDRAW or CS_VREDRAW).toLong().inv()
                                hookApi.SetClassLongPtrW(topHwnd, GCL_STYLE, Pointer.createConstant(cleaned))
                                if (subApi.SetWindowSubclass(topHwnd, topProc, subclassIdPtr, null)) {
                                    installedCount++
                                }
                            }
                            runCatching {
                                User32.INSTANCE.EnumChildWindows(
                                    topHwnd,
                                    { childHwnd, _ ->
                                        runCatching {
                                            if (primarySkiaHwndRef.get() == null) {
                                                primarySkiaHwndRef.set(childHwnd)
                                            }
                                            hookApi.SetClassLongPtrW(childHwnd, GCLP_HBRBACKGROUND, null)
                                            val cStyle = User32.INSTANCE.GetWindowLong(childHwnd, WinUser.GWL_STYLE)
                                            User32.INSTANCE.SetWindowLong(
                                                childHwnd,
                                                WinUser.GWL_STYLE,
                                                cStyle or WS_CLIPCHILDREN or WS_CLIPSIBLINGS,
                                            )
                                            val cClsStyle = Pointer.nativeValue(hookApi.GetClassLongPtrW(childHwnd, GCL_STYLE))
                                            val cCleaned = cClsStyle and (CS_HREDRAW or CS_VREDRAW).toLong().inv()
                                            hookApi.SetClassLongPtrW(childHwnd, GCL_STYLE, Pointer.createConstant(cCleaned))
                                            if (subApi.SetWindowSubclass(childHwnd, childProc, subclassIdPtr, null)) {
                                                installedCount++
                                            }
                                        }
                                        true
                                    },
                                    null,
                                )
                            }
                            runCatching {
                                User32.INSTANCE.SetWindowPos(
                                    topHwnd,
                                    null,
                                    0,
                                    0,
                                    0,
                                    0,
                                    WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE or WinUser.SWP_NOZORDER or
                                        WinUser.SWP_NOOWNERZORDER or WinUser.SWP_FRAMECHANGED,
                                )
                            }
                        }
                    }
                    return hookApi.CallNextHookEx(null, nCode, wParam, lParam)
                }
            }

            val hHook = hookApi.SetWindowsHookExW(WH_CALLWNDPROC, trampoline, null, ownerThreadId)
            if (hHook != null) {
                try {
                    hookApi.SendMessageW(topHwnd, WM_APP_INSTALL_CUSTOM_FRAME, WinDef.WPARAM(0), WinDef.LPARAM(0))
                } finally {
                    runCatching { hookApi.UnhookWindowsHookEx(hHook) }
                }
            }
            installedCount > 0
        }.getOrDefault(false)
    }

    fun minimizeWindow(window: Window): Boolean {
        if (!isWindows || !window.isDisplayable) return false
        return runCatching {
            val ptr = Native.getWindowPointer(window) ?: return false
            val hwnd = WinDef.HWND(ptr)
            val hookApi = user32Hook
            if (hookApi != null) {
                // Posting WM_SYSCOMMAND(SC_MINIMIZE) triggers the native DWM minimize animation.
                hookApi.PostMessageW(hwnd, WM_SYSCOMMAND, WinDef.WPARAM(SC_MINIMIZE), WinDef.LPARAM(0))
            } else {
                User32.INSTANCE.ShowWindow(hwnd, WinUser.SW_MINIMIZE)
            }
            true
        }.getOrDefault(false)
    }

    fun toggleMaximizeWindow(window: Window): Boolean {
        if (!isWindows || !window.isDisplayable) return false
        val hookApi = user32Hook ?: return false
        return runCatching {
            val ptr = Native.getWindowPointer(window) ?: return false
            val hwnd = WinDef.HWND(ptr)
            val zoomed = hookApi.IsZoomed(hwnd)
            // Posting WM_SYSCOMMAND(SC_MAXIMIZE / SC_RESTORE) triggers Windows 10/11's native
            // fluid DWM maximize/restore zoom transition animation.
            val cmd = if (zoomed) SC_RESTORE else SC_MAXIMIZE
            hookApi.PostMessageW(hwnd, WM_SYSCOMMAND, WinDef.WPARAM(cmd), WinDef.LPARAM(0))
            true
        }.getOrDefault(false)
    }

    fun isWindowMaximized(window: Window): Boolean {
        if (!isWindows || !window.isDisplayable) return false
        val hookApi = user32Hook ?: return false
        return runCatching {
            val ptr = Native.getWindowPointer(window) ?: return false
            hookApi.IsZoomed(WinDef.HWND(ptr))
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
            val ptrVal = Pointer.nativeValue(ptr)
            val user32 = User32.INSTANCE

            if (fullscreen) {
                if (savedFullscreenStates.containsKey(window)) return true

                val placement = WinUser.WINDOWPLACEMENT()
                placement.length = placement.size()
                user32.GetWindowPlacement(hwnd, placement)
                val style = user32.GetWindowLong(hwnd, WinUser.GWL_STYLE)
                savedFullscreenStates[window] = SavedWindowPlacement(style = style, placement = placement)
                fullscreenHwndPtrs.add(ptrVal)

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
                fullscreenHwndPtrs.remove(ptrVal)
                user32.SetWindowLong(hwnd, WinUser.GWL_STYLE, saved.style)
                user32.SetWindowPlacement(hwnd, saved.placement)
                dwmapi?.let { dwm ->
                    runCatching { dwm.DwmExtendFrameIntoClientArea(hwnd, DwmMargins(0, 0, 0, 1)) }
                }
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

    enum class OverlaySyncResult {
        SKIPPED,
        UNCHANGED,
        MOVED_ONLY,
        RESIZED,
    }

    internal fun computeOverlayAttachExStyle(currentExStyle: Int): Int =
        (currentExStyle or WS_EX_TOOLWINDOW or WS_EX_NOACTIVATE) and WS_EX_APPWINDOW.inv()

    internal fun computeOverlayClickThroughExStyle(currentExStyle: Int, clickThrough: Boolean): Int {
        val base = computeOverlayAttachExStyle(currentExStyle)
        return if (clickThrough) {
            base or WS_EX_TRANSPARENT
        } else {
            base and WS_EX_TRANSPARENT.inv()
        }
    }

    /**
     * Configures a transparent Compose OSD overlay Window on Windows so that:
     * 1. It is owned by [ownerWindow] (stays strictly above the owner's mpv HWND in Z-order,
     *    without floating over unrelated apps like alwaysOnTop would).
     * 2. It carries WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE so it never pollutes the taskbar / Alt+Tab
     *    and never steals activation or triggers background SetForegroundWindow taskbar flashing.
     */
    fun attachOverlayToOwner(overlayWindow: Window, ownerWindow: Window) {
        if (!isWindows || !overlayWindow.isDisplayable || !ownerWindow.isDisplayable) return
        runCatching {
            val overlayPtr = Native.getWindowPointer(overlayWindow) ?: return
            val ownerPtr = Native.getWindowPointer(ownerWindow) ?: return
            val overlayHwnd = WinDef.HWND(overlayPtr)
            var changed = false
            if (Pointer.nativeValue(ownerPtr) != 0L) {
                User32.INSTANCE.SetWindowLongPtr(
                    overlayHwnd,
                    GWLP_HWNDPARENT,
                    ownerPtr,
                )
                changed = true
            }
            val exStyle = User32.INSTANCE.GetWindowLong(overlayHwnd, WinUser.GWL_EXSTYLE)
            val desiredExStyle = computeOverlayAttachExStyle(exStyle)
            if (desiredExStyle != exStyle) {
                User32.INSTANCE.SetWindowLong(overlayHwnd, WinUser.GWL_EXSTYLE, desiredExStyle)
                changed = true
            }
            if (changed) {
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
    }

    /**
     * Dynamically toggles Win32 click-through (`WS_EX_TRANSPARENT`) on the transparent OSD overlay
     * window while always keeping `WS_EX_TOOLWINDOW | WS_EX_NOACTIVATE` intact so lightweight
     * gesture HUDs never steal pointer capture and the OSD never attempts foreground activation.
     */
    fun setOverlayClickThrough(overlayWindow: Window, clickThrough: Boolean) {
        if (!isWindows || !overlayWindow.isDisplayable) return
        runCatching {
            val overlayPtr = Native.getWindowPointer(overlayWindow) ?: return
            val overlayHwnd = WinDef.HWND(overlayPtr)
            val exStyle = User32.INSTANCE.GetWindowLong(overlayHwnd, WinUser.GWL_EXSTYLE)
            val desired = computeOverlayClickThroughExStyle(exStyle, clickThrough)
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

    private fun getCanvasClientScreenRect(canvasHwnd: WinDef.HWND, outRect: WinDef.RECT): Boolean {
        val user32 = User32.INSTANCE
        val clientRect = WinDef.RECT()
        val touchApi = user32Touch
        if (touchApi != null && user32.GetClientRect(canvasHwnd, clientRect)) {
            val topLeft = WinDef.POINT(clientRect.left, clientRect.top)
            val bottomRight = WinDef.POINT(clientRect.right, clientRect.bottom)
            if (touchApi.ClientToScreen(canvasHwnd, topLeft) && touchApi.ClientToScreen(canvasHwnd, bottomRight)) {
                outRect.left = topLeft.x
                outRect.top = topLeft.y
                outRect.right = bottomRight.x
                outRect.bottom = bottomRight.y
                return true
            }
        }
        return user32.GetWindowRect(canvasHwnd, outRect)
    }

    /**
     * Synchronously aligns [overlayWindow]'s Win32 physical screen rect to [canvas]'s client rect
     * via `GetClientRect` + `ClientToScreen` + `SetWindowPos`, bypassing Compose recomposition
     * during drags. When [allowResize] is false (used inside native drag/move subclass hooks),
     * only position is updated (`SWP_NOSIZE`) so the layered HWND never resizes ahead of Skiko's
     * backing swapchain (preventing right-edge seams, stale layout width, and alpha ghosting).
     */
    private fun syncOverlayBoundsToCanvasHwnd(
        overlayHwnd: WinDef.HWND,
        canvasHwnd: WinDef.HWND,
        allowResize: Boolean = true,
    ): OverlaySyncResult {
        val user32 = User32.INSTANCE
        val canvasRect = WinDef.RECT()
        if (!getCanvasClientScreenRect(canvasHwnd, canvasRect)) {
            return OverlaySyncResult.SKIPPED
        }
        val targetW = canvasRect.right - canvasRect.left
        val targetH = canvasRect.bottom - canvasRect.top
        if (targetW <= 0 || targetH <= 0) {
            return OverlaySyncResult.SKIPPED
        }

        val overlayRect = WinDef.RECT()
        if (user32.GetWindowRect(overlayHwnd, overlayRect)) {
            val curW = overlayRect.right - overlayRect.left
            val curH = overlayRect.bottom - overlayRect.top
            val sizeChanged = curW != targetW || curH != targetH
            val posChanged = overlayRect.left != canvasRect.left || overlayRect.top != canvasRect.top
            if (!posChanged && (!sizeChanged || !allowResize)) {
                return if (sizeChanged) OverlaySyncResult.RESIZED else OverlaySyncResult.UNCHANGED
            }
            val applyResize = allowResize && sizeChanged
            val flags = WinUser.SWP_NOZORDER or WinUser.SWP_NOACTIVATE or WinUser.SWP_NOOWNERZORDER or
                (if (applyResize) 0 else WinUser.SWP_NOSIZE) or
                (if (posChanged) 0 else WinUser.SWP_NOMOVE)
            user32.SetWindowPos(
                overlayHwnd,
                null,
                canvasRect.left,
                canvasRect.top,
                if (applyResize) targetW else 0,
                if (applyResize) targetH else 0,
                flags,
            )
            return if (sizeChanged) OverlaySyncResult.RESIZED else OverlaySyncResult.MOVED_ONLY
        }

        if (!allowResize) {
            return OverlaySyncResult.SKIPPED
        }
        user32.SetWindowPos(
            overlayHwnd,
            null,
            canvasRect.left,
            canvasRect.top,
            targetW,
            targetH,
            WinUser.SWP_NOZORDER or WinUser.SWP_NOACTIVATE or WinUser.SWP_NOOWNERZORDER,
        )
        return OverlaySyncResult.RESIZED
    }

    fun syncOverlayBoundsToCanvas(overlayWindow: Window, canvas: Component): OverlaySyncResult {
        if (!isWindows || !overlayWindow.isDisplayable || !canvas.isDisplayable) {
            return OverlaySyncResult.SKIPPED
        }
        return runCatching {
            val overlayPtr = Native.getWindowPointer(overlayWindow) ?: return OverlaySyncResult.SKIPPED
            val canvasId = getComponentHwnd(canvas)
            if (canvasId == 0L) return OverlaySyncResult.SKIPPED
            syncOverlayBoundsToCanvasHwnd(
                WinDef.HWND(overlayPtr),
                WinDef.HWND(Pointer.createConstant(canvasId)),
            )
        }.getOrDefault(OverlaySyncResult.SKIPPED)
    }

    /**
     * Explicitly brings [window] to the foreground in response to a real user mouse click on the
     * video canvas or `WS_EX_NOACTIVATE` OSD overlay. Because this runs directly from user input,
     * Windows grants foreground activation cleanly without taskbar flashing.
     */
    fun activateWindowFromUserClick(window: Window) {
        if (!isWindows || !window.isDisplayable) return
        runCatching {
            val ptr = Native.getWindowPointer(window) ?: return
            User32.INSTANCE.SetForegroundWindow(WinDef.HWND(ptr))
        }
    }

    /**
     * Synchronously hides [overlayWindow] at the Win32 level (`SW_HIDE`) so DWM removes the
     * layered HWND immediately without destroying Skiko's backing context.
     */
    fun hideOverlayNative(overlayWindow: Window) {
        if (!isWindows || !overlayWindow.isDisplayable) return
        runCatching {
            val ptr = Native.getWindowPointer(overlayWindow) ?: return
            User32.INSTANCE.ShowWindow(WinDef.HWND(ptr), WinUser.SW_HIDE)
        }
    }

    /**
     * Synchronously hides any transparent OSD overlay HWND attached to [ownerWindow] BEFORE the
     * owner window closes or hides, preventing a lingering floating OSD frame on app exit.
     */
    fun hideOwnedOverlayForOwner(ownerWindow: Window) {
        if (!isWindows) return
        val overlayPtr = synchronized(activeOverlaySubclasses) {
            activeOverlaySubclasses[ownerWindow]?.overlayHwndPtr ?: 0L
        }
        if (overlayPtr != 0L) {
            runCatching {
                val overlayHwnd = WinDef.HWND(Pointer.createConstant(overlayPtr))
                User32.INSTANCE.SetWindowPos(overlayHwnd, null, 0, 0, 0, 0, SILENT_HIDE_FLAGS)
                User32.INSTANCE.ShowWindow(overlayHwnd, WinUser.SW_HIDE)
            }
        }
    }

    /**
     * Restores [overlayWindow] at the Win32 level without activating or stealing focus
     * (`SW_SHOWNOACTIVATE`).
     */
    fun showOverlayNoActivate(overlayWindow: Window) {
        if (!isWindows || !overlayWindow.isDisplayable) return
        runCatching {
            val ptr = Native.getWindowPointer(overlayWindow) ?: return
            val hwnd = WinDef.HWND(ptr)
            User32.INSTANCE.ShowWindow(hwnd, WinUser.SW_SHOWNOACTIVATE)
            User32.INSTANCE.SetWindowPos(
                hwnd,
                WinDef.HWND(Pointer.createConstant(0L)), // HWND_TOP
                0,
                0,
                0,
                0,
                WinUser.SWP_NOMOVE or WinUser.SWP_NOSIZE or WinUser.SWP_NOACTIVATE,
            )
        }
    }

    /**
     * Installs a thread-targeted Win32 `WH_CALLWNDPROC` hook on [ownerWindow]'s native owning
     * thread (`AWT-Windows`). Unlike `SetWindowSubclass` (which fails when called from the AWT
     * EDT because `ownerWindow` is owned by `AWT-Windows`), `SetWindowsHookExW` attaches cleanly
     * from any thread and runs synchronously on `AWT-Windows` before `ownerWindow`'s WndProc:
     * 1. Synchronously hides the overlay (`SW_HIDE`) on `WM_ENTERSIZEMOVE` before the first pixel
     *    of a window drag/resize moves (eliminating layered-window ghosting and drag lag).
     * 2. Restores bounds and visibility on `WM_EXITSIZEMOVE` via [onSizeMoveExit] on the EDT so
     *    AWT/Skiko handles resize and cross-DPI monitor changes cleanly.
     * 3. Handles non-drag moves/resizes (maximize, Aero Snap, minimize) cleanly.
     */
    fun attachOverlaySyncSubclass(
        ownerWindow: Window,
        overlayWindow: Window,
        canvas: Component,
        onDragStart: (() -> Unit)? = null,
        onSizeMoveExit: ((restoreHiddenByDrag: Boolean) -> Unit)? = null,
        onNonDragResize: ((wasVisible: Boolean) -> Unit)? = null,
        onDpiChanged: ((wasVisible: Boolean) -> Unit)? = null,
    ): Boolean {
        if (!isWindows || !ownerWindow.isDisplayable || !overlayWindow.isDisplayable || !canvas.isDisplayable) {
            return false
        }
        val api = user32Hook ?: return false
        return runCatching {
            val ownerPtr = Native.getWindowPointer(ownerWindow) ?: return false
            val overlayPtr = Native.getWindowPointer(overlayWindow) ?: return false
            val canvasId = getComponentHwnd(canvas)
            if (canvasId == 0L) return false
            val ownerPtrVal = Pointer.nativeValue(ownerPtr)
            val overlayPtrVal = Pointer.nativeValue(overlayPtr)
            if (ownerPtrVal == 0L || overlayPtrVal == 0L) return false

            val ownerHwnd = WinDef.HWND(ownerPtr)
            val ownerThreadId = User32.INSTANCE.GetWindowThreadProcessId(ownerHwnd, null)
            if (ownerThreadId == 0) return false

            synchronized(activeOverlaySubclasses) {
                val existing = activeOverlaySubclasses[ownerWindow]
                if (existing != null &&
                    existing.ownerHwndPtr == ownerPtrVal &&
                    existing.overlayHwndPtr == overlayPtrVal &&
                    existing.canvasHwndPtr == canvasId
                ) {
                    return true
                }
                detachOverlaySyncSubclassLocked(ownerWindow, api)

                val overlayHwnd = WinDef.HWND(overlayPtr)
                val canvasHwnd = WinDef.HWND(Pointer.createConstant(canvasId))
                val msgOffset = Native.POINTER_SIZE.toLong() * 2L

                fun hideOverlaySilent() {
                    runCatching {
                        User32.INSTANCE.SetWindowPos(overlayHwnd, null, 0, 0, 0, 0, SILENT_HIDE_FLAGS)
                    }
                }

                lateinit var reg: OverlaySubclassRegistration
                val proc = object : CallWndProc {
                    override fun callback(nCode: Int, wParam: WinDef.WPARAM, lParam: Pointer?): WinDef.LRESULT {
                        if (nCode >= 0 && lParam != null) {
                            // Zero-allocation fast filter: skip 99.9% of Win32 messages without
                            // touching JNA Structure reflection so AWT-Windows WM_NCPAINT never stalls.
                            val msg = lParam.getInt(msgOffset)
                            if (msg == WM_ENTERSIZEMOVE ||
                                msg == WM_EXITSIZEMOVE ||
                                msg == WM_SIZE ||
                                msg == WM_DPICHANGED ||
                                msg == WM_CLOSE ||
                                msg == WM_DESTROY ||
                                msg == WM_WINDOWPOSCHANGED ||
                                msg == WM_MOVE
                            ) {
                                val cwp = CwpStruct(lParam)
                                val msgHwndVal = cwp.hwnd?.pointer?.let { Pointer.nativeValue(it) } ?: 0L
                                if (msgHwndVal == ownerPtrVal) {
                                    when (msg) {
                                        WM_CLOSE -> {
                                            reg.hiddenByDrag = false
                                            hideOverlaySilent()
                                            runCatching { User32.INSTANCE.ShowWindow(ownerHwnd, WinUser.SW_HIDE) }
                                        }
                                        WM_DESTROY -> {
                                            reg.hiddenByDrag = false
                                            hideOverlaySilent()
                                        }
                                        WM_ENTERSIZEMOVE -> {
                                            reg.isDragging = true
                                            val wasVisible = runCatching {
                                                User32.INSTANCE.IsWindowVisible(overlayHwnd)
                                            }.getOrDefault(false)
                                            if (wasVisible) {
                                                reg.hiddenByDrag = true
                                                hideOverlaySilent()
                                            }
                                            onDragStart?.invoke()
                                        }
                                        WM_EXITSIZEMOVE -> {
                                            reg.isDragging = false
                                            val shouldRestore = reg.hiddenByDrag
                                            reg.hiddenByDrag = false
                                            onSizeMoveExit?.invoke(shouldRestore)
                                        }
                                        WM_DPICHANGED -> {
                                            if (!reg.isDragging) {
                                                val wasVisible = runCatching {
                                                    User32.INSTANCE.IsWindowVisible(overlayHwnd)
                                                }.getOrDefault(false)
                                                if (wasVisible) {
                                                    hideOverlaySilent()
                                                }
                                                onDpiChanged?.invoke(wasVisible)
                                            }
                                        }
                                        WM_SIZE -> {
                                            val sizeType = cwp.wParam.toInt()
                                            val packedSize = cwp.lParam.toLong()
                                            if (sizeType == SIZE_MINIMIZED) {
                                                reg.lastOwnerClientSize = packedSize
                                                hideOverlaySilent()
                                            } else if (packedSize != reg.lastOwnerClientSize) {
                                                reg.lastOwnerClientSize = packedSize
                                                if (!reg.isDragging) {
                                                    val wasVisible = runCatching {
                                                        User32.INSTANCE.IsWindowVisible(overlayHwnd)
                                                    }.getOrDefault(false)
                                                    if (wasVisible) {
                                                        hideOverlaySilent()
                                                    }
                                                    onNonDragResize?.invoke(wasVisible)
                                                }
                                            }
                                        }
                                        WM_WINDOWPOSCHANGED, WM_MOVE -> {
                                            if (!reg.isDragging) {
                                                runCatching {
                                                    if (User32.INSTANCE.IsWindowVisible(overlayHwnd)) {
                                                        syncOverlayBoundsToCanvasHwnd(overlayHwnd, canvasHwnd, allowResize = false)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        return api.CallNextHookEx(null, nCode, wParam, lParam)
                    }
                }

                val hHook = api.SetWindowsHookExW(WH_CALLWNDPROC, proc, null, ownerThreadId)
                if (hHook != null) {
                    reg = OverlaySubclassRegistration(
                        hookHandle = hHook,
                        callback = proc,
                        ownerHwndPtr = ownerPtrVal,
                        overlayHwndPtr = overlayPtrVal,
                        canvasHwndPtr = canvasId,
                    )
                    activeOverlaySubclasses[ownerWindow] = reg
                    true
                } else {
                    false
                }
            }
        }.getOrDefault(false)
    }

    /** Removes the Win32 overlay-sync hook from [ownerWindow], if installed. */
    fun detachOverlaySyncSubclass(ownerWindow: Window) {
        if (!isWindows) return
        val api = user32Hook ?: return
        synchronized(activeOverlaySubclasses) {
            detachOverlaySyncSubclassLocked(ownerWindow, api)
        }
    }

    private fun detachOverlaySyncSubclassLocked(ownerWindow: Window, api: User32HookLibrary) {
        val existing = activeOverlaySubclasses.remove(ownerWindow) ?: return
        runCatching { api.UnhookWindowsHookEx(existing.hookHandle) }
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
