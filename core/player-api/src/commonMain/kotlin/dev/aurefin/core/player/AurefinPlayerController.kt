package dev.aurefin.core.player

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Platform-agnostic contract for Aurefin playback engines (Windows libmpv, Android Media3 / mpv-android).
 *
 * State is intentionally split across low-frequency [state], high-frequency [timeState],
 * and [trackState] so Compose leaf components can subscribe selectively without triggering
 * full-screen recompositions during playback.
 */
interface AurefinPlayerController {
    val state: StateFlow<PlayerEngineState>
    val timeState: StateFlow<PlayerTimeState>
    val trackState: StateFlow<PlayerTrackState>
    val statsState: StateFlow<PlayerStatsState>
    val events: SharedFlow<PlayerEvent>

    /**
     * Releases any platform video output surface (HWND on Desktop, Surface on Android)
     * when leaving the player screen without shutting down the controller instance itself.
     */
    fun detachSurface() = Unit

    fun loadMedia(options: MediaLoadOptions)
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
    fun setSubtitleDelay(seconds: Double) = Unit
    fun setSubtitleStyle(scale: Float, verticalPosition: Int, backgroundAlpha: Float) = Unit
    fun setAspectRatioMode(mode: VideoAspectMode) = Unit
    fun setHardwareDecodeMode(mode: HardwareDecodeMode)
    fun setHdrComputePeak(enabled: Boolean) = Unit
    fun setRenderQualityMode(mode: DesktopRenderQualityMode) = Unit
    fun setStatsObservingEnabled(enabled: Boolean) = Unit

    fun shutdown()
}

/**
 * Graceful fallback when no native playback engine is available or in unit tests.
 */
class StubPlayerController(
    unavailableReason: String = "未检测到可用播放引擎，当前运行于降级占位模式。",
) : AurefinPlayerController {
    private val _state = MutableStateFlow(
        PlayerEngineState(
            isReady = false,
            isNativeAvailable = false,
            status = PlayerPlaybackStatus.IDLE,
            backendName = "stub",
            unavailableReason = unavailableReason,
        ),
    )
    override val state: StateFlow<PlayerEngineState> = _state.asStateFlow()

    private val _timeState = MutableStateFlow(PlayerTimeState())
    override val timeState: StateFlow<PlayerTimeState> = _timeState.asStateFlow()

    private val _trackState = MutableStateFlow(PlayerTrackState())
    override val trackState: StateFlow<PlayerTrackState> = _trackState.asStateFlow()

    private val _statsState = MutableStateFlow(PlayerStatsState())
    override val statsState: StateFlow<PlayerStatsState> = _statsState.asStateFlow()

    private val _events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 16)
    override val events: SharedFlow<PlayerEvent> = _events.asSharedFlow()

    override fun loadMedia(options: MediaLoadOptions) {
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
    override fun setSubtitleDelay(seconds: Double) {
        _state.update { it.copy(subtitleDelaySeconds = seconds.coerceIn(-30.0, 30.0)) }
    }

    override fun setSubtitleStyle(scale: Float, verticalPosition: Int, backgroundAlpha: Float) {
        val style = SubtitleStyle(scale, verticalPosition, backgroundAlpha).normalized()
        _state.update { it.copy(subtitleStyle = style) }
    }

    override fun setAspectRatioMode(mode: VideoAspectMode) {
        _state.update { it.copy(aspectRatioMode = mode) }
    }

    override fun setHardwareDecodeMode(mode: HardwareDecodeMode) {
        _state.update { it.copy(configuredHwdec = mode, hardwareDecoder = mode.shortCode) }
    }

    override fun setHdrComputePeak(enabled: Boolean) {
        _state.update { it.copy(hdrComputePeakEnabled = enabled) }
    }

    override fun setRenderQualityMode(mode: DesktopRenderQualityMode) {
        _state.update { it.copy(renderQualityMode = mode) }
    }

    override fun shutdown() = Unit
}
