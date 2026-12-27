package dev.aurefin.core.image

import coil3.request.ImageRequest

/**
 * Applies platform-specific image decoding memory optimizations (e.g. `RGB_565` for opaque
 * posters/backdrops on low-RAM Android targets; no-op on desktop Skia).
 */
expect fun ImageRequest.Builder.applyPlatformMemoryProfile(
    profile: AurefinMemoryProfile,
): ImageRequest.Builder
