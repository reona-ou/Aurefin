package dev.aurefin.core.player

import com.sun.jna.Pointer
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Production libmpv controller backed by JNA, direct HWND (`wid`) rendering,
 * D3D11/gpu-next + d3d11va hardware decoding, and a dedicated blocking event loop thread.
 *
 * Lifecycle design:
 * - Zero GPU/thread footprint while browsing Home/Library/Detail; the native mpv handle is
 *   created only when a valid AWT Canvas HWND is attached via [attachWindow] and cleanly
 *   destroyed on [detachWindow] or [shutdown].
 */
class LibMpvPlayerController(
    private val mpv: LibMpvLibrary,
    private val resolvedLibraryPath: String,
    private val demuxerMaxBytesMiB: Int = DEFAULT_DEMUXER_MAX_BYTES_MIB,
    private val demuxerMaxBackBytesMiB: Int = DEFAULT_DEMUXER_MAX_BACK_BYTES_MIB,
    private val initialLoadRetryDelayMs: Long = DEFAULT_INITIAL_LOAD_RETRY_DELAY_MS,
) : DesktopHwndPlayerController {

    private val lock = Any()
    private val isShutdown = AtomicBoolean(false)
    private val debugLogging: Boolean =
        System.getProperty("aurefin.debug.perf") == "true" ||
            System.getProperty("aurefin.debug.mpv") == "true"
    private val destroyExecutor = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Aurefin-mpv-destroy").apply { isDaemon = true }
    }

    @Volatile
    private var ctx: Pointer? = null

    private var lastTimePosEmitNs: Long = 0L
    private var lastEmittedPosSec: Double = -1.0
    private var lastCacheEmitNs: Long = 0L
    private var lastEmittedCacheSec: Double = -1.0
    private var lastFpsEmitNs: Long = 0L
    private var lastStateFps: Double = 0.0
    private var lastVideoBitrateEmitNs: Long = 0L
    private var lastAudioBitrateEmitNs: Long = 0L

    @Volatile
    private var attachedHwnd: Long = 0L

    @Volatile
    private var eventThread: Thread? = null

    @Volatile
    private var pendingLoad: MediaLoadOptions? = null

    private var lastLoadOptions: MediaLoadOptions? = null
    private var currentLoadFileLoaded: Boolean = false
    private var autoRetryUsedForCurrentLoad: Boolean = false
    private var loadGeneration: Long = 0L
    private val recentErrorLogs = ArrayDeque<String>(MAX_RECENT_ERROR_LOGS)

    @Volatile
    private var pendingExternalSubs: List<ExternalSubtitleSource> = emptyList()

    @Volatile
    private var preferredAudioOrder: Int? = null

    @Volatile
    private var preferredSubOrder: Int? = null

    @Volatile
    private var disableSubtitlesOnLoad: Boolean = false

    @Volatile
    private var desiredVolume: Int = 100
    @Volatile
    private var desiredMuted: Boolean = false
    @Volatile
    private var desiredLoudnessBoost: Boolean = false
    @Volatile
    private var desiredSpeed: Double = 1.0
    @Volatile
    private var desiredSubtitleDelaySeconds: Double = 0.0
    @Volatile
    private var desiredSubtitleStyle: SubtitleStyle = SubtitleStyle.STANDARD
    @Volatile
    private var desiredAspectRatioMode: VideoAspectMode = VideoAspectMode.FIT
    @Volatile
    private var desiredHwdec: HardwareDecodeMode = HardwareDecodeMode.HARDWARE_DIRECT
    @Volatile
    private var desiredHdrComputePeak: Boolean = false
    @Volatile
    private var desiredRenderQualityMode: DesktopRenderQualityMode = DesktopRenderQualityMode.FAST
    @Volatile
    private var statsObservingEnabled: Boolean = false

    private data class AssOverlayPayload(
        val assData: String,
        val resX: Int,
        val resY: Int,
        val zOrder: Int,
    )

    private val lastAssOverlays = HashMap<Int, AssOverlayPayload>()

    private val _state = MutableStateFlow(
        PlayerEngineState(
            isReady = false,
            isNativeAvailable = true,
            status = PlayerPlaybackStatus.IDLE,
            loudnessBoostEnabled = desiredLoudnessBoost,
            hardwareDecoder = desiredHwdec.toMpvHwdecValue(),
            configuredHwdec = desiredHwdec,
            hdrComputePeakEnabled = desiredHdrComputePeak,
            renderQualityMode = desiredRenderQualityMode,
            backendName = "libmpv (gpu-next / d3d11)",
            libraryPath = resolvedLibraryPath,
        ),
    )
    override val state: StateFlow<PlayerEngineState> = _state.asStateFlow()

    private val _timeState = MutableStateFlow(PlayerTimeState())
    override val timeState: StateFlow<PlayerTimeState> = _timeState.asStateFlow()

    private val _trackState = MutableStateFlow(PlayerTrackState())
    override val trackState: StateFlow<PlayerTrackState> = _trackState.asStateFlow()

    private val _statsState = MutableStateFlow(PlayerStatsState(hwdecCurrent = desiredHwdec.toMpvHwdecValue()))
    override val statsState: StateFlow<PlayerStatsState> = _statsState.asStateFlow()

    private val _events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 32)
    override val events: SharedFlow<PlayerEvent> = _events.asSharedFlow()

    override fun attachWindow(hwnd: Long) {
        if (hwnd == 0L || isShutdown.get()) return
        val mediaToLoad: MediaLoadOptions?
        synchronized(lock) {
            if (isShutdown.get()) return
            if (ctx != null && attachedHwnd == hwnd) {
                return
            }
            if (ctx != null) {
                detachContextAsyncLocked()
            }
            attachedHwnd = hwnd
            val created = initializeContextLocked(hwnd = hwnd)
            if (!created) return
            _state.update { it.copy(backendName = "libmpv (gpu-next / d3d11)") }
            mediaToLoad = pendingLoad
            pendingLoad = null
        }
        if (mediaToLoad != null) {
            loadMedia(mediaToLoad)
        }
    }

    override fun detachSurface() = detachWindow()

    override fun detachWindow() {
        synchronized(lock) {
            loadGeneration++
            pendingLoad = null
            lastLoadOptions = null
            currentLoadFileLoaded = false
            autoRetryUsedForCurrentLoad = false
            recentErrorLogs.clear()
            pendingExternalSubs = emptyList()
            lastAssOverlays.clear()
            attachedHwnd = 0L
            detachContextAsyncLocked()
        }
        _timeState.value = PlayerTimeState()
        _trackState.value = PlayerTrackState()
        _statsState.value = PlayerStatsState(hwdecCurrent = desiredHwdec.toMpvHwdecValue())
        _state.update {
            it.copy(
                isReady = false,
                status = PlayerPlaybackStatus.IDLE,
                isPlaying = false,
                isBuffering = false,
                videoCodec = null,
                videoWidth = 0,
                videoHeight = 0,
                fps = 0.0,
                errorMessage = null,
            )
        }
    }

    override fun loadMedia(options: MediaLoadOptions) {
        synchronized(lock) {
            loadMediaLocked(options, isAutoRetry = false)
        }
    }

    private fun loadMediaLocked(options: MediaLoadOptions, isAutoRetry: Boolean) {
        if (!isAutoRetry) {
            loadGeneration++
            lastLoadOptions = options
            currentLoadFileLoaded = false
            autoRetryUsedForCurrentLoad = false
            recentErrorLogs.clear()
        }

        val handle = ctx
        if (handle == null) {
            if (!isAutoRetry) { pendingLoad = options }
            _state.update {
                it.copy(
                    status = PlayerPlaybackStatus.LOADING,
                    isBuffering = true,
                    errorMessage = null,
                )
            }
            return
        }

        pendingExternalSubs = options.externalSubtitles
        preferredAudioOrder = options.preferredAudioTrackOrder
        preferredSubOrder = options.preferredSubtitleTrackOrder
        disableSubtitlesOnLoad = options.disableSubtitles

        if (options.httpHeaders.isNotEmpty()) {
            // Use libmpv's %<byteLen>%<entry> string-list syntax so commas inside Jellyfin's
            // Authorization header do not split the header into malformed entries.
            val formattedHeaders = options.httpHeaders.entries.joinToString(",") { (k, v) ->
                val entry = "$k: $v"
                val byteLen = entry.toByteArray(Charsets.UTF_8).size
                "%$byteLen%$entry"
            }
            mpv.mpv_set_property_string(handle, "http-header-fields", formattedHeaders)
        } else {
            mpv.mpv_set_property_string(handle, "http-header-fields", "")
        }

        val startProp = if (options.startSeconds > 1.0) {
            String.format(Locale.US, "%.3f", options.startSeconds)
        } else {
            "none"
        }
        mpv.mpv_set_property_string(handle, "start", startProp)
        mpv.mpv_set_property_string(handle, "pause", "no")

        _timeState.value = PlayerTimeState(positionSeconds = options.startSeconds.coerceAtLeast(0.0))
        _trackState.value = PlayerTrackState()
        if (!isAutoRetry) {
            resetThrottleState()
            _statsState.value = PlayerStatsState(hwdecCurrent = desiredHwdec.toMpvHwdecValue())
        }
        _state.update {
            it.copy(
                status = PlayerPlaybackStatus.LOADING,
                isBuffering = true,
                errorMessage = null,
            )
        }

        val rc = mpv.mpv_command_async(handle, 0L, arrayOf("loadfile", options.url, "replace", null))
        if (rc < 0) {
            val msg = "libmpv loadfile 失败: ${mpv.mpv_error_string(rc)}"
            _state.update {
                it.copy(
                    status = PlayerPlaybackStatus.ERROR,
                    isBuffering = false,
                    errorMessage = msg,
                )
            }
            _events.tryEmit(PlayerEvent.Error(msg))
        }
    }

    override fun togglePlayPause() {
        synchronized(lock) {
            val handle = ctx ?: return
            mpv.mpv_command_async(handle, 0L, arrayOf("cycle", "pause", null))
        }
    }

    override fun setPaused(paused: Boolean) {
        synchronized(lock) {
            val handle = ctx ?: return
            mpv.mpv_set_property_string(handle, "pause", if (paused) "yes" else "no")
        }
    }

    override fun stop() {
        synchronized(lock) {
            loadGeneration++
            pendingLoad = null
            lastLoadOptions = null
            currentLoadFileLoaded = false
            autoRetryUsedForCurrentLoad = false
            recentErrorLogs.clear()
            pendingExternalSubs = emptyList()
            val handle = ctx ?: return
            mpv.mpv_command_async(handle, 0L, arrayOf("stop", null))
        }
        _timeState.value = PlayerTimeState()
        _state.update {
            it.copy(
                status = PlayerPlaybackStatus.IDLE,
                isPlaying = false,
                isBuffering = false,
            )
        }
    }

    override fun seekAbsolute(seconds: Double) {
        val clamped = seconds.coerceAtLeast(0.0)
        synchronized(lock) {
            val handle = ctx ?: return
            mpv.mpv_command_async(
                handle,
                0L,
                arrayOf("seek", String.format(Locale.US, "%.3f", clamped), "absolute+exact", null),
            )
        }
        _timeState.update { it.copy(positionSeconds = clamped) }
    }

    override fun seekRelative(deltaSeconds: Double) {
        synchronized(lock) {
            val handle = ctx ?: return
            mpv.mpv_command_async(
                handle,
                0L,
                arrayOf("seek", String.format(Locale.US, "%.3f", deltaSeconds), "relative", null),
            )
        }
    }

    override fun setVolume(volumePercent: Int) {
        val clamped = volumePercent.coerceIn(0, 200)
        desiredVolume = clamped
        synchronized(lock) {
            val handle = ctx
            if (handle != null) {
                mpv.mpv_set_property_string(handle, "volume", clamped.toString())
            }
        }
        _state.update { it.copy(volume = clamped) }
    }

    override fun setMuted(muted: Boolean) {
        desiredMuted = muted
        synchronized(lock) {
            val handle = ctx
            if (handle != null) {
                mpv.mpv_set_property_string(handle, "mute", if (muted) "yes" else "no")
            }
        }
        _state.update { it.copy(isMuted = muted) }
    }

    override fun toggleMute() {
        setMuted(!_state.value.isMuted)
    }

    override fun setLoudnessBoost(enabled: Boolean) {
        desiredLoudnessBoost = enabled
        synchronized(lock) {
            val handle = ctx
            if (handle != null) {
                mpv.mpv_set_property_string(handle, "af", if (enabled) LOUDNESS_BOOST_FILTER else "")
            }
        }
        _state.update { it.copy(loudnessBoostEnabled = enabled) }
    }

    override fun setSpeed(speed: Double) {
        val clamped = speed.coerceIn(0.25, 4.0)
        desiredSpeed = clamped
        synchronized(lock) {
            val handle = ctx
            if (handle != null) {
                mpv.mpv_set_property_string(handle, "speed", String.format(Locale.US, "%.2f", clamped))
            }
        }
        _state.update { it.copy(speed = clamped) }
    }

    override fun selectAudioTrack(trackId: Int) {
        synchronized(lock) {
            val handle = ctx ?: return
            mpv.mpv_set_property_string(handle, "aid", trackId.toString())
        }
    }

    override fun selectSubtitleTrack(trackId: Int?) {
        synchronized(lock) {
            val handle = ctx ?: return
            val value = trackId?.toString() ?: "no"
            mpv.mpv_set_property_string(handle, "sid", value)
        }
    }

    override fun addExternalSubtitle(source: ExternalSubtitleSource, select: Boolean) {
        synchronized(lock) {
            val handle = ctx ?: return
            val flags = if (select) "select" else "auto"
            val args = arrayOf(
                "sub-add",
                source.url,
                flags,
                source.title,
                source.language.orEmpty(),
                null,
            )
            mpv.mpv_command_async(handle, 0L, args)
        }
    }

    override fun setSubtitleDelay(seconds: Double) {
        val clamped = (seconds.coerceIn(-30.0, 30.0) * 10.0).roundToInt() / 10.0
        desiredSubtitleDelaySeconds = clamped
        synchronized(lock) {
            val handle = ctx
            if (handle != null) {
                mpv.mpv_set_property_string(handle, "sub-delay", String.format(Locale.US, "%.2f", clamped))
            }
        }
        _state.update { it.copy(subtitleDelaySeconds = clamped) }
    }

    override fun setSubtitleStyle(scale: Float, verticalPosition: Int, backgroundAlpha: Float) {
        val style = SubtitleStyle(scale, verticalPosition, backgroundAlpha).normalized()
        desiredSubtitleStyle = style
        synchronized(lock) {
            val handle = ctx
            if (handle != null) {
                mpv.mpv_set_property_string(handle, "sub-scale", String.format(Locale.US, "%.2f", style.scale))
                mpv.mpv_set_property_string(handle, "sub-pos", style.verticalPosition.toString())
                mpv.mpv_set_property_string(handle, "sub-back-color", style.toMpvBackColor())
            }
        }
        _state.update { it.copy(subtitleStyle = style) }
    }

    override fun setAspectRatioMode(mode: VideoAspectMode) {
        desiredAspectRatioMode = mode
        synchronized(lock) {
            val handle = ctx
            if (handle != null) {
                mpv.mpv_set_property_string(handle, "keepaspect", if (mode.mpvKeepAspect) "yes" else "no")
                mpv.mpv_set_property_string(handle, "video-aspect-override", mode.mpvAspectOverride)
                mpv.mpv_set_property_string(handle, "panscan", String.format(Locale.US, "%.2f", mode.mpvPanscan))
            }
        }
        _state.update { it.copy(aspectRatioMode = mode) }
    }

    override fun setHardwareDecodeMode(mode: HardwareDecodeMode) {
        desiredHwdec = mode
        synchronized(lock) {
            val handle = ctx
            if (handle != null) {
                mpv.mpv_set_property_string(handle, "hwdec", mode.toMpvHwdecValue())
            }
        }
        _state.update { it.copy(configuredHwdec = mode) }
    }

    override fun setHdrComputePeak(enabled: Boolean) {
        desiredHdrComputePeak = enabled
        synchronized(lock) {
            val handle = ctx
            if (handle != null) {
                mpv.mpv_set_property_string(handle, "hdr-compute-peak", hdrComputePeakOptionValue(enabled))
            }
        }
        _state.update { it.copy(hdrComputePeakEnabled = enabled) }
    }

    override fun setRenderQualityMode(mode: DesktopRenderQualityMode) {
        desiredRenderQualityMode = mode
        synchronized(lock) {
            val handle = ctx
            if (handle != null) {
                applyRenderQualityOptions(handle, mode, asInitOption = false)
            }
        }
        _state.update { it.copy(renderQualityMode = mode) }
    }

    override fun shutdown() {
        if (!isShutdown.compareAndSet(false, true)) return
        synchronized(lock) {
            loadGeneration++
            pendingLoad = null
            lastLoadOptions = null
            currentLoadFileLoaded = false
            autoRetryUsedForCurrentLoad = false
            recentErrorLogs.clear()
            pendingExternalSubs = emptyList()
            lastAssOverlays.clear()
            detachContextAsyncLocked()
        }
        destroyExecutor.shutdown()
        runCatching { destroyExecutor.awaitTermination(350, TimeUnit.MILLISECONDS) }
    }

    private fun initializeContextLocked(hwnd: Long): Boolean {
        val handle = mpv.mpv_create()
        if (handle == null) {
            _state.update {
                it.copy(
                    isReady = false,
                    status = PlayerPlaybackStatus.ERROR,
                    errorMessage = "mpv_create() 返回空句柄。",
                )
            }
            return false
        }

        // Core Aurefin direct HWND rendering pipeline (zero-copy D3D11VA -> D3D11 gpu-next -> HDR10 passthrough)
        setOption(handle, "wid", hwnd.toString())
        setOption(handle, "vo", "gpu-next")
        setOption(handle, "gpu-api", "d3d11")
        setOption(handle, "gpu-context", "d3d11")
        setOption(handle, "d3d11-flip", "yes")
        setOption(handle, "d3d11-output-csp", "auto")
        setOption(handle, "hwdec", desiredHwdec.toMpvHwdecValue())
        setOption(handle, "hwdec-codecs", "all")
        // Keep full 10-bit SDR/HDR fidelity while halving libplacebo FBO VRAM (rgb10_a2 vs rgba16f),
        // with triple-buffered swapchain and 4 extra decoder surfaces for smooth 4K 60fps HDR10 pacing.
        setOption(handle, "fbo-format", "rgb10_a2")
        setOption(handle, "swapchain-depth", "3")
        setOption(handle, "target-colorspace-hint", "yes")
        setOption(handle, "hwdec-extra-frames", "4")
        setOption(handle, "vd-lavc-dr", "yes")

        val shaderCacheDir = resolveShaderCacheDirectory()
        if (shaderCacheDir != null) {
            setOption(handle, "gpu-shader-cache", "yes")
            setOption(handle, "gpu-shader-cache-dir", shaderCacheDir)
        } else {
            setOption(handle, "gpu-shader-cache", "no")
        }
        setOption(handle, "icc-cache", "no")

        // Apply render quality preset (default FAST) and HDR peak computation toggle (default off)
        if (desiredRenderQualityMode == DesktopRenderQualityMode.FAST) {
            setOption(handle, "profile", "fast")
        }
        applyRenderQualityOptions(handle, desiredRenderQualityMode, asInitOption = true)
        setOption(handle, "hdr-compute-peak", hdrComputePeakOptionValue(desiredHdrComputePeak))
        setOption(handle, "keep-open", "yes")

        // Disable mpv built-in Lua scripts & OSD/input:
        // 1. Aurefin's transparent M3E OSD owns all UI/keys.
        // 2. Prevents libmpv's embedded LuaJIT from raising Windows SEH 0xe24c4a02 on Windows ARM64
        //    which HotSpot VEH treats as a fatal native exception on OpenJDK 25 aarch64.
        setOption(handle, "config", "no")
        setOption(handle, "load-scripts", "no")
        setOption(handle, "osc", "no")
        setOption(handle, "ytdl", "no")
        setOption(handle, "load-stats-overlay", "no")
        setOption(handle, "load-osd-console", "no")
        setOption(handle, "load-auto-profiles", "no")
        setOption(handle, "load-select", "no")
        setOption(handle, "load-positioning", "no")
        setOption(handle, "load-commands", "no")
        setOption(handle, "load-context-menu", "no")
        setOption(handle, "osd-level", "0")
        setOption(handle, "input-default-bindings", "no")
        setOption(handle, "input-vo-keyboard", "no")
        setOption(handle, "cursor-autohide", "no")
        // Display/sleep inhibition is managed explicitly via Win32 SetThreadExecutionState so
        // embedded wid playback reliably keeps the screen awake and releases on pause/exit.
        setOption(handle, "stop-screensaver", "no")

        // ASS/SSA native rendering & network stream caching
        setOption(handle, "sub-ass", "yes")
        setOption(handle, "sub-ass-override", "no")
        setOption(handle, "sub-auto", "no")
        setOption(handle, "audio-file-auto", "no")
        setOption(handle, "cache", "yes")
        setOption(handle, "demuxer-max-bytes", "${demuxerMaxBytesMiB.coerceAtLeast(16)}MiB")
        setOption(handle, "demuxer-max-back-bytes", "${demuxerMaxBackBytesMiB.coerceAtLeast(4)}MiB")
        setOption(handle, "network-timeout", "15")
        // Automatically recover transient HTTP/TCP resets during cold-start stream open.
        setOption(handle, "stream-lavf-o", "reconnect=1,reconnect_streamed=1,reconnect_delay_max=2")

        // Audio pipeline: prevent 5.1/7.1 -> stereo downmix loudness drop on laptop/tablet speakers
        // and allow up to 200% software gain plus toggleable dynaudnorm vocal boost.
        setOption(handle, "volume-max", "200")
        setOption(handle, "audio-channels", "auto-safe")
        setOption(handle, "audio-normalize-downmix", "no")
        if (desiredLoudnessBoost) {
            setOption(handle, "af", LOUDNESS_BOOST_FILTER)
        }

        // Apply saved playback preferences
        setOption(handle, "volume", desiredVolume.toString())
        setOption(handle, "mute", if (desiredMuted) "yes" else "no")
        setOption(handle, "speed", String.format(Locale.US, "%.2f", desiredSpeed))
        setOption(handle, "sub-delay", String.format(Locale.US, "%.2f", desiredSubtitleDelaySeconds))
        setOption(handle, "sub-scale", String.format(Locale.US, "%.2f", desiredSubtitleStyle.scale))
        setOption(handle, "sub-pos", desiredSubtitleStyle.verticalPosition.toString())
        setOption(handle, "sub-back-color", desiredSubtitleStyle.toMpvBackColor())
        setOption(handle, "keepaspect", if (desiredAspectRatioMode.mpvKeepAspect) "yes" else "no")
        setOption(handle, "video-aspect-override", desiredAspectRatioMode.mpvAspectOverride)
        setOption(handle, "panscan", String.format(Locale.US, "%.2f", desiredAspectRatioMode.mpvPanscan))

        val rc = mpv.mpv_initialize(handle)
        if (rc < 0) {
            val msg = "mpv_initialize 失败: ${mpv.mpv_error_string(rc)}"
            mpv.mpv_terminate_destroy(handle)
            _state.update {
                it.copy(
                    isReady = false,
                    status = PlayerPlaybackStatus.ERROR,
                    errorMessage = msg,
                )
            }
            _events.tryEmit(PlayerEvent.Error(msg))
            return false
        }

        runCatching { mpv.mpv_request_log_messages(handle, "error") }
        registerObservedProperties(handle)
        resetThrottleState()
        ctx = handle
        startEventLoopLocked(handle)
        if (debugLogging) {
            println(
                "[Aurefin][libmpv] initialized wid=0x${hwnd.toString(16)} vo=gpu-next gpu-api=d3d11 " +
                    "hwdec=${desiredHwdec.toMpvHwdecValue()} quality=${desiredRenderQualityMode.shortCode} " +
                    "hdrPeak=${desiredHdrComputePeak}",
            )
        }

        _state.update {
            it.copy(
                isReady = true,
                status = PlayerPlaybackStatus.IDLE,
                errorMessage = null,
            )
        }
        return true
    }

    private fun applyRenderQualityOptions(
        handle: Pointer,
        mode: DesktopRenderQualityMode,
        asInitOption: Boolean,
    ) {
        for ((name, value) in renderQualityOptionsFor(mode)) {
            if (asInitOption) {
                setOption(handle, name, value)
            } else {
                mpv.mpv_set_property_string(handle, name, value)
            }
        }
    }

    private fun setOption(handle: Pointer, name: String, value: String) {
        mpv.mpv_set_option_string(handle, name, value)
    }

    override fun setStatsObservingEnabled(enabled: Boolean) {
        synchronized(lock) {
            if (statsObservingEnabled == enabled) return
            statsObservingEnabled = enabled
            val handle = ctx ?: return
            if (enabled) {
                registerStatsObservedProperties(handle)
            } else {
                unregisterStatsObservedProperties(handle)
            }
        }
    }

    override fun setAssOverlay(id: Int, assData: String, resX: Int, resY: Int, zOrder: Int) {
        synchronized(lock) {
            val handle = ctx ?: return
            val payload = AssOverlayPayload(
                assData = assData,
                resX = resX.coerceAtLeast(320),
                resY = resY.coerceAtLeast(240),
                zOrder = zOrder,
            )
            if (lastAssOverlays[id] == payload) return
            val rc = runCatching {
                MpvAssOverlayHelper.sendOverlayAsync(
                    mpv = mpv,
                    handle = handle,
                    id = id,
                    assData = payload.assData,
                    resX = payload.resX,
                    resY = payload.resY,
                    zOrder = payload.zOrder,
                )
            }.getOrDefault(-1)
            if (rc >= 0) {
                lastAssOverlays[id] = payload
            }
        }
    }

    override fun clearAssOverlay(id: Int) {
        synchronized(lock) {
            val handle = ctx
            val removed = lastAssOverlays.remove(id)
            if (handle == null || removed == null) return
            runCatching {
                MpvAssOverlayHelper.sendOverlayAsync(
                    mpv = mpv,
                    handle = handle,
                    id = id,
                    assData = null,
                )
            }
        }
    }

    private fun registerObservedProperties(handle: Pointer) {
        mpv.mpv_observe_property(handle, PROP_TIME_POS, "time-pos", MpvConstants.MPV_FORMAT_DOUBLE)
        mpv.mpv_observe_property(handle, PROP_DURATION, "duration", MpvConstants.MPV_FORMAT_DOUBLE)
        mpv.mpv_observe_property(handle, PROP_CACHE_DURATION, "demuxer-cache-duration", MpvConstants.MPV_FORMAT_DOUBLE)
        mpv.mpv_observe_property(handle, PROP_PAUSE, "pause", MpvConstants.MPV_FORMAT_FLAG)
        mpv.mpv_observe_property(handle, PROP_PAUSED_FOR_CACHE, "paused-for-cache", MpvConstants.MPV_FORMAT_FLAG)
        mpv.mpv_observe_property(handle, PROP_EOF_REACHED, "eof-reached", MpvConstants.MPV_FORMAT_FLAG)
        mpv.mpv_observe_property(handle, PROP_VOLUME, "volume", MpvConstants.MPV_FORMAT_DOUBLE)
        mpv.mpv_observe_property(handle, PROP_MUTE, "mute", MpvConstants.MPV_FORMAT_FLAG)
        mpv.mpv_observe_property(handle, PROP_SPEED, "speed", MpvConstants.MPV_FORMAT_DOUBLE)
        mpv.mpv_observe_property(handle, PROP_HWDEC_CURRENT, "hwdec-current", MpvConstants.MPV_FORMAT_STRING)
        mpv.mpv_observe_property(handle, PROP_VIDEO_CODEC, "video-codec", MpvConstants.MPV_FORMAT_STRING)
        mpv.mpv_observe_property(handle, PROP_VIDEO_FORMAT, "video-format", MpvConstants.MPV_FORMAT_STRING)
        mpv.mpv_observe_property(handle, PROP_VIDEO_W, "video-params/w", MpvConstants.MPV_FORMAT_INT64)
        mpv.mpv_observe_property(handle, PROP_VIDEO_H, "video-params/h", MpvConstants.MPV_FORMAT_INT64)
        mpv.mpv_observe_property(handle, PROP_CONTAINER_FPS, "container-fps", MpvConstants.MPV_FORMAT_DOUBLE)
        mpv.mpv_observe_property(handle, PROP_TRACK_LIST, "track-list", MpvConstants.MPV_FORMAT_NONE)
        mpv.mpv_observe_property(handle, PROP_AID, "aid", MpvConstants.MPV_FORMAT_STRING)
        mpv.mpv_observe_property(handle, PROP_SID, "sid", MpvConstants.MPV_FORMAT_STRING)
        if (statsObservingEnabled) {
            registerStatsObservedProperties(handle)
        }
    }

    private fun registerStatsObservedProperties(handle: Pointer) {
        mpv.mpv_observe_property(handle, PROP_FPS, "estimated-vf-fps", MpvConstants.MPV_FORMAT_DOUBLE)
        mpv.mpv_observe_property(handle, PROP_DISPLAY_FPS, "display-fps", MpvConstants.MPV_FORMAT_DOUBLE)
        mpv.mpv_observe_property(handle, PROP_PIXEL_FORMAT, "video-params/pixelformat", MpvConstants.MPV_FORMAT_STRING)
        mpv.mpv_observe_property(handle, PROP_HW_PIXEL_FORMAT, "video-params/hw-pixelformat", MpvConstants.MPV_FORMAT_STRING)
        mpv.mpv_observe_property(handle, PROP_PRIMARIES, "video-params/primaries", MpvConstants.MPV_FORMAT_STRING)
        mpv.mpv_observe_property(handle, PROP_GAMMA, "video-params/gamma", MpvConstants.MPV_FORMAT_STRING)
        mpv.mpv_observe_property(handle, PROP_VIDEO_BITRATE, "video-bitrate", MpvConstants.MPV_FORMAT_DOUBLE)
        mpv.mpv_observe_property(handle, PROP_AUDIO_CODEC, "audio-codec-name", MpvConstants.MPV_FORMAT_STRING)
        mpv.mpv_observe_property(handle, PROP_AUDIO_CHANNELS, "audio-params/channel-count", MpvConstants.MPV_FORMAT_INT64)
        mpv.mpv_observe_property(handle, PROP_AUDIO_SAMPLERATE, "audio-params/samplerate", MpvConstants.MPV_FORMAT_INT64)
        mpv.mpv_observe_property(handle, PROP_AUDIO_BITRATE, "audio-bitrate", MpvConstants.MPV_FORMAT_DOUBLE)
        mpv.mpv_observe_property(handle, PROP_DROP_VO, "frame-drop-count", MpvConstants.MPV_FORMAT_INT64)
        mpv.mpv_observe_property(handle, PROP_DROP_DECODER, "decoder-frame-drop-count", MpvConstants.MPV_FORMAT_INT64)
    }

    private fun unregisterStatsObservedProperties(handle: Pointer) {
        mpv.mpv_unobserve_property(handle, PROP_FPS)
        mpv.mpv_unobserve_property(handle, PROP_DISPLAY_FPS)
        mpv.mpv_unobserve_property(handle, PROP_PIXEL_FORMAT)
        mpv.mpv_unobserve_property(handle, PROP_HW_PIXEL_FORMAT)
        mpv.mpv_unobserve_property(handle, PROP_PRIMARIES)
        mpv.mpv_unobserve_property(handle, PROP_GAMMA)
        mpv.mpv_unobserve_property(handle, PROP_VIDEO_BITRATE)
        mpv.mpv_unobserve_property(handle, PROP_AUDIO_CODEC)
        mpv.mpv_unobserve_property(handle, PROP_AUDIO_CHANNELS)
        mpv.mpv_unobserve_property(handle, PROP_AUDIO_SAMPLERATE)
        mpv.mpv_unobserve_property(handle, PROP_AUDIO_BITRATE)
        mpv.mpv_unobserve_property(handle, PROP_DROP_VO)
        mpv.mpv_unobserve_property(handle, PROP_DROP_DECODER)
    }

    private fun startEventLoopLocked(handle: Pointer) {
        val thread = Thread(
            {
                runEventLoop(handle)
            },
            "Aurefin-mpv-event-loop",
        ).apply {
            isDaemon = true
            start()
        }
        eventThread = thread
    }

    private fun runEventLoop(handle: Pointer) {
        while (ctx === handle && !isShutdown.get()) {
            val event = runCatching { mpv.mpv_wait_event(handle, -1.0) }.getOrNull() ?: break
            if (ctx !== handle) break

            when (event.event_id) {
                MpvConstants.MPV_EVENT_SHUTDOWN -> break
                MpvConstants.MPV_EVENT_LOG_MESSAGE -> {
                    val logPtr = event.data ?: continue
                    val logMsg = runCatching { MpvEventLogMessage(logPtr) }.getOrNull() ?: continue
                    val text = logMsg.text?.trim().orEmpty()
                    if (text.isNotEmpty()) {
                        val prefix = logMsg.prefix?.takeIf { it.isNotBlank() } ?: "mpv"
                        synchronized(lock) {
                            if (recentErrorLogs.size >= MAX_RECENT_ERROR_LOGS) { recentErrorLogs.removeFirst() }
                            recentErrorLogs.addLast("[$prefix] $text")
                        }
                    }
                }

                MpvConstants.MPV_EVENT_START_FILE -> {
                    _state.update {
                        it.copy(
                            status = PlayerPlaybackStatus.LOADING,
                            isBuffering = true,
                            errorMessage = null,
                        )
                    }
                }

                MpvConstants.MPV_EVENT_FILE_LOADED -> {
                    onFileLoaded(handle)
                }

                MpvConstants.MPV_EVENT_VIDEO_RECONFIG -> {
                    _events.tryEmit(PlayerEvent.VideoReconfig)
                }

                MpvConstants.MPV_EVENT_END_FILE -> {
                    val endData = event.data?.let { MpvEventEndFile(it) }
                    val reasonCode = endData?.reason ?: MpvConstants.MPV_END_FILE_REASON_STOP
                    val errorCode = endData?.error ?: 0
                    val reasonName = MpvConstants.endFileReasonName(reasonCode)
                    when (reasonCode) {
                        MpvConstants.MPV_END_FILE_REASON_EOF -> {
                            _state.update {
                                it.copy(
                                    status = PlayerPlaybackStatus.ENDED,
                                    isPlaying = false,
                                    isBuffering = false,
                                )
                            }
                        }

                        MpvConstants.MPV_END_FILE_REASON_ERROR -> {
                            val retryOptions: MediaLoadOptions?
                            val retryGeneration: Long
                            val recentLogs: List<String>
                            synchronized(lock) {
                                recentLogs = recentErrorLogs.toList()
                                val canAutoRetry = shouldAutoRetryInitialLoad(
                                    errorCode = errorCode,
                                    fileLoaded = currentLoadFileLoaded,
                                    autoRetryUsed = autoRetryUsedForCurrentLoad,
                                    hasLastLoadOptions = lastLoadOptions != null,
                                ) && ctx === handle && !isShutdown.get()
                                if (canAutoRetry) {
                                    autoRetryUsedForCurrentLoad = true
                                    retryOptions = lastLoadOptions
                                    retryGeneration = loadGeneration
                                } else {
                                    retryOptions = null
                                    retryGeneration = -1L
                                }
                            }
                            if (retryOptions != null) {
                                val logSuffix = if (recentLogs.isNotEmpty()) "; logs=${recentLogs.joinToString(" | ")}" else ""
                                println("[Aurefin][libmpv] initial load failed ($errorCode), retrying once in ${initialLoadRetryDelayMs}ms$logSuffix")
                                _state.update {
                                    it.copy(
                                        status = PlayerPlaybackStatus.LOADING,
                                        isPlaying = false,
                                        isBuffering = true,
                                        errorMessage = null,
                                    )
                                }
                                scheduleInitialLoadRetry(handle, retryOptions, retryGeneration)
                                continue
                            }
                            val errText = if (errorCode != 0) mpv.mpv_error_string(errorCode) else "播放流异常中断"
                            if (recentLogs.isNotEmpty()) {
                                println("[Aurefin][libmpv] playback error ($errorCode): $errText; logs=${recentLogs.joinToString(" | ")}")
                            }
                            _state.update {
                                it.copy(
                                    status = PlayerPlaybackStatus.ERROR,
                                    isPlaying = false,
                                    isBuffering = false,
                                    errorMessage = "播放失败：$errText",
                                )
                            }
                        }

                        else -> {
                            _state.update {
                                it.copy(
                                    status = PlayerPlaybackStatus.IDLE,
                                    isPlaying = false,
                                    isBuffering = false,
                                )
                            }
                        }
                    }
                    _events.tryEmit(PlayerEvent.EndFile(reason = reasonName, errorCode = errorCode))
                }

                MpvConstants.MPV_EVENT_PROPERTY_CHANGE -> {
                    val propPtr = event.data ?: continue
                    val prop = MpvEventProperty(propPtr)
                    handlePropertyChange(handle, event.reply_userdata, prop)
                }
            }
        }
    }

    private fun onFileLoaded(handle: Pointer) {
        val subsToAttach: List<ExternalSubtitleSource>
        val disableSubs: Boolean
        val targetAudioOrder: Int?
        val targetSubOrder: Int?
        synchronized(lock) {
            if (ctx !== handle) return
            currentLoadFileLoaded = true
            subsToAttach = pendingExternalSubs
            pendingExternalSubs = emptyList()
            disableSubs = disableSubtitlesOnLoad
            targetAudioOrder = preferredAudioOrder
            targetSubOrder = preferredSubOrder
            preferredAudioOrder = null
            preferredSubOrder = null
            disableSubtitlesOnLoad = false
        }

        refreshTrackList(handle)

        synchronized(lock) {
            if (ctx !== handle) return
            if (targetAudioOrder != null) {
                val track = _trackState.value.audioTracks.getOrNull(targetAudioOrder)
                if (track != null) {
                    mpv.mpv_set_property_string(handle, "aid", track.id.toString())
                }
            }

            if (disableSubs) {
                mpv.mpv_set_property_string(handle, "sid", "no")
            } else if (targetSubOrder != null) {
                val track = _trackState.value.subtitleTracks.getOrNull(targetSubOrder)
                if (track != null) {
                    mpv.mpv_set_property_string(handle, "sid", track.id.toString())
                }
            }

            for (ext in subsToAttach) {
                val flags = if (ext.isDefault && !disableSubs) "select" else "auto"
                mpv.mpv_command_async(
                    handle,
                    0L,
                    arrayOf("sub-add", ext.url, flags, ext.title, ext.language.orEmpty(), null),
                )
            }
        }

        val paused = mpv.getFlagProperty(handle, "pause") ?: false
        val duration = mpv.getDoubleProperty(handle, "duration") ?: 0.0
        _timeState.update { it.copy(durationSeconds = duration.coerceAtLeast(0.0)) }
        _state.update {
            it.copy(
                status = if (paused) PlayerPlaybackStatus.PAUSED else PlayerPlaybackStatus.PLAYING,
                isPlaying = !paused,
                isBuffering = false,
                errorMessage = null,
            )
        }
        _events.tryEmit(PlayerEvent.FileLoaded)
    }

    private fun handlePropertyChange(handle: Pointer, userdata: Long, prop: MpvEventProperty) {
        when (userdata) {
            PROP_TIME_POS -> {
                val pos = prop.readDoubleValue()?.coerceAtLeast(0.0) ?: return
                val now = System.nanoTime()
                if (now - lastTimePosEmitNs >= TIME_POS_THROTTLE_NS || abs(pos - lastEmittedPosSec) >= 1.0) {
                    lastTimePosEmitNs = now
                    lastEmittedPosSec = pos
                    _timeState.update { it.copy(positionSeconds = pos) }
                }
            }

            PROP_DURATION -> {
                val dur = prop.readDoubleValue() ?: return
                _timeState.update { it.copy(durationSeconds = dur.coerceAtLeast(0.0)) }
            }

            PROP_CACHE_DURATION -> {
                val cache = prop.readDoubleValue()?.coerceAtLeast(0.0) ?: return
                val now = System.nanoTime()
                if (now - lastCacheEmitNs >= CACHE_THROTTLE_NS || abs(cache - lastEmittedCacheSec) >= 1.5) {
                    lastCacheEmitNs = now
                    lastEmittedCacheSec = cache
                    _timeState.update { it.copy(bufferedSeconds = cache) }
                }
            }

            PROP_PAUSE -> {
                val paused = prop.readFlagValue() ?: return
                _state.update { current ->
                    val nextStatus = when {
                        current.status == PlayerPlaybackStatus.ENDED && paused -> PlayerPlaybackStatus.ENDED
                        current.isBuffering -> PlayerPlaybackStatus.BUFFERING
                        paused -> PlayerPlaybackStatus.PAUSED
                        else -> PlayerPlaybackStatus.PLAYING
                    }
                    current.copy(status = nextStatus, isPlaying = !paused)
                }
            }

            PROP_PAUSED_FOR_CACHE -> {
                val buffering = prop.readFlagValue() ?: return
                _state.update { current ->
                    val nextStatus = when {
                        buffering -> PlayerPlaybackStatus.BUFFERING
                        current.isPlaying -> PlayerPlaybackStatus.PLAYING
                        current.status == PlayerPlaybackStatus.ENDED -> PlayerPlaybackStatus.ENDED
                        else -> PlayerPlaybackStatus.PAUSED
                    }
                    current.copy(isBuffering = buffering, status = nextStatus)
                }
            }

            PROP_EOF_REACHED -> {
                val eof = prop.readFlagValue() ?: return
                if (eof) {
                    _state.update {
                        it.copy(
                            status = PlayerPlaybackStatus.ENDED,
                            isPlaying = false,
                            isBuffering = false,
                        )
                    }
                }
            }

            PROP_VOLUME -> {
                val vol = prop.readDoubleValue()?.roundToInt() ?: return
                desiredVolume = vol
                _state.update { it.copy(volume = vol) }
            }

            PROP_MUTE -> {
                val muted = prop.readFlagValue() ?: return
                desiredMuted = muted
                _state.update { it.copy(isMuted = muted) }
            }

            PROP_SPEED -> {
                val speed = prop.readDoubleValue() ?: return
                desiredSpeed = speed
                _state.update { it.copy(speed = speed) }
            }

            PROP_HWDEC_CURRENT -> {
                val hw = prop.readStringValue()?.takeIf { it.isNotBlank() } ?: "no (software)"
                if (debugLogging) {
                    println("[Aurefin][libmpv] active hwdec-current=$hw")
                }
                _state.update { it.copy(hardwareDecoder = hw) }
                _statsState.update { it.copy(hwdecCurrent = hw) }
            }

            PROP_VIDEO_CODEC -> {
                val codec = prop.readStringValue()?.takeIf { it.isNotBlank() }
                _state.update { it.copy(videoCodec = codec) }
                _statsState.update { it.copy(videoCodec = codec) }
            }

            PROP_VIDEO_FORMAT -> {
                val fmt = prop.readStringValue()?.takeIf { it.isNotBlank() }
                _statsState.update { it.copy(videoFormat = fmt) }
                if (_state.value.videoCodec.isNullOrBlank() && fmt != null) {
                    _state.update { it.copy(videoCodec = fmt.uppercase()) }
                }
            }

            PROP_VIDEO_W -> {
                val w = prop.readInt64Value()?.toInt() ?: return
                _state.update { it.copy(videoWidth = w) }
                _statsState.update { it.copy(videoWidth = w) }
            }

            PROP_VIDEO_H -> {
                val h = prop.readInt64Value()?.toInt() ?: return
                _state.update { it.copy(videoHeight = h) }
                _statsState.update { it.copy(videoHeight = h) }
            }

            PROP_FPS -> {
                val fps = prop.readDoubleValue() ?: return
                val now = System.nanoTime()
                if (now - lastFpsEmitNs >= STATS_THROTTLE_NS) {
                    lastFpsEmitNs = now
                    _statsState.update { it.copy(estimatedFps = fps) }
                    if (abs(fps - lastStateFps) >= 0.5) {
                        lastStateFps = fps
                        _state.update { it.copy(fps = fps) }
                    }
                }
            }

            PROP_CONTAINER_FPS -> {
                val fps = prop.readDoubleValue() ?: return
                _statsState.update { it.copy(containerFps = fps) }
                if (_state.value.fps <= 0.1) {
                    _state.update { it.copy(fps = fps) }
                }
            }

            PROP_DISPLAY_FPS -> {
                val fps = prop.readDoubleValue() ?: return
                _statsState.update { it.copy(displayFps = fps) }
            }

            PROP_PIXEL_FORMAT -> {
                val pix = prop.readStringValue()?.takeIf { it.isNotBlank() }
                _statsState.update { it.copy(pixelFormat = pix) }
            }

            PROP_HW_PIXEL_FORMAT -> {
                val pix = prop.readStringValue()?.takeIf { it.isNotBlank() }
                _statsState.update { it.copy(hwPixelFormat = pix) }
            }

            PROP_PRIMARIES -> {
                val p = prop.readStringValue()?.takeIf { it.isNotBlank() }
                _statsState.update { it.copy(colorPrimaries = p) }
            }

            PROP_GAMMA -> {
                val g = prop.readStringValue()?.takeIf { it.isNotBlank() }
                _statsState.update { it.copy(colorGamma = g) }
            }

            PROP_VIDEO_BITRATE -> {
                val bps = prop.readDoubleValue()?.toLong() ?: return
                val now = System.nanoTime()
                if (now - lastVideoBitrateEmitNs >= STATS_THROTTLE_NS) {
                    lastVideoBitrateEmitNs = now
                    _statsState.update { it.copy(videoBitrateBps = bps.coerceAtLeast(0L)) }
                }
            }

            PROP_AUDIO_CODEC -> {
                val ac = prop.readStringValue()?.takeIf { it.isNotBlank() }
                _statsState.update { it.copy(audioCodec = ac) }
            }

            PROP_AUDIO_CHANNELS -> {
                val ch = prop.readInt64Value()?.toInt() ?: return
                _statsState.update { it.copy(audioChannels = ch) }
            }

            PROP_AUDIO_SAMPLERATE -> {
                val sr = prop.readInt64Value()?.toInt() ?: return
                _statsState.update { it.copy(audioSampleRate = sr) }
            }

            PROP_AUDIO_BITRATE -> {
                val bps = prop.readDoubleValue()?.toLong() ?: return
                val now = System.nanoTime()
                if (now - lastAudioBitrateEmitNs >= STATS_THROTTLE_NS) {
                    lastAudioBitrateEmitNs = now
                    _statsState.update { it.copy(audioBitrateBps = bps.coerceAtLeast(0L)) }
                }
            }

            PROP_DROP_VO -> {
                val drops = prop.readInt64Value() ?: return
                _statsState.update { it.copy(droppedFramesVo = drops.coerceAtLeast(0L)) }
            }

            PROP_DROP_DECODER -> {
                val drops = prop.readInt64Value() ?: return
                _statsState.update { it.copy(droppedFramesDecoder = drops.coerceAtLeast(0L)) }
            }

            PROP_TRACK_LIST -> {
                refreshTrackList(handle)
            }

            PROP_AID -> {
                val activeId = prop.readStringValue()?.toIntOrNull()
                if (_trackState.value.audioTracks.isEmpty()) {
                    refreshTrackList(handle)
                } else {
                    _trackState.update { cur ->
                        if (cur.activeAudioId == activeId) cur else cur.copy(activeAudioId = activeId)
                    }
                }
            }

            PROP_SID -> {
                val activeId = prop.readStringValue()?.toIntOrNull()
                if (_trackState.value.subtitleTracks.isEmpty() && activeId != null) {
                    refreshTrackList(handle)
                } else {
                    _trackState.update { cur ->
                        if (cur.activeSubtitleId == activeId) cur else cur.copy(activeSubtitleId = activeId)
                    }
                }
            }
        }
    }

    private fun resetThrottleState() {
        lastTimePosEmitNs = 0L
        lastEmittedPosSec = -1.0
        lastCacheEmitNs = 0L
        lastEmittedCacheSec = -1.0
        lastFpsEmitNs = 0L
        lastStateFps = 0.0
        lastVideoBitrateEmitNs = 0L
        lastAudioBitrateEmitNs = 0L
    }

    private fun refreshTrackList(handle: Pointer) {
        val raw = runCatching { mpv.getStringPropertyAndFree(handle, "track-list") }.getOrNull()
        if (!raw.isNullOrBlank()) {
            _trackState.value = MpvTrackParser.parseTrackList(raw)
        }
    }

    /**
     * Detaches the native handle immediately (sub-millisecond on EDT) and hands blocking
     * thread join + D3D11/mpv context teardown to a serialized background worker.
     */
    private fun detachContextAsyncLocked() {
        val handle = ctx ?: return
        ctx = null
        val thread = eventThread
        eventThread = null

        runCatching { mpv.mpv_wakeup(handle) }
        val teardownTask = Runnable {
            var eventThreadExited = true
            if (thread != null && thread !== Thread.currentThread()) {
                val deadlineNs = System.nanoTime() + EVENT_THREAD_JOIN_TIMEOUT_NS
                var interrupted = false
                while (thread.isAlive && System.nanoTime() < deadlineNs) {
                    try {
                        thread.join(100)
                    } catch (_: InterruptedException) {
                        interrupted = true
                        break
                    }
                }
                if (interrupted) Thread.currentThread().interrupt()
                eventThreadExited = !thread.isAlive
            }
            if (eventThreadExited) {
                runCatching { mpv.mpv_terminate_destroy(handle) }
                runCatching { WindowsHwndHelper.trimProcessWorkingSet() }
            } else {
                // Never destroy a context another thread may still be inside mpv_wait_event() on:
                // skipping teardown leaks one handle instead of risking a native use-after-free crash.
                println("[Aurefin][libmpv] event loop did not exit in time; skipping mpv_terminate_destroy")
            }
        }
        val submitted = runCatching {
            if (!destroyExecutor.isShutdown) {
                destroyExecutor.execute(teardownTask)
                true
            } else {
                false
            }
        }.getOrDefault(false)
        if (!submitted) {
            teardownTask.run()
        }
    }

    private fun scheduleInitialLoadRetry(handle: Pointer, options: MediaLoadOptions, expectedGeneration: Long) {
        Thread(
            {
                if (initialLoadRetryDelayMs > 0L) {
                    try {
                        Thread.sleep(initialLoadRetryDelayMs)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        return@Thread
                    }
                }
                synchronized(lock) {
                    if (ctx !== handle || isShutdown.get() || loadGeneration != expectedGeneration) {
                        return@synchronized
                    }
                    loadMediaLocked(options, isAutoRetry = true)
                }
            },
            "Aurefin-mpv-initial-retry",
        ).apply {
            isDaemon = true
            start()
        }
    }

    companion object {
        private const val PROP_TIME_POS = 1L
        private const val PROP_DURATION = 2L
        private const val PROP_CACHE_DURATION = 3L
        private const val PROP_PAUSE = 4L
        private const val PROP_PAUSED_FOR_CACHE = 5L
        private const val PROP_EOF_REACHED = 6L
        private const val PROP_VOLUME = 7L
        private const val PROP_MUTE = 8L
        private const val PROP_SPEED = 9L
        private const val PROP_HWDEC_CURRENT = 10L
        private const val PROP_VIDEO_CODEC = 11L
        private const val PROP_VIDEO_W = 12L
        private const val PROP_VIDEO_H = 13L
        private const val PROP_FPS = 14L
        private const val PROP_TRACK_LIST = 15L
        private const val PROP_AID = 16L
        private const val PROP_SID = 17L
        private const val PROP_CONTAINER_FPS = 18L
        private const val PROP_DISPLAY_FPS = 19L
        private const val PROP_VIDEO_FORMAT = 20L
        private const val PROP_PIXEL_FORMAT = 21L
        private const val PROP_HW_PIXEL_FORMAT = 22L
        private const val PROP_PRIMARIES = 23L
        private const val PROP_GAMMA = 24L
        private const val PROP_VIDEO_BITRATE = 25L
        private const val PROP_AUDIO_CODEC = 26L
        private const val PROP_AUDIO_CHANNELS = 27L
        private const val PROP_AUDIO_SAMPLERATE = 28L
        private const val PROP_AUDIO_BITRATE = 29L
        private const val PROP_DROP_VO = 30L
        private const val PROP_DROP_DECODER = 31L
        private const val LOUDNESS_BOOST_FILTER = "lavfi=[dynaudnorm=f=150:g=15:p=0.92:m=6.0:s=12.0]"
        private const val TIME_POS_THROTTLE_NS = 250_000_000L // 4 Hz max to limit Windows transparent OSD layered-window readbacks
        private const val CACHE_THROTTLE_NS = 1_000_000_000L // 1 Hz max for buffer bar
        private const val STATS_THROTTLE_NS = 1_000_000_000L // 1 Hz max for bitrate / estimated-vf-fps
        private const val EVENT_THREAD_JOIN_TIMEOUT_NS = 5_000_000_000L // max wait before abandoning native teardown
        private const val MAX_RECENT_ERROR_LOGS = 8
        const val DEFAULT_INITIAL_LOAD_RETRY_DELAY_MS = 300L
        const val DEFAULT_DEMUXER_MAX_BYTES_MIB = 48
        const val DEFAULT_DEMUXER_MAX_BACK_BYTES_MIB = 12

        internal fun hdrComputePeakOptionValue(enabled: Boolean): String =
            if (enabled) "auto" else "no"

        internal fun renderQualityOptionsFor(mode: DesktopRenderQualityMode): List<Pair<String, String>> =
            when (mode) {
                DesktopRenderQualityMode.FAST -> listOf(
                    "scale" to "bilinear",
                    "cscale" to "bilinear",
                    "dscale" to "bilinear",
                    "dither-depth" to "no",
                    "correct-downscaling" to "no",
                    "sigmoid-upscaling" to "no",
                    "linear-downscaling" to "no",
                    "deband" to "no",
                    "tone-mapping" to "hable",
                )
                DesktopRenderQualityMode.BALANCED -> listOf(
                    "scale" to "spline36",
                    "cscale" to "bilinear",
                    "dscale" to "mitchell",
                    "dither-depth" to "auto",
                    "correct-downscaling" to "no",
                    "sigmoid-upscaling" to "no",
                    "linear-downscaling" to "no",
                    "deband" to "no",
                    "tone-mapping" to "bt.2446a",
                )
                DesktopRenderQualityMode.HIGH_QUALITY -> listOf(
                    "scale" to "ewa_lanczossharp",
                    "cscale" to "spline36",
                    "dscale" to "mitchell",
                    "dither-depth" to "auto",
                    "correct-downscaling" to "yes",
                    "sigmoid-upscaling" to "yes",
                    "linear-downscaling" to "yes",
                    "deband" to "no",
                    "tone-mapping" to "bt.2446a",
                )
            }

        internal fun resolveShaderCacheDirectory(
            appDataEnv: String? = System.getenv("APPDATA"),
            userHome: String? = System.getProperty("user.home"),
        ): String? = runCatching {
            val baseDir = appDataEnv?.takeIf { it.isNotBlank() }?.let { Path.of(it, "Aurefin") }
                ?: userHome?.takeIf { it.isNotBlank() }?.let { Path.of(it, ".aurefin") }
                ?: return null
            val cacheDir = baseDir.resolve("cache").resolve("mpv-shaders")
            Files.createDirectories(cacheDir)
            cacheDir.toAbsolutePath().toString()
        }.getOrNull()

        internal fun shouldAutoRetryInitialLoad(
            errorCode: Int,
            fileLoaded: Boolean,
            autoRetryUsed: Boolean,
            hasLastLoadOptions: Boolean,
        ): Boolean {
            return errorCode == MpvConstants.MPV_ERROR_LOADING_FAILED &&
                !fileLoaded &&
                !autoRetryUsed &&
                hasLastLoadOptions
        }

        fun createOrFallback(
            demuxerMaxBytesMiB: Int = DEFAULT_DEMUXER_MAX_BYTES_MIB,
            demuxerMaxBackBytesMiB: Int = DEFAULT_DEMUXER_MAX_BACK_BYTES_MIB,
        ): AurefinPlayerController {
            return when (val result = LibMpvLocator.load()) {
                is LibMpvLoadResult.Loaded -> {
                    val apiVer = runCatching { result.library.mpv_client_api_version() }.getOrDefault(0L)
                    println(
                        "[Aurefin][libmpv] loaded=${result.resolvedPath} apiVersion=0x${apiVer.toString(16)}",
                    )
                    LibMpvPlayerController(
                        mpv = result.library,
                        resolvedLibraryPath = result.resolvedPath,
                        demuxerMaxBytesMiB = demuxerMaxBytesMiB,
                        demuxerMaxBackBytesMiB = demuxerMaxBackBytesMiB,
                    )
                }

                is LibMpvLoadResult.Unavailable -> {
                    println("[Aurefin][libmpv] unavailable: ${result.reason}")
                    StubPlayerController(unavailableReason = result.reason)
                }
            }
        }
    }
}
