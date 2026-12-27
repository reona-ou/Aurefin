package dev.aurefin.feature.player

import dev.aurefin.core.player.PlayerEngineState
import dev.aurefin.core.player.PlayerPlaybackStatus
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Sentinel returned by [firstFrameSettleDelayMillis] when the blackout curtain must be re-armed. */
internal const val FIRST_FRAME_REARM: Long = -1L

/** Brief 2-frame settle so D3D11 presents the decoded frame before the curtain fades out. */
internal const val FIRST_FRAME_SETTLE_MILLIS: Long = 40L

/** Safety fallback for audio-only or atypical streams that never report video dimensions. */
internal const val AUDIO_ONLY_FALLBACK_MILLIS: Long = 450L

/**
 * Decides what the startup blackout curtain should do for the current playback snapshot:
 * - [FIRST_FRAME_REARM] when a new plan is being negotiated (item switch / quality change / retry);
 * - a positive settle delay once playback is active, non-buffering and ready to reveal;
 * - `null` while idle, loading, or still buffering, leaving the latch untouched so mid-playback
 *   rebuffering never blanks the video again.
 */
internal fun firstFrameSettleDelayMillis(mpv: PlayerEngineState, isLoadingPlan: Boolean): Long? {
    if (isLoadingPlan) return FIRST_FRAME_REARM
    val playbackActive = mpv.status == PlayerPlaybackStatus.PLAYING ||
        mpv.status == PlayerPlaybackStatus.PAUSED
    if (!playbackActive || mpv.isBuffering) return null
    return if (mpv.videoWidth > 0) FIRST_FRAME_SETTLE_MILLIS else AUDIO_ONLY_FALLBACK_MILLIS
}

/**
 * Session-scoped latch behind the startup blackout curtain. Lives on the player session controller
 * (not inside `PlayerOsdContent`) because the OSD overlay window unmounts its content whenever the
 * controls auto-hide; composable-local state would reset on every reopen and blank the video.
 *
 * Feed every `(mpv, ui)` snapshot through [onSnapshot] from a `collectLatest`, so an incoming
 * snapshot cancels any pending settle delay before the curtain is released.
 */
internal class FirstFrameCurtainGate {
    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready.asStateFlow()

    suspend fun onSnapshot(mpv: PlayerEngineState, isLoadingPlan: Boolean) {
        when (val settleMs = firstFrameSettleDelayMillis(mpv, isLoadingPlan)) {
            null -> Unit
            FIRST_FRAME_REARM -> _ready.value = false
            else -> {
                delay(settleMs)
                _ready.value = true
            }
        }
    }
}
