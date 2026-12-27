package dev.aurefin.core.image

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Coarse-grained device memory tiers used across desktop and Android targets to keep
 * memory usage bounded without degrading 60/120fps scrolling or playback smoothness.
 */
val LocalAurefinMemoryProfile = staticCompositionLocalOf { AurefinMemoryProfile.DESKTOP }

enum class AurefinMemoryTier {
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
) {
    companion object {
        private const val MIB = 1024L * 1024L
        private const val MIB_INT = 1024 * 1024

        val LOW = AurefinMemoryProfile(
            tier = AurefinMemoryTier.LOW,
            imageMemoryCacheMaxBytes = 32L * MIB,
            weakMemoryCacheEnabled = false,
            preferRgb565 = true,
            maxBackdropWidthPx = 960,
            homePosterPrefetchCount = 8,
            homeBackdropPrefetchCount = 4,
            libraryPosterPrefetchCount = 12,
            maxWarmLibraries = 1,
            detailPrefetchMaxEntries = 8,
            hoverDetailBackdropPrefetchEnabled = false,
            trickplayMaxEntries = 4,
            mpvDemuxerMaxBytesMiB = 24,
            mpvDemuxerMaxBackBytesMiB = 8,
            media3TargetBufferBytes = 32 * MIB_INT,
            media3MinBufferMs = 15_000,
            media3MaxBufferMs = 30_000,
        )

        val STANDARD = AurefinMemoryProfile(
            tier = AurefinMemoryTier.STANDARD,
            imageMemoryCacheMaxBytes = 56L * MIB,
            weakMemoryCacheEnabled = false,
            preferRgb565 = false,
            maxBackdropWidthPx = 1280,
            homePosterPrefetchCount = 16,
            homeBackdropPrefetchCount = 8,
            libraryPosterPrefetchCount = 20,
            maxWarmLibraries = 2,
            detailPrefetchMaxEntries = 16,
            hoverDetailBackdropPrefetchEnabled = true,
            trickplayMaxEntries = 6,
            mpvDemuxerMaxBytesMiB = 32,
            mpvDemuxerMaxBackBytesMiB = 8,
            media3TargetBufferBytes = 64 * MIB_INT,
            media3MinBufferMs = 20_000,
            media3MaxBufferMs = 45_000,
        )

        val DESKTOP = AurefinMemoryProfile(
            tier = AurefinMemoryTier.DESKTOP,
            imageMemoryCacheMaxBytes = 64L * MIB,
            weakMemoryCacheEnabled = false,
            preferRgb565 = false,
            maxBackdropWidthPx = 1280,
            homePosterPrefetchCount = 16,
            homeBackdropPrefetchCount = 8,
            libraryPosterPrefetchCount = 24,
            maxWarmLibraries = 3,
            detailPrefetchMaxEntries = 24,
            hoverDetailBackdropPrefetchEnabled = true,
            trickplayMaxEntries = 8,
            mpvDemuxerMaxBytesMiB = 48,
            mpvDemuxerMaxBackBytesMiB = 12,
            media3TargetBufferBytes = 64 * MIB_INT,
            media3MinBufferMs = 20_000,
            media3MaxBufferMs = 45_000,
        )

        fun forTier(tier: AurefinMemoryTier): AurefinMemoryProfile = when (tier) {
            AurefinMemoryTier.LOW -> LOW
            AurefinMemoryTier.STANDARD -> STANDARD
            AurefinMemoryTier.DESKTOP -> DESKTOP
        }
    }
}
