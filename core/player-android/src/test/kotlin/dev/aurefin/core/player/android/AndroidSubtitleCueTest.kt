package dev.aurefin.core.player.android

import kotlin.test.Test
import kotlin.test.assertEquals

class AndroidSubtitleCueTest {

    @Test
    fun cleansAssLineBreaksHardSpacesAndOverrideTags() {
        val cleaned = cleanSubtitleCueText("{\\an8\\fs22}こんにちは\\h世界\\N你好世界")
        assertEquals("こんにちは 世界\n你好世界", cleaned)
    }

    @Test
    fun ordersBilingualAndTopNoteCuesAndDeduplicatesTwinEffectLayers() {
        val cues = listOf(
            AndroidSubtitleCue(text = "你好世界", lineFraction = 0.94f),
            AndroidSubtitleCue(text = "顶部歌词", lineFraction = 0.06f),
            AndroidSubtitleCue(
                text = "こんにちは",
                lineFraction = 0.86f,
                spans = emptyList(),
            ),
            // Duplicate effect layer at nearly identical vertical line carrying color span
            AndroidSubtitleCue(
                text = "こんにちは",
                lineFraction = 0.865f,
                spans = listOf(AndroidSubtitleSpan(0, 5, argbColor = 0xFFFFFF00.toInt())),
            ),
        )

        val result = normalizeAndOrderSubtitleCues(cues)
        assertEquals(listOf("顶部歌词", "こんにちは", "你好世界"), result.map { it.text })
        assertEquals(AndroidSubtitleRegion.TOP, result[0].region)
        assertEquals(AndroidSubtitleRegion.BOTTOM, result[1].region)
        assertEquals(AndroidSubtitleRegion.BOTTOM, result[2].region)
        assertEquals(1, result[1].spans.size, "should prefer the duplicate cue that preserves styling spans")
    }
}
