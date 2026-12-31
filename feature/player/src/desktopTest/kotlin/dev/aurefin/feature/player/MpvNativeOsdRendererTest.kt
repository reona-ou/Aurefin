package dev.aurefin.feature.player

import dev.aurefin.core.player.PlayerEngineState
import dev.aurefin.core.player.PlayerPlaybackStatus
import dev.aurefin.core.player.PlayerStatsState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MpvNativeOsdRendererTest {
    @Test
    fun escapeAssTextNeutralizesBackslashesBracesAndNewlines() {
        val raw = "C:\\Movies\\New{HDR}\r\nLine2"
        val escaped = MpvNativeOsdRenderer.escapeAssText(raw)
        assertFalse(escaped.contains('\r'))
        assertFalse(escaped.contains('\n'))
        assertTrue(escaped.contains("\\\u2060M"))
        assertTrue(escaped.contains("\\\u2060N"))
        assertTrue(escaped.contains("\\{HDR\\}"))
    }

    @Test
    fun computeVirtualResolutionPreservesAspectRatioAndClampsExtremes() {
        assertEquals(1920 to 1080, MpvNativeOsdRenderer.computeVirtualResolution(1920, 1080))
        assertEquals(1920 to 1080, MpvNativeOsdRenderer.computeVirtualResolution(0, 0))
        assertEquals(2520 to 1080, MpvNativeOsdRenderer.computeVirtualResolution(2560, 1097))
        assertEquals(720 to 1080, MpvNativeOsdRenderer.computeVirtualResolution(300, 1200))
        assertEquals(3840 to 1080, MpvNativeOsdRenderer.computeVirtualResolution(6000, 1000))
    }

    @Test
    fun buildRoundedRectAssPathProducesValidVectorDrawing() {
        val rounded = MpvNativeOsdRenderer.buildRoundedRectAssPath(400, 200, 20)
        assertTrue(rounded.startsWith("m 20 0 l 380 0 b "))
        assertTrue(rounded.contains(" l 0 20 b "))

        val sharp = MpvNativeOsdRenderer.buildRoundedRectAssPath(100, 50, 0)
        assertEquals("m 0 0 l 100 0 100 50 0 50", sharp)
    }

    @Test
    fun buildStatsAndToastAndGestureHudProduceMultiLineAssEvents() {
        val statsAss = MpvNativeOsdRenderer.buildStatsAssEvents(
            stats = PlayerStatsState(
                hwdecCurrent = "d3d11va",
                videoCodec = "hevc",
                videoWidth = 3840,
                videoHeight = 2160,
                estimatedFps = 23.976,
                displayFps = 120.0,
                videoBitrateBps = 42_500_000L,
                audioCodec = "eac3",
                audioChannels = 6,
                audioSampleRate = 48_000,
                audioBitrateBps = 640_000L,
                droppedFramesVo = 0,
                droppedFramesDecoder = 1,
            ),
            bufferedTenths = 125,
            plan = null,
            mpvState = PlayerEngineState(isNativeAvailable = true, backendName = "libmpv (gpu-next / d3d11)"),
            startX = 28,
            topY = 112,
            isTouch = false,
        )
        assertTrue(statsAss.contains("\\p1"))
        assertTrue(statsAss.contains("实时播放信息"))
        assertTrue(statsAss.contains("按 I 关闭"))
        assertTrue(statsAss.contains("3840×2160"))
        assertTrue(statsAss.contains("42.50 Mbps"))
        assertTrue(statsAss.contains("12.5 秒"))

        val toastAss = MpvNativeOsdRenderer.buildToastAssEvents("音量 85%", resX = 1920, topY = 72)
        assertTrue(toastAss.contains("\\p1"))
        assertTrue(toastAss.contains("音量 85%"))

        val speedHudAss = MpvNativeOsdRenderer.buildGestureHudAssEvents(
            hud = PlayerGestureHud.SpeedBoost(2.0),
            resX = 1920,
            resY = 1080,
        )
        assertTrue(speedHudAss.contains("2.0× 倍速中"))
    }
}
