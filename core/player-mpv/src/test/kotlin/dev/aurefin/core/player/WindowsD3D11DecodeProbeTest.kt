package dev.aurefin.core.player

import kotlin.test.Test
import kotlin.test.assertTrue

class WindowsD3D11DecodeProbeTest {
    @Test
    fun `probing current host hardware decoder completes cleanly without crashing`() {
        val caps = WindowsD3D11DecodeProbe.probeUncached()
        println("Host probe result: $caps -> ${caps.summaryLabel()}")
        assertTrue(caps.h264 || caps.hevc, "Desktop host should expose at least H.264 or HEVC decode")
        assertTrue(caps.maxWidth >= 1920 && caps.maxHeight >= 1080)
        val isWin = System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)
        val isCi = System.getenv("CI").equals("true", ignoreCase = true) ||
            System.getenv("GITHUB_ACTIONS").equals("true", ignoreCase = true)
        if (isWin && !isCi) {
            assertTrue(caps.probedByHardwareApi, "Expected Windows D3D11 Video API probe to succeed")
            assertTrue(caps.rawProfileCount > 0, "Expected at least one D3D11 video decoder profile")
        } else if (caps.probedByHardwareApi) {
            assertTrue(caps.rawProfileCount > 0, "Expected at least one D3D11 video decoder profile when probed")
        }
    }
}
