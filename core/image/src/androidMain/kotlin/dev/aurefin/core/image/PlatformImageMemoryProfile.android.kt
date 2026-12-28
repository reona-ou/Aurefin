package dev.aurefin.core.image

import android.graphics.Bitmap
import coil3.request.ImageRequest
import coil3.request.allowRgb565
import coil3.request.bitmapConfig

actual fun ImageRequest.Builder.applyPlatformMemoryProfile(
    profile: AurefinMemoryProfile,
): ImageRequest.Builder = this
    // Force software bitmap decoding on Android. Coil 3 defaults to Bitmap.Config.HARDWARE
    // (ImageDecoder.ALLOCATOR_HARDWARE), which calls AHardwareBuffer_allocate(RGBA_8888,
    // GPU_SAMPLED_IMAGE). Some Amlogic/Mali Android TV builds (e.g. T950S Android 13) reject
    // that format/usage in mali_gralloc and every decoded image renders as an empty placeholder.
    // Software ARGB_8888 + allowRgb565 keeps alpha for transparent assets while cutting opaque
    // poster/backdrop memory in half on low-RAM devices.
    .bitmapConfig(Bitmap.Config.ARGB_8888)
    .apply {
        if (profile.preferRgb565) {
            allowRgb565(true)
        }
    }
