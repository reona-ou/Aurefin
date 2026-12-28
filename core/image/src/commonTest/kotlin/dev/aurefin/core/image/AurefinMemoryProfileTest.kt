package dev.aurefin.core.image

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AurefinMemoryProfileTest {
    @Test
    fun tiersScaleMonotonicallyAndDisableWeakMemoryCache() {
        val ultraLow = AurefinMemoryProfile.forTier(AurefinMemoryTier.ULTRA_LOW)
        val low = AurefinMemoryProfile.forTier(AurefinMemoryTier.LOW)
        val std = AurefinMemoryProfile.forTier(AurefinMemoryTier.STANDARD)
        val desktop = AurefinMemoryProfile.forTier(AurefinMemoryTier.DESKTOP)

        assertTrue(ultraLow.imageMemoryCacheMaxBytes < low.imageMemoryCacheMaxBytes)
        assertTrue(low.imageMemoryCacheMaxBytes < std.imageMemoryCacheMaxBytes)
        assertTrue(std.imageMemoryCacheMaxBytes < desktop.imageMemoryCacheMaxBytes)
        assertEquals(10L * 1024L * 1024L, ultraLow.imageMemoryCacheMaxBytes)
        assertEquals(20L * 1024L * 1024L, low.imageMemoryCacheMaxBytes)
        assertEquals(32L * 1024L * 1024L, std.imageMemoryCacheMaxBytes)
        assertEquals(40L * 1024L * 1024L, desktop.imageMemoryCacheMaxBytes)

        assertFalse(ultraLow.weakMemoryCacheEnabled)
        assertFalse(low.weakMemoryCacheEnabled)
        assertFalse(std.weakMemoryCacheEnabled)
        assertFalse(desktop.weakMemoryCacheEnabled)

        assertTrue(ultraLow.preferRgb565)
        assertTrue(low.preferRgb565)
        assertTrue(std.preferRgb565)
        assertFalse(desktop.preferRgb565)

        assertEquals(800, ultraLow.maxBackdropWidthPx)
        assertEquals(960, low.maxBackdropWidthPx)
        assertEquals(1080, std.maxBackdropWidthPx)
        assertEquals(1280, desktop.maxBackdropWidthPx)

        assertTrue(ultraLow.maxWarmLibraries <= low.maxWarmLibraries)
        assertTrue(low.maxWarmLibraries <= std.maxWarmLibraries)
        assertTrue(std.maxWarmLibraries < desktop.maxWarmLibraries)
        assertEquals(24, desktop.mpvDemuxerMaxBytesMiB)
        assertEquals(6, desktop.mpvDemuxerMaxBackBytesMiB)
        assertEquals(10 * 1024 * 1024, ultraLow.media3TargetBufferBytes)
        assertEquals(6_000, ultraLow.media3MinBufferMs)
        assertEquals(12_000, ultraLow.media3MaxBufferMs)
        assertEquals(8L * 1024L * 1024L, ultraLow.media3MaxAssFontBytes)
        assertEquals(20 * 1024 * 1024, low.media3TargetBufferBytes)
        assertEquals(32 * 1024 * 1024, std.media3TargetBufferBytes)
    }

    @Test
    fun resolveAndroidTierClassifiesUltraLowLowAndStandardDevices() {
        val mib = 1024L * 1024L
        assertEquals(
            AurefinMemoryTier.ULTRA_LOW,
            AurefinMemoryProfile.resolveAndroidTier(
                is64Bit = true,
                isLowRamDevice = false,
                memoryClassMb = 256,
                totalRamBytes = 1_536L * mib,
            ),
        )
        assertEquals(
            AurefinMemoryTier.ULTRA_LOW,
            AurefinMemoryProfile.resolveAndroidTier(
                is64Bit = false,
                isLowRamDevice = true,
                memoryClassMb = 192,
                totalRamBytes = 2_048L * mib,
            ),
        )
        assertEquals(
            AurefinMemoryTier.LOW,
            AurefinMemoryProfile.resolveAndroidTier(
                is64Bit = false,
                isLowRamDevice = false,
                memoryClassMb = 256,
                totalRamBytes = 2_048L * mib,
            ),
        )
        assertEquals(
            AurefinMemoryTier.STANDARD,
            AurefinMemoryProfile.resolveAndroidTier(
                is64Bit = true,
                isLowRamDevice = false,
                memoryClassMb = 512,
                totalRamBytes = 6_144L * mib,
            ),
        )
    }
}
