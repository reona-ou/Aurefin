package dev.aurefin.core.image

import kotlin.test.Test
import kotlin.test.assertEquals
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
}
