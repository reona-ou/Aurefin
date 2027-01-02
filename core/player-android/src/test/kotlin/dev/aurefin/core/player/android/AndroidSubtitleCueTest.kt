package dev.aurefin.core.player.android

import kotlin.test.Test
import kotlin.test.assertContentEquals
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

    @Test
    fun classifiesOnlyBottomRegionAssClustersForOsdLift() {
        val frameH = 1080f
        val spans = listOf(
            // 0: Top OP/ED lyrics (4%..11%)
            AssVerticalSpan(top = 44f, bottom = 118f),
            // 1: Center sign typesetting (44%..52%)
            AssVerticalSpan(top = 475f, bottom = 562f),
            // 2: Bilingual bottom line 1 (79%..85%)
            AssVerticalSpan(top = 853f, bottom = 918f),
            // 3: Bilingual bottom line 2 (87%..94%) — merges with line 1 into one bottom cluster
            AssVerticalSpan(top = 940f, bottom = 1015f),
            // 4: Full-height decorative border (10%..95%) — should NOT lift
            AssVerticalSpan(top = 108f, bottom = 1026f),
        )
        // Without full-height span merging everything: test separate frame first
        val standardMask = classifyBottomRegionAssIndices(spans.subList(0, 4), frameH)
        assertContentEquals(booleanArrayOf(false, false, true, true), standardMask)

        // Full-height overlay spanning top to bottom must never be classified as bottom-only
        val tallMask = classifyBottomRegionAssIndices(listOf(spans[4]), frameH)
        assertContentEquals(booleanArrayOf(false), tallMask)

        // Lower-middle speaker sign (56%..64%) stays anchored, bottom dialogue (84%..93%) lifts
        val lowerMidAndBottom = classifyBottomRegionAssIndices(
            listOf(
                AssVerticalSpan(top = 605f, bottom = 691f),
                AssVerticalSpan(top = 907f, bottom = 1004f),
            ),
            frameH,
        )
        assertContentEquals(booleanArrayOf(false, true), lowerMidAndBottom)
    }
}
