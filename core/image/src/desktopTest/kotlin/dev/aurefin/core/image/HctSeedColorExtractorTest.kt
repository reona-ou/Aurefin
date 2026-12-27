package dev.aurefin.core.image

import kotlinx.coroutines.runBlocking
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class HctSeedColorExtractorTest {
    @Test
    fun `extractFromArgbPixels picks vibrant seed color over dark neutral backdrop`() {
        val pixels = IntArray(200) { idx ->
            if (idx < 140) 0xFF14161A.toInt() else 0xFFE65100.toInt()
        }
        val seed = HctSeedColorExtractor.extractFromArgbPixels(pixels)
        val r = ((seed shr 16) and 0xFF).toInt()
        val b = (seed and 0xFF).toInt()
        assertTrue(r > b + 60, "Expected warm orange seed color, got 0x${seed.toString(16)}")
    }

    @Test
    fun `extractFromArgbPixels falls back cleanly on empty input`() {
        assertEquals(
            HctSeedColorExtractor.DEFAULT_FALLBACK_ARGB,
            HctSeedColorExtractor.extractFromArgbPixels(IntArray(0)),
        )
    }

    @Test
    fun `skia decoder converts encoded PNG pixels to packed ARGB`() {
        val argb = SkiaEncodedImagePixelDecoder.decodeArgbPixels(
            encodedBytes = solidColorPng(0xFFFF0000.toInt(), size = 8),
            maxWidth = 64,
            maxHeight = 96,
        )
        assertNotNull(argb)
        assertEquals(64, argb.size)
        assertTrue(argb.all { it == 0xFFFF0000.toInt() }, "Expected every pixel to be opaque red")
    }

    @Test
    fun `skia decoder returns null for non-image bytes`() {
        assertEquals(null, SkiaEncodedImagePixelDecoder.decodeArgbPixels("not-an-image".toByteArray(), 64, 96))
    }

    @Test
    fun `extractFromEncodedImage resolves vibrant seed from encoded thumbnail`() = runBlocking {
        val bytes = solidColorPng(0xFFE65100.toInt(), size = 16)
        val extractor = HctSeedColorExtractor()
        val seed = extractor.extractFromEncodedImage(bytes)
        assertNotNull(seed, "Expected Skia-backed extraction to succeed")
        assertNotEquals(HctSeedColorExtractor.DEFAULT_FALLBACK_ARGB, seed)
        val r = ((seed shr 16) and 0xFF).toInt()
        val b = (seed and 0xFF).toInt()
        assertTrue(r > b + 60, "Expected warm orange seed color, got 0x${seed.toString(16)}")
    }

    @Test
    fun `extractFromEncodedImage uses injected platform pixel decoder`() = runBlocking {
        val decoderCallCount = intArrayOf(0)
        val extractor = HctSeedColorExtractor(
            pixelDecoder = EncodedImagePixelDecoder { _, maxWidth, maxHeight ->
                decoderCallCount[0]++
                assertEquals(64, maxWidth)
                assertEquals(96, maxHeight)
                IntArray(64) { 0xFFE65100.toInt() }
            },
        )
        val seed = extractor.extractFromEncodedImage(byteArrayOf(1, 2, 3))
        assertNotNull(seed)
        assertEquals(1, decoderCallCount[0], "Expected the injected decoder to be invoked exactly once")
        val r = ((seed shr 16) and 0xFF).toInt()
        val b = (seed and 0xFF).toInt()
        assertTrue(r > b + 60, "Expected warm orange seed color, got 0x${seed.toString(16)}")
    }

    private fun solidColorPng(argb: Int, size: Int): ByteArray {
        val image = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until size) {
            for (x in 0 until size) {
                image.setRGB(x, y, argb)
            }
        }
        val out = ByteArrayOutputStream()
        ImageIO.write(image, "png", out)
        return out.toByteArray()
    }
}
