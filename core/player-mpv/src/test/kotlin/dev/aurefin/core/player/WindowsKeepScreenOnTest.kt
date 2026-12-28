package dev.aurefin.core.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WindowsKeepScreenOnTest {
    @Test
    fun `computeExecutionStateFlags enables display and system wake flags when active`() {
        val activeFlags = WindowsHwndHelper.computeExecutionStateFlags(keepOn = true)
        assertEquals(
            WindowsHwndHelper.ES_CONTINUOUS or
                WindowsHwndHelper.ES_DISPLAY_REQUIRED or
                WindowsHwndHelper.ES_SYSTEM_REQUIRED,
            activeFlags,
        )
        assertEquals(
            WindowsHwndHelper.ES_CONTINUOUS,
            WindowsHwndHelper.computeExecutionStateFlags(keepOn = false),
        )
    }

    @Test
    fun `shouldKeepScreenOn tracks active playback states and releases when idle or paused`() {
        assertTrue(PlayerEngineState(status = PlayerPlaybackStatus.PLAYING, isPlaying = true).shouldKeepScreenOn)
        assertTrue(PlayerEngineState(status = PlayerPlaybackStatus.LOADING).shouldKeepScreenOn)
        assertTrue(PlayerEngineState(status = PlayerPlaybackStatus.BUFFERING, isBuffering = true).shouldKeepScreenOn)
        assertTrue(PlayerEngineState(status = PlayerPlaybackStatus.IDLE, isPlaying = true).shouldKeepScreenOn)

        assertFalse(PlayerEngineState(status = PlayerPlaybackStatus.IDLE, isPlaying = false).shouldKeepScreenOn)
        assertFalse(PlayerEngineState(status = PlayerPlaybackStatus.PAUSED, isPlaying = false).shouldKeepScreenOn)
        assertFalse(PlayerEngineState(status = PlayerPlaybackStatus.ENDED, isPlaying = false).shouldKeepScreenOn)
        assertFalse(PlayerEngineState(status = PlayerPlaybackStatus.ERROR, isPlaying = false).shouldKeepScreenOn)
    }
}
