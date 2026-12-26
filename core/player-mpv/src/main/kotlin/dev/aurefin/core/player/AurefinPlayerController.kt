package dev.aurefin.core.player

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Contract for Aurefin's libmpv playback engine (vo=gpu-next + gpu-api=d3d11 + hwdec=d3d11va).
 *
 * State is intentionally split across low-frequency [state], high-frequency [timeState],
 * and [trackState] so Compose leaf components can subscribe selectively without triggering
 * full-screen recompositions during playback.
 */
interface AurefinPlayerController {
    val state: StateFlow<MpvPlayerState>
    val timeState: StateFlow<PlayerTimeState>
    val trackState: StateFlow<PlayerTrackState>
    val statsState: StateFlow<PlayerStatsState>
    val events: SharedFlow<PlayerEvent>

    fun attachWindow(hwnd: Long)
    fun detachWindow()

    fun loadMedia(options: MpvMediaLoadOptions)
    fun togglePlayPause()
    fun setPaused(paused: Boolean)
    fun stop()

    fun seekAbsolute(seconds: Double)
    fun seekRelative(deltaSeconds: Double)

    fun setVolume(volumePercent: Int)
    fun setMuted(muted: Boolean)
    fun toggleMute()
    fun setLoudnessBoost(enabled: Boolean)
    fun setSpeed(speed: Double)

    fun selectAudioTrack(trackId: Int)
    fun selectSubtitleTrack(trackId: Int?)
    fun addExternalSubtitle(source: ExternalSubtitleSource, select: Boolean = false)
    fun setHardwareDecodeMode(mode: MpvHardwareDecodeMode)

    fun shutdown()
}

/**
 * Graceful fallback when libmpv-2.dll is absent on the developer machine or in unit tests.
 */
class StubMpvPlayerController(
    unavailableReason: String = "未检测到 libmpv-2.dll，当前运行于降级占位模式。",
) : AurefinPlayerController {
    private val _state = MutableStateFlow(
        MpvPlayerState(
            isReady = false,
            isNativeAvailable = false,
            status = PlayerPlaybackStatus.IDLE,
            backendName = "stub",
            unavailableReason = unavailableReason,
        ),
    )
    override val state: StateFlow<MpvPlayerState> = _state.asStateFlow()

    private val _timeState = MutableStateFlow(PlayerTimeState())
    override val timeState: StateFlow<PlayerTimeState> = _timeState.asStateFlow()

    private val _trackState = MutableStateFlow(PlayerTrackState())
    override val trackState: StateFlow<PlayerTrackState> = _trackState.asStateFlow()

    private val _statsState = MutableStateFlow(PlayerStatsState())
    override val statsState: StateFlow<PlayerStatsState> = _statsState.asStateFlow()

    private val _events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 16)
    override val events: SharedFlow<PlayerEvent> = _events.asSharedFlow()

    override fun attachWindow(hwnd: Long) = Unit

    override fun detachWindow() = Unit

    override fun loadMedia(options: MpvMediaLoadOptions) {
        _timeState.value = PlayerTimeState(positionSeconds = options.startSeconds)
        _state.update {
            it.copy(
                status = PlayerPlaybackStatus.ERROR,
                errorMessage = it.unavailableReason,
            )
        }
    }

    override fun togglePlayPause() = Unit
    override fun setPaused(paused: Boolean) = Unit
    override fun stop() {
        _state.update { it.copy(status = PlayerPlaybackStatus.IDLE, isPlaying = false) }
        _timeState.value = PlayerTimeState()
    }

    override fun seekAbsolute(seconds: Double) {
        _timeState.update { it.copy(positionSeconds = seconds.coerceAtLeast(0.0)) }
    }

    override fun seekRelative(deltaSeconds: Double) {
        _timeState.update { it.copy(positionSeconds = (it.positionSeconds + deltaSeconds).coerceAtLeast(0.0)) }
    }

    override fun setVolume(volumePercent: Int) {
        _state.update { it.copy(volume = volumePercent.coerceIn(0, 200)) }
    }

    override fun setMuted(muted: Boolean) {
        _state.update { it.copy(isMuted = muted) }
    }

    override fun toggleMute() {
        _state.update { it.copy(isMuted = !it.isMuted) }
    }

    override fun setLoudnessBoost(enabled: Boolean) {
        _state.update { it.copy(loudnessBoostEnabled = enabled) }
    }

    override fun setSpeed(speed: Double) {
        _state.update { it.copy(speed = speed.coerceIn(0.25, 4.0)) }
    }

    override fun selectAudioTrack(trackId: Int) = Unit
    override fun selectSubtitleTrack(trackId: Int?) = Unit
    override fun addExternalSubtitle(source: ExternalSubtitleSource, select: Boolean) = Unit
    override fun setHardwareDecodeMode(mode: MpvHardwareDecodeMode) {
        _state.update { it.copy(configuredHwdec = mode, hardwareDecoder = mode.mpvValue) }
    }

    override fun shutdown() = Unit
}
