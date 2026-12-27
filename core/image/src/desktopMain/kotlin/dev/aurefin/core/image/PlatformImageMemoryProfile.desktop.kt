package dev.aurefin.core.image

import coil3.request.ImageRequest

actual fun ImageRequest.Builder.applyPlatformMemoryProfile(
    profile: AurefinMemoryProfile,
): ImageRequest.Builder = this
