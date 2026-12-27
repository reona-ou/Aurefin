package dev.aurefin.feature.player

import dev.aurefin.core.player.PlayerEngineState
import dev.aurefin.core.player.PlayerPlaybackStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Covers the first-frame blackout gate that sits between the detail-page entry curtain and the
 * transparent OSD overlay: startup, mid-playback rebuffering, quality/episode re-arm, settle
 * cancellation by newer snapshots, and the audio-only fallback.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class FirstFrameCurtainGateTest {
    private val launch = PlayerLaunchInput(itemId = "id-1", title = "Blade Runner 2049")

    private fun mpv(
        status: PlayerPlaybackStatus,
        width: Int = 1920,
        height: Int = 1080,
        buffering: Boolean = false,
    ) = PlayerEngineState(
        isReady = true,
        isNativeAvailable = true,
        status = status,
        isPlaying = status == PlayerPlaybackStatus.PLAYING,
        isBuffering = buffering,
        videoWidth = width,
        videoHeight = height,
    )

    private val loading = mpv(PlayerPlaybackStatus.LOADING, width = 0, height = 0, buffering = true)
    private val playing = mpv(PlayerPlaybackStatus.PLAYING)

    @Test
    fun `startup stays armed through idle loading and buffering then reveals after settle delay`() = runTest {
        val gate = FirstFrameCurtainGate()
        assertFalse(gate.ready.value)

        gate.onSnapshot(mpv(PlayerPlaybackStatus.IDLE, width = 0, height = 0), isLoadingPlan = false)
        assertFalse(gate.ready.value)
        gate.onSnapshot(loading, isLoadingPlan = false)
        assertFalse(gate.ready.value)
        gate.onSnapshot(playing.copy(isBuffering = true), isLoadingPlan = false)
        assertFalse(gate.ready.value)

        val settle = launch { gate.onSnapshot(playing, isLoadingPlan = false) }
        advanceTimeBy(FIRST_FRAME_SETTLE_MILLIS - 1)
        runCurrent()
        assertFalse(gate.ready.value, "curtain must still be armed one millisecond before the settle window ends")
        advanceTimeBy(1)
        runCurrent()
        assertTrue(gate.ready.value)
        settle.join()
    }

    @Test
    fun `mid playback rebuffer and paused playback never re-arm the curtain once revealed`() = runTest {
        val gate = FirstFrameCurtainGate()
        gate.onSnapshot(playing, isLoadingPlan = false)
        advanceTimeBy(FIRST_FRAME_SETTLE_MILLIS)
        runCurrent()
        assertTrue(gate.ready.value)

        // Mid-playback stutter: buffering snapshot leaves the latch untouched (no blackout flash)
        gate.onSnapshot(playing.copy(isBuffering = true), isLoadingPlan = false)
        assertTrue(gate.ready.value)
        gate.onSnapshot(loading, isLoadingPlan = false)
        assertTrue(gate.ready.value)
        gate.onSnapshot(playing, isLoadingPlan = false)
        assertTrue(gate.ready.value)
        // Paused playback keeps the revealed curtain released
        gate.onSnapshot(mpv(PlayerPlaybackStatus.PAUSED), isLoadingPlan = false)
        assertTrue(gate.ready.value)
    }

    @Test
    fun `quality or episode negotiation re-arms the curtain and next active playback reveals again`() = runTest {
        val gate = FirstFrameCurtainGate()
        val mpvFlow = MutableStateFlow(playing)
        val uiFlow = MutableStateFlow(PlayerUiState(launch = launch, isLoadingPlan = false, osdVisible = false))
        val pipeline = backgroundScope.launch {
            combine(mpvFlow, uiFlow) { mpv, ui -> mpv to ui }
                .collectLatest { (mpv, ui) -> gate.onSnapshot(mpv, ui.isLoadingPlan) }
        }
        runCurrent()
        advanceTimeBy(FIRST_FRAME_SETTLE_MILLIS)
        runCurrent()
        assertTrue(gate.ready.value)

        // Episode switch / quality change: the plan starts negotiating -> curtain re-arms immediately
        uiFlow.value = uiFlow.value.copy(isLoadingPlan = true)
        runCurrent()
        assertFalse(gate.ready.value)

        // Plan resolves and mpv enters LOADING -> still armed, even if an old videoWidth were reported
        mpvFlow.value = loading
        runCurrent()
        uiFlow.value = uiFlow.value.copy(isLoadingPlan = false)
        runCurrent()
        assertFalse(gate.ready.value)
        mpvFlow.value = playing.copy(videoWidth = 0, videoHeight = 0, isBuffering = true)
        runCurrent()
        assertFalse(gate.ready.value)

        // New stream is decoding -> reveal after the settle window only
        mpvFlow.value = playing
        runCurrent()
        advanceTimeBy(FIRST_FRAME_SETTLE_MILLIS - 1)
        runCurrent()
        assertFalse(gate.ready.value)
        advanceTimeBy(1)
        runCurrent()
        assertTrue(gate.ready.value)
        pipeline.cancel()
    }

    @Test
    fun `a newer snapshot cancels a pending reveal so stale playback cannot release the curtain early`() = runTest {
        val gate = FirstFrameCurtainGate()
        val mpvFlow = MutableStateFlow(playing)
        val uiFlow = MutableStateFlow(PlayerUiState(launch = launch, isLoadingPlan = false, osdVisible = false))
        val pipeline = backgroundScope.launch {
            combine(mpvFlow, uiFlow) { mpv, ui -> mpv to ui }
                .collectLatest { (mpv, ui) -> gate.onSnapshot(mpv, ui.isLoadingPlan) }
        }
        runCurrent()
        advanceTimeBy(FIRST_FRAME_SETTLE_MILLIS / 2)
        runCurrent()
        assertFalse(gate.ready.value)

        // Buffering kicks in half-way through the settle window: pending reveal is cancelled
        mpvFlow.value = playing.copy(isBuffering = true)
        runCurrent()
        advanceTimeBy(FIRST_FRAME_SETTLE_MILLIS * 4)
        runCurrent()
        assertFalse(gate.ready.value, "cancelled settle must not leak a delayed reveal")

        // Re-arm while a settle is pending (plan negotiation arrives mid-delay)
        mpvFlow.value = playing
        runCurrent()
        advanceTimeBy(FIRST_FRAME_SETTLE_MILLIS / 2)
        runCurrent()
        uiFlow.value = uiFlow.value.copy(isLoadingPlan = true)
        runCurrent()
        assertFalse(gate.ready.value)
        advanceTimeBy(FIRST_FRAME_SETTLE_MILLIS * 4)
        runCurrent()
        assertFalse(gate.ready.value)
        pipeline.cancel()
    }

    @Test
    fun `audio only playback without video dimensions uses the longer fallback window`() = runTest {
        val gate = FirstFrameCurtainGate()
        val audioOnly = mpv(PlayerPlaybackStatus.PLAYING, width = 0, height = 0)

        val settle = launch { gate.onSnapshot(audioOnly, isLoadingPlan = false) }
        advanceTimeBy(FIRST_FRAME_SETTLE_MILLIS + 1)
        runCurrent()
        assertFalse(gate.ready.value, "no video dimensions must not release the curtain on the video settle window")
        advanceTimeBy(AUDIO_ONLY_FALLBACK_MILLIS - FIRST_FRAME_SETTLE_MILLIS - 2)
        runCurrent()
        assertFalse(gate.ready.value)
        advanceTimeBy(1)
        runCurrent()
        assertTrue(gate.ready.value)
        settle.join()
    }

    @Test
    fun `gate decision table stays exhaustive for every transport status`() = runTest {
        // Re-arm always wins while a plan is being negotiated, regardless of mpv transport state
        for (status in PlayerPlaybackStatus.entries) {
            assertEquals(
                FIRST_FRAME_REARM,
                firstFrameSettleDelayMillis(mpv(status), isLoadingPlan = true),
                "status=$status must re-arm during plan negotiation",
            )
        }
        // Non-active statuses never reveal by themselves
        for (status in PlayerPlaybackStatus.entries) {
            val active = status == PlayerPlaybackStatus.PLAYING || status == PlayerPlaybackStatus.PAUSED
            val delay = firstFrameSettleDelayMillis(mpv(status), isLoadingPlan = false)
            if (active) {
                assertEquals(FIRST_FRAME_SETTLE_MILLIS, delay, "status=$status")
            } else {
                assertNull(delay, "status=$status must hold the latch")
            }
        }
        // Buffering always holds, even with known video dimensions
        assertNull(firstFrameSettleDelayMillis(playing.copy(isBuffering = true), isLoadingPlan = false))
        // Active playback without dimensions falls back to the audio-only window
        assertEquals(
            AUDIO_ONLY_FALLBACK_MILLIS,
            firstFrameSettleDelayMillis(playing.copy(videoWidth = 0, videoHeight = 0), isLoadingPlan = false),
        )
    }
}
