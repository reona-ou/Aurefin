package dev.aurefin.core.image

import coil3.request.ImageRequest
import coil3.request.allowRgb565

actual fun ImageRequest.Builder.applyPlatformMemoryProfile(
    profile: AurefinMemoryProfile,
): ImageRequest.Builder = if (profile.preferRgb565) {
    allowRgb565(true)
} else {
    this
}
