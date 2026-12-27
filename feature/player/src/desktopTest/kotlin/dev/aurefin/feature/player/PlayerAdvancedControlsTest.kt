package dev.aurefin.feature.player

import dev.aurefin.core.player.StubPlayerController
import dev.aurefin.core.player.SubtitleStyle
import dev.aurefin.core.player.VideoAspectMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayerAdvancedControlsTest {

    @Test
    fun videoAspectModeMapsShortCodesAndMpvProperties() {
        assertEquals(VideoAspectMode.FIT, VideoAspectMode.fromShortCode(null))
        assertEquals(VideoAspectMode.FIT, VideoAspectMode.fromShortCode("unknown"))
        assertEquals(VideoAspectMode.FILL, VideoAspectMode.fromShortCode("FILL"))
        assertEquals(VideoAspectMode.STRETCH, VideoAspectMode.fromShortCode("stretch"))
        assertEquals(VideoAspectMode.RATIO_21_9, VideoAspectMode.fromShortCode("21:9"))

        assertEquals(1.0, VideoAspectMode.FILL.mpvPanscan)
        assertTrue(VideoAspectMode.FILL.mpvKeepAspect)
        assertFalse(VideoAspectMode.STRETCH.mpvKeepAspect)
        assertEquals("16:9", VideoAspectMode.RATIO_16_9.mpvAspectOverride)
    }

    @Test
    fun subtitleStyleNormalizesAndFormatsMpvBackColor() {
        val clamped = SubtitleStyle(scale = 9.0f, verticalPosition = 2, backgroundAlpha = -1.0f).normalized()
        assertEquals(2.5f, clamped.scale)
        assertEquals(10, clamped.verticalPosition)
        assertEquals(0.0f, clamped.backgroundAlpha)
        assertEquals("#00000000", clamped.toMpvBackColor())

        assertEquals("#FF000000", SubtitleStyle(backgroundAlpha = 1.0f).toMpvBackColor())
        assertEquals("#A6000000", SubtitleStyle.BOXED.toMpvBackColor())
    }

    @Test
    fun stubPlayerControllerUpdatesSubtitleAndAspectState() {
        val stub = StubPlayerController()
        stub.setSubtitleDelay(1.5)
        stub.setSubtitleStyle(scale = 1.25f, verticalPosition = 92, backgroundAlpha = 0.5f)
        stub.setAspectRatioMode(VideoAspectMode.RATIO_4_3)

        val state = stub.state.value
        assertEquals(1.5, state.subtitleDelaySeconds)
        assertEquals(1.25f, state.subtitleStyle.scale)
        assertEquals(92, state.subtitleStyle.verticalPosition)
        assertEquals(0.5f, state.subtitleStyle.backgroundAlpha)
        assertEquals(VideoAspectMode.RATIO_4_3, state.aspectRatioMode)
    }
}
