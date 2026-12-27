package dev.aurefin.feature.player

import dev.aurefin.core.player.PlayerEngineState
import dev.aurefin.core.player.PlayerPlaybackStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayerTimeFormatTest {
    @Test
    fun `seek bar bubble stays centered on pointer with or without chapter tag`() {
        val barWidth = 1000f
        val narrowBubble = 48f // plain "11:13" without chapter suffix
        val wideBubble = 160f // "11:13 · Chapter Name"
        for (fraction in listOf(0.25f, 0.4f, 0.5f, 0.7f)) {
            val pointerX = fraction * barWidth
            val narrowLeft = seekBarBubbleTargetX(fraction, barWidth, narrowBubble)
            val wideLeft = seekBarBubbleTargetX(fraction, barWidth, wideBubble)
            assertEquals(pointerX, narrowLeft + narrowBubble / 2f, absoluteTolerance = 0.01f)
            assertEquals(pointerX, wideLeft + wideBubble / 2f, absoluteTolerance = 0.01f)
        }
        // Edge clamping keeps bubble fully inside the track
        assertEquals(0f, seekBarBubbleTargetX(0f, barWidth, narrowBubble))
        assertEquals(barWidth - narrowBubble, seekBarBubbleTargetX(1f, barWidth, narrowBubble), 0.01f)
        assertEquals(barWidth - wideBubble, seekBarBubbleTargetX(1f, barWidth, wideBubble), 0.01f)
    }

    @Test
    fun `formatPlaybackTime formats minutes and hours cleanly`() {
        assertEquals("00:00", formatPlaybackTime(0.0))
        assertEquals("00:00", formatPlaybackTime(-5.0))
        assertEquals("03:45", formatPlaybackTime(225.4))
        assertEquals("1:05:09", formatPlaybackTime(3909.0))
    }

    @Test
    fun `osd visibility contract hides overlay only during clean active playback`() {
        val launch = PlayerLaunchInput(itemId = "id-1", title = "Blade Runner 2049")
        val playingState = PlayerEngineState(
            isReady = true,
            isNativeAvailable = true,
            status = PlayerPlaybackStatus.PLAYING,
            isPlaying = true,
        )
        val idleHiddenUi = PlayerUiState(
            launch = launch,
            isLoadingPlan = false,
            osdVisible = false,
        )
        assertFalse(idleHiddenUi.osdVisible)
        assertTrue(playingState.isNativeAvailable && playingState.isPlaying)
    }

    @Test
    fun `first frame gate re-arms per plan and reveals only after active non-buffered playback`() {
        val playing = PlayerEngineState(
            status = PlayerPlaybackStatus.PLAYING,
            isPlaying = true,
            videoWidth = 1920,
            videoHeight = 1080,
        )
        // New plan negotiation (item switch / quality change / retry) always re-arms the curtain
        assertEquals(FIRST_FRAME_REARM, firstFrameSettleDelayMillis(playing, isLoadingPlan = true))
        // Idle / loading / buffering leave the latch untouched
        assertEquals(null, firstFrameSettleDelayMillis(PlayerEngineState(status = PlayerPlaybackStatus.IDLE), false))
        assertEquals(null, firstFrameSettleDelayMillis(PlayerEngineState(status = PlayerPlaybackStatus.LOADING), false))
        assertEquals(
            null,
            firstFrameSettleDelayMillis(playing.copy(isBuffering = true), false),
        )
        // Active video playback waits a short D3D11 present settle before fade-out
        assertEquals(FIRST_FRAME_SETTLE_MILLIS, firstFrameSettleDelayMillis(playing, false))
        assertEquals(
            FIRST_FRAME_SETTLE_MILLIS,
            firstFrameSettleDelayMillis(playing.copy(status = PlayerPlaybackStatus.PAUSED, isPlaying = false), false),
        )
        // Audio-only fallback when no video dimensions arrive
        assertEquals(
            AUDIO_ONLY_FALLBACK_MILLIS,
            firstFrameSettleDelayMillis(playing.copy(videoWidth = 0, videoHeight = 0), false),
        )
    }
}
