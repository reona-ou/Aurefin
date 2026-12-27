package dev.aurefin.core.jellyfin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JellyfinTrickplayModelsTest {

    @Test
    fun resolveFromMapMatchesMediaSourceAndClosestWidthTo320() {
        val entries = mapOf(
            "source-a" to mapOf(
                "160" to info(width = 160, height = 90),
                "480" to info(width = 480, height = 270),
            ),
            "source-b" to mapOf(
                "160" to info(width = 160, height = 90),
                "320" to info(width = 320, height = 180),
                "640" to info(width = 640, height = 360),
            ),
        )

        val matched = JellyfinTrickplayResolver.resolveFromMap(entries, preferredMediaSourceId = "source-b")
        assertNotNull(matched)
        assertEquals("source-b", matched.mediaSourceId)
        assertEquals(320, matched.width)
        assertEquals(180, matched.height)

        // Tie between 160 (diff 160) and 480 (diff 160) prefers larger width (480).
        val tied = JellyfinTrickplayResolver.resolveFromMap(entries, preferredMediaSourceId = "source-a")
        assertNotNull(tied)
        assertEquals(480, tied.width)
    }

    @Test
    fun resolveFromMapFallsBackToFirstValidEntryWhenMediaSourceMissing() {
        val entries = mapOf(
            "invalid-first" to mapOf(
                "320" to info(width = 0, height = 0),
            ),
            "valid-second" to mapOf(
                "300" to info(width = 300, height = 168),
            ),
        )

        val resolved = JellyfinTrickplayResolver.resolveFromMap(entries, preferredMediaSourceId = "non-existent")
        assertNotNull(resolved)
        assertEquals("valid-second", resolved.mediaSourceId)
        assertEquals(300, resolved.width)

        assertNull(JellyfinTrickplayResolver.resolveFromMap(emptyMap(), "any"))
        assertNull(JellyfinTrickplayResolver.resolveFromMap(null, "any"))
    }

    @Test
    fun frameAtComputesExactTileRowColumnAndClampsBounds() {
        val meta = JellyfinTrickplayInfo(
            width = 320,
            height = 180,
            tileWidth = 5,
            tileHeight = 4,
            thumbnailCount = 25,
            intervalMs = 10_000,
        )
        assertEquals(20, meta.thumbnailsPerTile)
        assertEquals(2, meta.tileCount)

        // Negative position clamps to frame 0.
        val first = meta.frameAt(-5_000L)
        assertNotNull(first)
        assertEquals(JellyfinTrickplayFrame(0, 0, 0, 0, 0, 0, 320, 180), first)

        // Frame 7 -> tile 0, row 1, col 2 -> (640, 180).
        val mid = meta.frameAt(79_999L)
        assertNotNull(mid)
        assertEquals(JellyfinTrickplayFrame(7, 0, 2, 1, 640, 180, 320, 180), mid)

        // Frame 20 -> tile 1, row 0, col 0 -> (0, 0).
        val nextTile = meta.frameAt(200_000L)
        assertNotNull(nextTile)
        assertEquals(JellyfinTrickplayFrame(20, 1, 0, 0, 0, 0, 320, 180), nextTile)

        // Past-end clamps to last frame (24 -> tile 1, row 0, col 4).
        val last = meta.frameAt(99_999_999L)
        assertNotNull(last)
        assertEquals(JellyfinTrickplayFrame(24, 1, 4, 0, 1280, 0, 320, 180), last)
    }

    @Test
    fun frameAtReturnsNullForInvalidMetadata() {
        assertNull(info(width = 320, height = 180, intervalMs = 0).frameAt(10_000L))
        assertNull(info(width = 320, height = 180, thumbnailCount = 0).frameAt(10_000L))
        assertNull(info(width = 320, height = 180, tileWidth = 0).frameAt(10_000L))
    }

    @Test
    fun buildTileUrlEncodesParamsAndTrimsTrailingSlash() {
        val meta = info(width = 320, height = 180, mediaSourceId = "ms 1")
        val url = meta.buildTileUrl(
            serverUrl = "http://nas.local:8096/",
            itemId = "abc-123",
            tileIndex = 3,
            accessToken = "tok en",
        )
        assertEquals(
            "http://nas.local:8096/Videos/abc-123/Trickplay/320/3.jpg?mediaSourceId=ms%201&api_key=tok%20en",
            url,
        )
        assertTrue(!meta.buildTileUrl("http://nas.local:8096", "abc-123", -2).contains("-2"))
    }

    private fun info(
        width: Int = 320,
        height: Int = 180,
        tileWidth: Int = 10,
        tileHeight: Int = 10,
        thumbnailCount: Int = 100,
        intervalMs: Int = 10_000,
        mediaSourceId: String? = null,
    ) = JellyfinTrickplayInfo(
        width = width,
        height = height,
        tileWidth = tileWidth,
        tileHeight = tileHeight,
        thumbnailCount = thumbnailCount,
        intervalMs = intervalMs,
        mediaSourceId = mediaSourceId,
    )
}
