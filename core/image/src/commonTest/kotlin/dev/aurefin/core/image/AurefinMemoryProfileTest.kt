package dev.aurefin.core.image

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AurefinMemoryProfileTest {
    @Test
    fun tiersScaleMonotonicallyAndDisableWeakMemoryCache() {
        val low = AurefinMemoryProfile.forTier(AurefinMemoryTier.LOW)
        val std = AurefinMemoryProfile.forTier(AurefinMemoryTier.STANDARD)
        val desktop = AurefinMemoryProfile.forTier(AurefinMemoryTier.DESKTOP)

        assertTrue(low.imageMemoryCacheMaxBytes < std.imageMemoryCacheMaxBytes)
        assertTrue(std.imageMemoryCacheMaxBytes < desktop.imageMemoryCacheMaxBytes)
        assertEquals(40L * 1024L * 1024L, desktop.imageMemoryCacheMaxBytes)
        assertEquals(32L * 1024L * 1024L, std.imageMemoryCacheMaxBytes)
        assertEquals(20L * 1024L * 1024L, low.imageMemoryCacheMaxBytes)

        assertFalse(low.weakMemoryCacheEnabled)
        assertFalse(std.weakMemoryCacheEnabled)
        assertFalse(desktop.weakMemoryCacheEnabled)

        assertTrue(low.preferRgb565)
        assertTrue(std.preferRgb565)
        assertFalse(desktop.preferRgb565)

        assertEquals(960, low.maxBackdropWidthPx)
        assertEquals(1080, std.maxBackdropWidthPx)
        assertEquals(1280, desktop.maxBackdropWidthPx)

        assertTrue(low.maxWarmLibraries <= std.maxWarmLibraries)
        assertTrue(std.maxWarmLibraries < desktop.maxWarmLibraries)
        assertEquals(24, desktop.mpvDemuxerMaxBytesMiB)
        assertEquals(6, desktop.mpvDemuxerMaxBackBytesMiB)
        assertEquals(20 * 1024 * 1024, low.media3TargetBufferBytes)
        assertEquals(32 * 1024 * 1024, std.media3TargetBufferBytes)
    }
}
