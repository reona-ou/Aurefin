package dev.aurefin.core.image

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Coarse-grained device memory tiers used across desktop and Android targets to keep
 * memory usage bounded without degrading 60/120fps scrolling or playback smoothness.
 */
val LocalAurefinMemoryProfile = staticCompositionLocalOf { AurefinMemoryProfile.DESKTOP }

enum class AurefinMemoryTier {
    /** <=1.5 GiB RAM or 32-bit `isLowRamDevice` Android TV boxes / projectors. */
    ULTRA_LOW,

    /** 32-bit Android (`armeabi-v7a`), `isLowRamDevice`, <=192 MB memoryClass, or <=3 GiB RAM. */
    LOW,

    /** 64-bit Android tablets / TVs with >3 GiB RAM. */
    STANDARD,

    /** Windows x64 / ARM64 desktop targets. */
    DESKTOP,
}

/**
 * Unified cross-platform memory pressure levels triggered by Android `onTrimMemory`,
 * Windows minimize-idle hooks, or fullscreen playback entry.
 */
enum class MemoryTrimLevel {
    /** Trim speculative metadata caches and non-active library controllers. */
    MODERATE,

    /** App is hidden / minimized or playback is fullscreen: clear UI bitmap caches too. */
    BACKGROUND,

    /** Severe system memory pressure: drop all non-essential caches aggressively. */
    CRITICAL,
}

/**
 * Single source of truth for cross-platform memory budgets (see `docs/MEMORY_OPTIMIZATION_PLAN.md`).
 */
data class AurefinMemoryProfile(
    val tier: AurefinMemoryTier,
    val imageMemoryCacheMaxBytes: Long,
    val weakMemoryCacheEnabled: Boolean,
    val preferRgb565: Boolean,
    val maxBackdropWidthPx: Int,
    val homePosterPrefetchCount: Int,
    val homeBackdropPrefetchCount: Int,
    val libraryPosterPrefetchCount: Int,
    val maxWarmLibraries: Int,
    val detailPrefetchMaxEntries: Int,
    val hoverDetailBackdropPrefetchEnabled: Boolean,
    val trickplayMaxEntries: Int,
    val mpvDemuxerMaxBytesMiB: Int,
    val mpvDemuxerMaxBackBytesMiB: Int,
    val media3TargetBufferBytes: Int,
    val media3MinBufferMs: Int,
    val media3MaxBufferMs: Int,
    val media3BufferForPlaybackMs: Int = 2_000,
    val media3BufferForPlaybackAfterRebufferMs: Int = 4_000,
    val media3MaxAssFontBytes: Long = 32L * 1024L * 1024L,
) {
    companion object {
        private const val MIB = 1024L * 1024L
        private const val MIB_INT = 1024 * 1024
        private const val ULTRA_LOW_RAM_THRESHOLD_BYTES = 1_536L * MIB
        private const val LOW_RAM_THRESHOLD_BYTES = 3L * 1024L * MIB

        val ULTRA_LOW = AurefinMemoryProfile(
            tier = AurefinMemoryTier.ULTRA_LOW,
            imageMemoryCacheMaxBytes = 10L * MIB,
            weakMemoryCacheEnabled = false,
            preferRgb565 = true,
            maxBackdropWidthPx = 800,
            homePosterPrefetchCount = 4,
            homeBackdropPrefetchCount = 2,
            libraryPosterPrefetchCount = 6,
            maxWarmLibraries = 1,
            detailPrefetchMaxEntries = 4,
            hoverDetailBackdropPrefetchEnabled = false,
            trickplayMaxEntries = 2,
            mpvDemuxerMaxBytesMiB = 12,
            mpvDemuxerMaxBackBytesMiB = 4,
            media3TargetBufferBytes = 10 * MIB_INT,
            media3MinBufferMs = 6_000,
            media3MaxBufferMs = 12_000,
            media3BufferForPlaybackMs = 1_500,
            media3BufferForPlaybackAfterRebufferMs = 3_000,
            media3MaxAssFontBytes = 8L * MIB,
        )

        val LOW = AurefinMemoryProfile(
            tier = AurefinMemoryTier.LOW,
            imageMemoryCacheMaxBytes = 20L * MIB,
            weakMemoryCacheEnabled = false,
            preferRgb565 = true,
            maxBackdropWidthPx = 960,
            homePosterPrefetchCount = 6,
            homeBackdropPrefetchCount = 3,
            libraryPosterPrefetchCount = 8,
            maxWarmLibraries = 1,
            detailPrefetchMaxEntries = 6,
            hoverDetailBackdropPrefetchEnabled = false,
            trickplayMaxEntries = 3,
            mpvDemuxerMaxBytesMiB = 20,
            mpvDemuxerMaxBackBytesMiB = 6,
            media3TargetBufferBytes = 20 * MIB_INT,
            media3MinBufferMs = 10_000,
            media3MaxBufferMs = 20_000,
            media3MaxAssFontBytes = 16L * MIB,
        )

        val STANDARD = AurefinMemoryProfile(
            tier = AurefinMemoryTier.STANDARD,
            imageMemoryCacheMaxBytes = 32L * MIB,
            weakMemoryCacheEnabled = false,
            preferRgb565 = true,
            maxBackdropWidthPx = 1080,
            homePosterPrefetchCount = 10,
            homeBackdropPrefetchCount = 4,
            libraryPosterPrefetchCount = 12,
            maxWarmLibraries = 1,
            detailPrefetchMaxEntries = 10,
            hoverDetailBackdropPrefetchEnabled = false,
            trickplayMaxEntries = 4,
            mpvDemuxerMaxBytesMiB = 24,
            mpvDemuxerMaxBackBytesMiB = 6,
            media3TargetBufferBytes = 32 * MIB_INT,
            media3MinBufferMs = 15_000,
            media3MaxBufferMs = 30_000,
            media3MaxAssFontBytes = 32L * MIB,
        )

        val DESKTOP = AurefinMemoryProfile(
            tier = AurefinMemoryTier.DESKTOP,
            imageMemoryCacheMaxBytes = 40L * MIB,
            weakMemoryCacheEnabled = false,
            preferRgb565 = false,
            maxBackdropWidthPx = 1280,
            homePosterPrefetchCount = 12,
            homeBackdropPrefetchCount = 4,
            libraryPosterPrefetchCount = 16,
            maxWarmLibraries = 2,
            detailPrefetchMaxEntries = 16,
            hoverDetailBackdropPrefetchEnabled = true,
            trickplayMaxEntries = 6,
            mpvDemuxerMaxBytesMiB = 24,
            mpvDemuxerMaxBackBytesMiB = 6,
            media3TargetBufferBytes = 32 * MIB_INT,
            media3MinBufferMs = 15_000,
            media3MaxBufferMs = 30_000,
            media3MaxAssFontBytes = 32L * MIB,
        )

        fun forTier(tier: AurefinMemoryTier): AurefinMemoryProfile = when (tier) {
            AurefinMemoryTier.ULTRA_LOW -> ULTRA_LOW
            AurefinMemoryTier.LOW -> LOW
            AurefinMemoryTier.STANDARD -> STANDARD
            AurefinMemoryTier.DESKTOP -> DESKTOP
        }

        /**
         * Classifies an Android device into [AurefinMemoryTier.ULTRA_LOW], [AurefinMemoryTier.LOW],
         * or [AurefinMemoryTier.STANDARD].
         */
        fun resolveAndroidTier(
            is64Bit: Boolean,
            isLowRamDevice: Boolean,
            memoryClassMb: Int,
            totalRamBytes: Long,
        ): AurefinMemoryTier {
            val isUltraLowByRam = totalRamBytes in 1L..ULTRA_LOW_RAM_THRESHOLD_BYTES
            if (isUltraLowByRam || (!is64Bit && isLowRamDevice)) {
                return AurefinMemoryTier.ULTRA_LOW
            }
            val isLowByRam = totalRamBytes in 1L..LOW_RAM_THRESHOLD_BYTES
            if (!is64Bit || isLowRamDevice || memoryClassMb in 1..192 || isLowByRam) {
                return AurefinMemoryTier.LOW
            }
            return AurefinMemoryTier.STANDARD
        }
    }
}
