package dev.aurefin.core.image

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

actual fun decodeEncodedImageBitmap(encodedBytes: ByteArray): ImageBitmap? {
    if (encodedBytes.isEmpty()) return null
    return runCatching {
        BitmapFactory.decodeByteArray(encodedBytes, 0, encodedBytes.size)?.asImageBitmap()
    }.getOrNull()
}
