package dev.aurefin.core.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/**
 * Android implementation of [decodeImageArgbPixels] backed by `BitmapFactory`.
 *
 * Uses `inJustDecodeBounds` + power-of-two `inSampleSize` to keep memory bounded for 64px WebP
 * thumbnails, then scales the remainder down to the requested sample bounds before reading pixels.
 */
actual fun decodeImageArgbPixels(encodedBytes: ByteArray, maxWidth: Int, maxHeight: Int): IntArray? {
    if (maxWidth <= 0 || maxHeight <= 0 || encodedBytes.isEmpty()) return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(encodedBytes, 0, encodedBytes.size, bounds)
        val sourceWidth = bounds.outWidth
        val sourceHeight = bounds.outHeight
        if (sourceWidth <= 0 || sourceHeight <= 0) return@runCatching null

        var sampleSize = 1
        while (sourceWidth / (sampleSize * 2) >= maxWidth && sourceHeight / (sampleSize * 2) >= maxHeight) {
            sampleSize *= 2
        }
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeByteArray(encodedBytes, 0, encodedBytes.size, decodeOptions)
            ?: return@runCatching null

        var scaled: Bitmap? = null
        try {
            val targetWidth = decoded.width.coerceAtMost(maxWidth).coerceAtLeast(1)
            val targetHeight = decoded.height.coerceAtMost(maxHeight).coerceAtLeast(1)
            val source = if (decoded.width != targetWidth || decoded.height != targetHeight) {
                Bitmap.createScaledBitmap(decoded, targetWidth, targetHeight, true).also { scaled = it }
            } else {
                decoded
            }
            val pixels = IntArray(targetWidth * targetHeight)
            source.getPixels(pixels, 0, targetWidth, 0, 0, targetWidth, targetHeight)
            pixels
        } finally {
            scaled?.let { if (!it.isRecycled) it.recycle() }
            if (!decoded.isRecycled) decoded.recycle()
        }
    }.getOrNull()
}
