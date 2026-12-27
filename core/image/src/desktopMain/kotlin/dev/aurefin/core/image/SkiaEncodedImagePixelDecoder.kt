package dev.aurefin.core.image

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorInfo
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo

/**
 * Desktop (JVM / Skiko) implementation of [decodeImageArgbPixels] backed by native Skia
 * (WebP-capable without extra codecs).
 */
object SkiaEncodedImagePixelDecoder : EncodedImagePixelDecoder {
    override fun decodeArgbPixels(encodedBytes: ByteArray, maxWidth: Int, maxHeight: Int): IntArray? {
        // Skia throws (instead of returning null) on malformed / unsupported payloads.
        val skiaImage = runCatching { Image.makeFromEncoded(encodedBytes) }.getOrNull() ?: return null
        try {
            val width = skiaImage.width.coerceAtMost(maxWidth)
            val height = skiaImage.height.coerceAtMost(maxHeight)
            if (width <= 0 || height <= 0) return null

            val info = ImageInfo(
                colorInfo = ColorInfo(
                    colorType = ColorType.BGRA_8888,
                    alphaType = ColorAlphaType.UNPREMUL,
                    colorSpace = null,
                ),
                width = width,
                height = height,
            )
            val bitmap = Bitmap()
            bitmap.allocPixels(info)
            try {
                if (!skiaImage.readPixels(bitmap, 0, 0)) {
                    return null
                }
                val rawBytes = bitmap.readPixels() ?: return null
                val pixelCount = rawBytes.size / 4
                val argbPixels = IntArray(pixelCount)
                var offset = 0
                for (i in 0 until pixelCount) {
                    val b = rawBytes[offset].toInt() and 0xFF
                    val g = rawBytes[offset + 1].toInt() and 0xFF
                    val r = rawBytes[offset + 2].toInt() and 0xFF
                    val a = rawBytes[offset + 3].toInt() and 0xFF
                    argbPixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    offset += 4
                }
                return argbPixels
            } finally {
                bitmap.close()
            }
        } finally {
            skiaImage.close()
        }
    }
}

actual fun decodeImageArgbPixels(encodedBytes: ByteArray, maxWidth: Int, maxHeight: Int): IntArray? =
    SkiaEncodedImagePixelDecoder.decodeArgbPixels(encodedBytes, maxWidth, maxHeight)
