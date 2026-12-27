package dev.aurefin.core.image

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import org.jetbrains.skia.Image

actual fun decodeEncodedImageBitmap(encodedBytes: ByteArray): ImageBitmap? {
    if (encodedBytes.isEmpty()) return null
    return runCatching {
        Image.makeFromEncoded(encodedBytes).use { it.toComposeImageBitmap() }
    }.getOrNull()
}
