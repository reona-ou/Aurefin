package dev.aurefin.core.image

/**
 * Injectable seam over [decodeImageArgbPixels] for [HctSeedColorExtractor].
 *
 * Production always uses the platform `expect fun` (Skia on desktop, `BitmapFactory` on Android),
 * while tests can substitute a deterministic decoder without needing native image codecs.
 */
fun interface EncodedImagePixelDecoder {
    /**
     * Decodes [encodedBytes] and returns tightly packed `0xAARRGGBB` pixels, downscaled so that
     * width <= [maxWidth] and height <= [maxHeight]; returns `null` when the bytes cannot be decoded.
     */
    fun decodeArgbPixels(encodedBytes: ByteArray, maxWidth: Int, maxHeight: Int): IntArray?
}
