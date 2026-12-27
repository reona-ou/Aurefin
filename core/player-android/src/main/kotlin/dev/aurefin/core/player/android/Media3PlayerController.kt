package dev.aurefin.core.player.android

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import android.view.SurfaceView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import dev.aurefin.core.player.AurefinPlayerController
import dev.aurefin.core.player.ExternalSubtitleSource
import dev.aurefin.core.player.HardwareDecodeMode
import dev.aurefin.core.player.MediaLoadOptions
import dev.aurefin.core.player.PlayerEngineState
import dev.aurefin.core.player.PlayerEvent
import dev.aurefin.core.player.PlayerPlaybackStatus
import dev.aurefin.core.player.PlayerStatsState
import dev.aurefin.core.player.PlayerTimeState
import dev.aurefin.core.player.PlayerTrack
import dev.aurefin.core.player.PlayerTrackState
import dev.aurefin.core.player.PlayerTrackType
import dev.aurefin.core.player.SubtitleStyle
import dev.aurefin.core.player.VideoAspectMode
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import okhttp3.OkHttpClient
import kotlin.math.abs

/**
 * Android Media3 (ExoPlayer) implementation of [AurefinPlayerController].
 *
 * Designed for Android TV (default) and tablets:
 * - Binds directly to a [SurfaceView] (zero CPU frame copy).
 * - Applies `Surface.setFrameRate` when video frame rate is known.
 * - Supports HTTP headers, external subtitles, audio/subtitle track switching, speed, volume,
 *   and [VideoAspectMode] layout scaling.
 */
class Media3PlayerController(
    private val appContext: Context,
    private val httpClient: OkHttpClient = OkHttpClient(),
) : AurefinPlayerController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val _state = MutableStateFlow(
        PlayerEngineState(
            isReady = true,
            isNativeAvailable = true,
            status = PlayerPlaybackStatus.IDLE,
            backendName = "media3-exoplayer",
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

    @Volatile
    private var exoPlayer: ExoPlayer? = null

    @Volatile
    private var attachedSurfaceView: SurfaceView? = null

    private var trackMappings = mutableMapOf<Int, Pair<androidx.media3.common.TrackGroup, Int>>()
    private var lastReportedFps: Float = 0f
    private var currentHeaders: Map<String, String> = emptyMap()
    @Volatile
    private var pendingMediaMetadata: MediaMetadata = MediaMetadata.EMPTY

    fun setPendingMediaMetadata(metadata: MediaMetadata) {
        pendingMediaMetadata = metadata
    }

    private val positionTicker = object : Runnable {
        override fun run() {
            val player = exoPlayer ?: return
            if (player.playbackState == Player.STATE_READY || player.playbackState == Player.STATE_BUFFERING) {
                val posSec = (player.currentPosition.coerceAtLeast(0L)) / 1000.0
                val durSec = if (player.duration == C.TIME_UNSET) 0.0 else (player.duration.coerceAtLeast(0L)) / 1000.0
                val bufSec = ((player.bufferedPosition - player.currentPosition).coerceAtLeast(0L)) / 1000.0
                _timeState.value = PlayerTimeState(
                    positionSeconds = posSec,
                    durationSeconds = durSec,
                    bufferedSeconds = bufSec,
                )
            }
            mainHandler.postDelayed(this, 250L)
        }
    }

    internal fun underlyingPlayer(): ExoPlayer? = exoPlayer

    fun attachSurfaceView(surfaceView: SurfaceView) {
        onMain {
            attachedSurfaceView = surfaceView
            val player = ensurePlayer()
            player.setVideoSurfaceView(surfaceView)
            applyAspectModeToSurface(surfaceView, _state.value.aspectRatioMode, _state.value.videoWidth, _state.value.videoHeight)
        }
    }

    override fun detachSurface() {
        onMain {
            val sv = attachedSurfaceView
            attachedSurfaceView = null
            if (sv != null) {
                exoPlayer?.clearVideoSurfaceView(sv)
            }
        }
    }

    override fun loadMedia(options: MediaLoadOptions) {
        onMain {
            currentHeaders = options.httpHeaders
            val player = ensurePlayer()
            val dataSourceFactory = OkHttpDataSource.Factory(httpClient)
                .setDefaultRequestProperties(options.httpHeaders)
            val mediaSourceFactory = DefaultMediaSourceFactory(appContext)
                .setDataSourceFactory(dataSourceFactory)

            val subtitleConfigs = options.externalSubtitles.map { sub ->
                MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                    .setMimeType(guessSubtitleMime(sub.url))
                    .setLanguage(sub.language)
                    .setLabel(sub.title)
                    .setSelectionFlags(if (sub.isDefault) C.SELECTION_FLAG_DEFAULT else 0)
                    .build()
            }

            val mediaItem = MediaItem.Builder()
                .setUri(options.url)
                .setMediaMetadata(pendingMediaMetadata)
                .setSubtitleConfigurations(subtitleConfigs)
                .build()

            player.setMediaSource(mediaSourceFactory.createMediaSource(mediaItem), (options.startSeconds * 1000.0).toLong().coerceAtLeast(0L))
            player.prepare()
            player.playWhenReady = true
            _state.update {
                it.copy(
                    status = PlayerPlaybackStatus.LOADING,
                    isBuffering = true,
                    errorMessage = null,
                )
            }
        }
    }

    override fun togglePlayPause() {
        onMain {
            val player = exoPlayer ?: return@onMain
            player.playWhenReady = !player.playWhenReady
        }
    }

    override fun setPaused(paused: Boolean) {
        onMain {
            exoPlayer?.playWhenReady = !paused
        }
    }

    override fun stop() {
        onMain {
            mainHandler.removeCallbacks(positionTicker)
            exoPlayer?.stop()
            _state.update { it.copy(status = PlayerPlaybackStatus.IDLE, isPlaying = false, isBuffering = false) }
            _timeState.value = PlayerTimeState()
        }
    }

    override fun seekAbsolute(seconds: Double) {
        onMain {
            val targetMs = (seconds.coerceAtLeast(0.0) * 1000.0).toLong()
            exoPlayer?.seekTo(targetMs)
            _timeState.update { it.copy(positionSeconds = seconds.coerceAtLeast(0.0)) }
        }
    }

    override fun seekRelative(deltaSeconds: Double) {
        onMain {
            val player = exoPlayer ?: return@onMain
            val nextMs = (player.currentPosition + (deltaSeconds * 1000.0).toLong()).coerceAtLeast(0L)
            player.seekTo(nextMs)
            _timeState.update { it.copy(positionSeconds = nextMs / 1000.0) }
        }
    }

    override fun setVolume(volumePercent: Int) {
        val clamped = volumePercent.coerceIn(0, 200)
        onMain {
            exoPlayer?.volume = (clamped / 100f).coerceIn(0f, 1f)
        }
        _state.update { it.copy(volume = clamped) }
    }

    override fun setMuted(muted: Boolean) {
        onMain {
            exoPlayer?.volume = if (muted) 0f else (_state.value.volume / 100f).coerceIn(0f, 1f)
        }
        _state.update { it.copy(isMuted = muted) }
    }

    override fun toggleMute() {
        setMuted(!_state.value.isMuted)
    }

    override fun setLoudnessBoost(enabled: Boolean) {
        _state.update { it.copy(loudnessBoostEnabled = enabled) }
    }

    override fun setSpeed(speed: Double) {
        val clamped = speed.coerceIn(0.25, 4.0)
        onMain {
            exoPlayer?.setPlaybackSpeed(clamped.toFloat())
        }
        _state.update { it.copy(speed = clamped) }
    }

    override fun selectAudioTrack(trackId: Int) {
        onMain {
            val player = exoPlayer ?: return@onMain
            val target = trackMappings[trackId] ?: return@onMain
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setOverrideForType(TrackSelectionOverride(target.first, target.second))
                .build()
        }
    }

    override fun selectSubtitleTrack(trackId: Int?) {
        onMain {
            val player = exoPlayer ?: return@onMain
            val builder = player.trackSelectionParameters.buildUpon()
            if (trackId == null) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            } else {
                val target = trackMappings[trackId] ?: return@onMain
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                builder.setOverrideForType(TrackSelectionOverride(target.first, target.second))
            }
            player.trackSelectionParameters = builder.build()
        }
    }

    override fun addExternalSubtitle(source: ExternalSubtitleSource, select: Boolean) {
        // Reloading with merged subtitle config is deferred to Stage 4 Batch 3 SAF integration.
    }

    override fun setSubtitleDelay(seconds: Double) {
        _state.update { it.copy(subtitleDelaySeconds = seconds.coerceIn(-30.0, 30.0)) }
    }

    override fun setSubtitleStyle(scale: Float, verticalPosition: Int, backgroundAlpha: Float) {
        _state.update { it.copy(subtitleStyle = SubtitleStyle(scale, verticalPosition, backgroundAlpha).normalized()) }
    }

    override fun setAspectRatioMode(mode: VideoAspectMode) {
        _state.update { it.copy(aspectRatioMode = mode) }
        onMain {
            attachedSurfaceView?.let { sv ->
                applyAspectModeToSurface(sv, mode, _state.value.videoWidth, _state.value.videoHeight)
            }
        }
    }

    override fun setHardwareDecodeMode(mode: HardwareDecodeMode) {
        _state.update { it.copy(configuredHwdec = mode, hardwareDecoder = "mediacodec") }
    }

    override fun shutdown() {
        onMain {
            mainHandler.removeCallbacks(positionTicker)
            attachedSurfaceView = null
            exoPlayer?.release()
            exoPlayer = null
        }
    }

    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val player = ExoPlayer.Builder(appContext).build()
        player.addListener(
            object : Player.Listener {
                override fun onPlaybackStateChanged(playbackState: Int) {
                    val status = when (playbackState) {
                        Player.STATE_IDLE -> PlayerPlaybackStatus.IDLE
                        Player.STATE_BUFFERING -> PlayerPlaybackStatus.BUFFERING
                        Player.STATE_READY -> if (player.isPlaying) PlayerPlaybackStatus.PLAYING else PlayerPlaybackStatus.PAUSED
                        Player.STATE_ENDED -> PlayerPlaybackStatus.ENDED
                        else -> PlayerPlaybackStatus.IDLE
                    }
                    _state.update {
                        it.copy(
                            status = status,
                            isPlaying = player.isPlaying,
                            isBuffering = playbackState == Player.STATE_BUFFERING,
                        )
                    }
                    if (playbackState == Player.STATE_READY) {
                        _events.tryEmit(PlayerEvent.FileLoaded)
                    } else if (playbackState == Player.STATE_ENDED) {
                        _events.tryEmit(PlayerEvent.EndFile("eof"))
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _state.update {
                        it.copy(
                            isPlaying = isPlaying,
                            status = if (isPlaying) PlayerPlaybackStatus.PLAYING else PlayerPlaybackStatus.PAUSED,
                        )
                    }
                }

                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    val fps = player.videoFormat?.frameRate ?: 0f
                    _state.update {
                        it.copy(
                            videoWidth = videoSize.width,
                            videoHeight = videoSize.height,
                            fps = if (fps > 0f) fps.toDouble() else it.fps,
                            videoCodec = player.videoFormat?.sampleMimeType ?: it.videoCodec,
                        )
                    }
                    _statsState.update {
                        it.copy(
                            videoWidth = videoSize.width,
                            videoHeight = videoSize.height,
                            videoCodec = player.videoFormat?.sampleMimeType,
                            containerFps = if (fps > 0f) fps.toDouble() else it.containerFps,
                            hwdecCurrent = "mediacodec",
                        )
                    }
                    attachedSurfaceView?.let { sv ->
                        applyAspectModeToSurface(sv, _state.value.aspectRatioMode, videoSize.width, videoSize.height)
                        if (fps > 0f && abs(fps - lastReportedFps) > 0.05f) {
                            lastReportedFps = fps
                            runCatching {
                                sv.holder.surface?.setFrameRate(fps, Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE)
                            }
                        }
                    }
                    _events.tryEmit(PlayerEvent.VideoReconfig)
                }

                override fun onTracksChanged(tracks: Tracks) {
                    val audio = mutableListOf<PlayerTrack>()
                    val subs = mutableListOf<PlayerTrack>()
                    var activeAudio: Int? = null
                    var activeSub: Int? = null
                    var nextId = 1
                    trackMappings.clear()
                    for (group in tracks.groups) {
                        val trackGroup = group.mediaTrackGroup
                        for (i in 0 until group.length) {
                            val fmt = group.getTrackFormat(i)
                            val id = nextId++
                            trackMappings[id] = trackGroup to i
                            val selected = group.isTrackSelected(i)
                            when (group.type) {
                                C.TRACK_TYPE_AUDIO -> {
                                    if (selected) activeAudio = id
                                    val audioTitle = fmt.label?.takeIf { it.isNotBlank() } ?: buildList {
                                        fmt.language?.takeIf { it.isNotBlank() && it != "und" }?.let { add(it.uppercase()) }
                                        fmt.sampleMimeType?.substringAfter('/')?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
                                        if (fmt.channelCount > 0) add("${fmt.channelCount}ch")
                                    }.joinToString(" · ").ifBlank { "音轨 ${audio.size + 1}" }
                                    audio.add(
                                        PlayerTrack(
                                            id = id,
                                            type = PlayerTrackType.AUDIO,
                                            title = audioTitle,
                                            language = fmt.language,
                                            codec = fmt.sampleMimeType,
                                            channels = fmt.channelCount.takeIf { it > 0 },
                                            isDefault = (fmt.selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0,
                                            isSelected = selected,
                                        ),
                                    )
                                }
                                C.TRACK_TYPE_TEXT -> {
                                    if (selected) activeSub = id
                                    subs.add(
                                        PlayerTrack(
                                            id = id,
                                            type = PlayerTrackType.SUBTITLE,
                                            title = fmt.label ?: fmt.language?.uppercase() ?: "字幕 $id",
                                            language = fmt.language,
                                            codec = fmt.sampleMimeType,
                                            isDefault = (fmt.selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0,
                                            isForced = (fmt.selectionFlags and C.SELECTION_FLAG_FORCED) != 0,
                                            isSelected = selected,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                    _trackState.value = PlayerTrackState(
                        audioTracks = audio.toImmutableList(),
                        subtitleTracks = subs.toImmutableList(),
                        activeAudioId = activeAudio,
                        activeSubtitleId = activeSub,
                    )
                }

                override fun onPlayerError(error: PlaybackException) {
                    val msg = error.localizedMessage ?: "Media3 播放出错 (${error.errorCodeName})"
                    _state.update { it.copy(status = PlayerPlaybackStatus.ERROR, errorMessage = msg, isBuffering = false) }
                    _events.tryEmit(PlayerEvent.Error(msg))
                }
            },
        )
        exoPlayer = player
        mainHandler.removeCallbacks(positionTicker)
        mainHandler.post(positionTicker)
        return player
    }

    private fun applyAspectModeToSurface(
        surfaceView: SurfaceView,
        mode: VideoAspectMode,
        videoWidth: Int,
        videoHeight: Int,
    ) {
        if (surfaceView.width <= 0 || surfaceView.height <= 0 || videoWidth <= 0 || videoHeight <= 0) return
        val viewAspect = surfaceView.width.toFloat() / surfaceView.height.toFloat()
        val targetAspect = when (mode) {
            VideoAspectMode.RATIO_16_9 -> 16f / 9f
            VideoAspectMode.RATIO_4_3 -> 4f / 3f
            VideoAspectMode.RATIO_21_9 -> 21f / 9f
            else -> videoWidth.toFloat() / videoHeight.toFloat()
        }
        when (mode) {
            VideoAspectMode.STRETCH -> {
                surfaceView.scaleX = 1f
                surfaceView.scaleY = 1f
            }
            VideoAspectMode.FILL -> {
                if (targetAspect > viewAspect) {
                    surfaceView.scaleX = targetAspect / viewAspect
                    surfaceView.scaleY = 1f
                } else {
                    surfaceView.scaleX = 1f
                    surfaceView.scaleY = viewAspect / targetAspect
                }
            }
            else -> {
                if (targetAspect > viewAspect) {
                    surfaceView.scaleX = 1f
                    surfaceView.scaleY = viewAspect / targetAspect
                } else {
                    surfaceView.scaleX = targetAspect / viewAspect
                    surfaceView.scaleY = 1f
                }
            }
        }
    }

    private fun guessSubtitleMime(url: String): String = when {
        url.contains(".ass", ignoreCase = true) || url.contains(".ssa", ignoreCase = true) -> MimeTypes.TEXT_SSA
        url.contains(".vtt", ignoreCase = true) -> MimeTypes.TEXT_VTT
        else -> MimeTypes.APPLICATION_SUBRIP
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
