package dev.aurefin.core.player.android

import androidx.media3.common.C
import kotlin.test.Test
import kotlin.test.assertEquals

class SegmentBitrateTest {
    @Test
    fun computesBitrateFromMediaTimelineDuration() {
        // 4.5 MB over a 6-second HLS segment = 6_000_000 bps (6.00 Mbps)
        val bps = computeSegmentBitrateBps(
            bytesLoaded = 4_500_000L,
            mediaStartTimeMs = 12_000L,
            mediaEndTimeMs = 18_000L,
        )
        assertEquals(6_000_000L, bps)
    }

    @Test
    fun rejectsUnsetOrShortTrailingSegmentsAndInvalidBytes() {
        assertEquals(0L, computeSegmentBitrateBps(4_500_000L, C.TIME_UNSET, 18_000L))
        assertEquals(0L, computeSegmentBitrateBps(4_500_000L, 12_000L, C.TIME_UNSET))
        assertEquals(0L, computeSegmentBitrateBps(50_000L, 12_000L, 12_300L))
        assertEquals(0L, computeSegmentBitrateBps(0L, 12_000L, 18_000L))
        assertEquals(0L, computeSegmentBitrateBps(500_000_000L, 12_000L, 13_000L))
    }
}
