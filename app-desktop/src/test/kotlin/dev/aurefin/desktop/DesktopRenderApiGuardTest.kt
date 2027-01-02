package dev.aurefin.desktop

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopRenderApiGuardTest {
    @Test
    fun `versioned override matching current release is honored`() {
        val raw = formatVersionedRenderApiOverride("OPENGL", "0.4.2")
        assertEquals("OPENGL|0.4.2", raw)
        assertEquals("OPENGL", parseVersionedRenderApiOverride(raw, "0.4.2"))
        assertEquals("SOFTWARE", parseVersionedRenderApiOverride(" software | 0.4.2 \n", "0.4.2"))
    }

    @Test
    fun `legacy unversioned override or older release override is treated as stale`() {
        assertNull(parseVersionedRenderApiOverride("OPENGL", "0.4.2"))
        assertNull(parseVersionedRenderApiOverride("OPENGL|0.4.1", "0.4.2"))
        assertNull(parseVersionedRenderApiOverride("INVALID|0.4.2", "0.4.2"))
        assertNull(parseVersionedRenderApiOverride("", "0.4.2"))
        assertNull(parseVersionedRenderApiOverride(null, "0.4.2"))
    }
}
