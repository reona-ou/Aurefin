package dev.aurefin.core.jellyfin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JellyfinMediaSegmentTest {
    @Test
    fun `segment contains matches interior timestamps and excludes trailing half second`() {
        val intro = JellyfinMediaSegment(
            id = "seg-1",
            type = JellyfinMediaSegmentType.INTRO,
            startSeconds = 12.0,
            endSeconds = 102.0,
        )
        assertFalse(intro.contains(11.9))
        assertTrue(intro.contains(12.0))
        assertTrue(intro.contains(55.5))
        assertTrue(intro.contains(101.4))
        assertFalse(intro.contains(101.6))
        assertFalse(intro.contains(102.0))
        assertEquals(90.0, intro.durationSeconds, 0.001)
        assertEquals("跳过片头", intro.type.skipActionLabel)
    }

    @Test
    fun `degenerate zero-length segment never matches`() {
        val degenerate = JellyfinMediaSegment(
            id = "seg-bad",
            type = JellyfinMediaSegmentType.OUTRO,
            startSeconds = 100.0,
            endSeconds = 100.2,
        )
        assertFalse(degenerate.contains(100.0))
        assertFalse(degenerate.contains(100.1))
    }
}
