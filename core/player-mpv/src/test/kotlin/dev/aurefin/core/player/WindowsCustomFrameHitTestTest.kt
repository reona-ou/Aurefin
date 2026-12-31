package dev.aurefin.core.player

import kotlin.test.Test
import kotlin.test.assertEquals

class WindowsCustomFrameHitTestTest {

    @Test
    fun floatingWindowResolvesResizeEdgesCaptionAndClientArea() {
        val left = 100
        val top = 50
        val right = 1100
        val bottom = 750

        // Corners & edges
        assertEquals(
            WindowsHwndHelper.HTTOPLEFT,
            WindowsHwndHelper.resolveCustomFrameHitTest(102, 52, left, top, right, bottom, false, false, 6, 34, 138),
        )
        assertEquals(
            WindowsHwndHelper.HTTOPRIGHT,
            WindowsHwndHelper.resolveCustomFrameHitTest(1098, 52, left, top, right, bottom, false, false, 6, 34, 138),
        )
        assertEquals(
            WindowsHwndHelper.HTBOTTOMRIGHT,
            WindowsHwndHelper.resolveCustomFrameHitTest(1098, 748, left, top, right, bottom, false, false, 6, 34, 138),
        )
        assertEquals(
            WindowsHwndHelper.HTLEFT,
            WindowsHwndHelper.resolveCustomFrameHitTest(102, 300, left, top, right, bottom, false, false, 6, 34, 138),
        )
        assertEquals(
            WindowsHwndHelper.HTTOP,
            WindowsHwndHelper.resolveCustomFrameHitTest(500, 52, left, top, right, bottom, false, false, 6, 34, 138),
        )

        // Caption drag strip (outside resize border, left of caption buttons)
        assertEquals(
            WindowsHwndHelper.HTCAPTION,
            WindowsHwndHelper.resolveCustomFrameHitTest(500, 68, left, top, right, bottom, false, false, 6, 34, 138),
        )

        // Top-right caption buttons stay HTCLIENT so Compose handles hover/click cleanly
        assertEquals(
            WindowsHwndHelper.HTCLIENT,
            WindowsHwndHelper.resolveCustomFrameHitTest(1050, 68, left, top, right, bottom, false, false, 6, 34, 138),
        )

        // Content below title bar
        assertEquals(
            WindowsHwndHelper.HTCLIENT,
            WindowsHwndHelper.resolveCustomFrameHitTest(500, 120, left, top, right, bottom, false, false, 6, 34, 138),
        )
    }

    @Test
    fun maximizedAndFullscreenRespectInsetsAndDisableResize() {
        // Maximized window has 8px off-screen frame inset; top edge of visible screen (y=0) is caption, not HTTOP
        assertEquals(
            WindowsHwndHelper.HTCAPTION,
            WindowsHwndHelper.resolveCustomFrameHitTest(
                x = 500,
                y = 0,
                left = -8,
                top = -8,
                right = 1928,
                bottom = 1048,
                isMaximized = true,
                isFullscreen = false,
                resizeBorderPx = 6,
                titleBarHeightPx = 34,
                captionButtonsWidthPx = 138,
                maximizedTopInsetPx = 8,
                maximizedRightInsetPx = 8,
            ),
        )
        // Top-right close button when maximized (x = 1900 >= 1920 - 138) stays HTCLIENT
        assertEquals(
            WindowsHwndHelper.HTCLIENT,
            WindowsHwndHelper.resolveCustomFrameHitTest(
                x = 1900,
                y = 10,
                left = -8,
                top = -8,
                right = 1928,
                bottom = 1048,
                isMaximized = true,
                isFullscreen = false,
                resizeBorderPx = 6,
                titleBarHeightPx = 34,
                captionButtonsWidthPx = 138,
                maximizedTopInsetPx = 8,
                maximizedRightInsetPx = 8,
            ),
        )
        // Fullscreen always returns HTCLIENT everywhere
        assertEquals(
            WindowsHwndHelper.HTCLIENT,
            WindowsHwndHelper.resolveCustomFrameHitTest(500, 2, 0, 0, 1920, 1080, false, true, 6, 34, 138),
        )
    }
}
