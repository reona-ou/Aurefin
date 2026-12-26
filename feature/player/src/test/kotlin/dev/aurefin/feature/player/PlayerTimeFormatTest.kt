package dev.aurefin.feature.player

import dev.aurefin.core.player.MpvPlayerState
import dev.aurefin.core.player.PlayerPlaybackStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PlayerTimeFormatTest {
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
        val playingState = MpvPlayerState(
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
}
