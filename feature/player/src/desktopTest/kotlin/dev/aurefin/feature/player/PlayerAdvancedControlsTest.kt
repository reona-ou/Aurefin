package dev.aurefin.feature.player

import dev.aurefin.core.player.DesktopRenderQualityMode
import dev.aurefin.core.player.StubPlayerController
import dev.aurefin.core.player.SubtitleStyle
import dev.aurefin.core.player.VideoAspectMode
import java.time.ZoneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
        stub.setHdrComputePeak(true)
        stub.setRenderQualityMode(DesktopRenderQualityMode.HIGH_QUALITY)

        val state = stub.state.value
        assertEquals(1.5, state.subtitleDelaySeconds)
        assertEquals(1.25f, state.subtitleStyle.scale)
        assertEquals(92, state.subtitleStyle.verticalPosition)
        assertEquals(0.5f, state.subtitleStyle.backgroundAlpha)
        assertEquals(VideoAspectMode.RATIO_4_3, state.aspectRatioMode)
        assertTrue(state.hdrComputePeakEnabled)
        assertEquals(DesktopRenderQualityMode.HIGH_QUALITY, state.renderQualityMode)
    }

    @Test
    fun desktopRenderQualityModeMapsShortCodes() {
        assertEquals(DesktopRenderQualityMode.FAST, DesktopRenderQualityMode.fromShortCode(null))
        assertEquals(DesktopRenderQualityMode.FAST, DesktopRenderQualityMode.fromShortCode("unknown"))
        assertEquals(DesktopRenderQualityMode.FAST, DesktopRenderQualityMode.fromShortCode("fast"))
        assertEquals(DesktopRenderQualityMode.BALANCED, DesktopRenderQualityMode.fromShortCode("BALANCED"))
        assertEquals(DesktopRenderQualityMode.HIGH_QUALITY, DesktopRenderQualityMode.fromShortCode("high_quality"))
        assertEquals(DesktopRenderQualityMode.HIGH_QUALITY, DesktopRenderQualityMode.fromShortCode("quality"))
    }

    @Test
    fun formatEndTimeEtaRespectsPlaybackSpeedAndBounds() {
        // 2026-12-31T10:00:00Z = 1798711200000L
        val baseMillis = 1_798_711_200_000L
        assertEquals("11:00", formatEndTimeEta(3600.0, speed = 1.0, nowMillis = baseMillis, zoneId = ZoneOffset.UTC))
        assertEquals("10:30", formatEndTimeEta(3600.0, speed = 2.0, nowMillis = baseMillis, zoneId = ZoneOffset.UTC))
        assertNull(formatEndTimeEta(0.0, speed = 1.0, nowMillis = baseMillis, zoneId = ZoneOffset.UTC))
        assertNull(formatEndTimeEta(-10.0, speed = 1.0, nowMillis = baseMillis, zoneId = ZoneOffset.UTC))
    }
}
