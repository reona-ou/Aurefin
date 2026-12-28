package dev.aurefin.core.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WindowsOverlayStyleTest {
    @Test
    fun attachExStyleSetsToolWindowAndNoActivateWhileStrippingAppWindow() {
        val initial = WindowsHwndHelper.WS_EX_APPWINDOW or 0x00080000 // WS_EX_LAYERED
        val computed = WindowsHwndHelper.computeOverlayAttachExStyle(initial)

        assertTrue((computed and WindowsHwndHelper.WS_EX_TOOLWINDOW) != 0)
        assertTrue((computed and WindowsHwndHelper.WS_EX_NOACTIVATE) != 0)
        assertEquals(0, computed and WindowsHwndHelper.WS_EX_APPWINDOW)
        assertTrue((computed and 0x00080000) != 0)
    }

    @Test
    fun clickThroughTogglePreservesNoActivateAndToolWindow() {
        val base = WindowsHwndHelper.computeOverlayAttachExStyle(0)

        val clickThroughOn = WindowsHwndHelper.computeOverlayClickThroughExStyle(base, clickThrough = true)
        assertTrue((clickThroughOn and WindowsHwndHelper.WS_EX_TRANSPARENT) != 0)
        assertTrue((clickThroughOn and WindowsHwndHelper.WS_EX_NOACTIVATE) != 0)
        assertTrue((clickThroughOn and WindowsHwndHelper.WS_EX_TOOLWINDOW) != 0)
        assertEquals(0, clickThroughOn and WindowsHwndHelper.WS_EX_APPWINDOW)

        val clickThroughOff = WindowsHwndHelper.computeOverlayClickThroughExStyle(clickThroughOn, clickThrough = false)
        assertEquals(0, clickThroughOff and WindowsHwndHelper.WS_EX_TRANSPARENT)
        assertTrue((clickThroughOff and WindowsHwndHelper.WS_EX_NOACTIVATE) != 0)
        assertTrue((clickThroughOff and WindowsHwndHelper.WS_EX_TOOLWINDOW) != 0)
        assertEquals(0, clickThroughOff and WindowsHwndHelper.WS_EX_APPWINDOW)
    }
}
