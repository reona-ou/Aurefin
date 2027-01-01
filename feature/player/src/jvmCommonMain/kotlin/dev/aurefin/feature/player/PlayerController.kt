package dev.aurefin.feature.player

import dev.aurefin.core.designsystem.AurefinStringsRuntime

import androidx.compose.runtime.Stable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.database.PlayerPreferences
import dev.aurefin.core.image.TrickplayTileCache
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.JellyfinMediaSegment
import dev.aurefin.core.jellyfin.JellyfinMediaSegmentType
import dev.aurefin.core.jellyfin.JellyfinPlayMethod
import dev.aurefin.core.jellyfin.JellyfinPlaybackPlan
import dev.aurefin.core.jellyfin.PlaybackBitrateLimit
import dev.aurefin.core.jellyfin.PlaybackCodecPreference
import dev.aurefin.core.jellyfin.PlaybackQualityPreset
import dev.aurefin.core.player.AurefinPlayerController
import dev.aurefin.core.player.ExternalSubtitleSource
import dev.aurefin.core.player.DesktopRenderQualityMode
import dev.aurefin.core.player.HardwareDecodeMode
import dev.aurefin.core.player.MediaLoadOptions
import dev.aurefin.core.player.SubtitleFontAttachment
import dev.aurefin.core.player.PlayerEngineState
import dev.aurefin.core.player.NoOpSystemMediaControls
import dev.aurefin.core.player.PlayerEvent
import dev.aurefin.core.player.PlayerPlaybackStatus
import dev.aurefin.core.player.PlayerStatsState
import dev.aurefin.core.player.PlayerTimeState
import dev.aurefin.core.player.PlayerTrackState
import dev.aurefin.core.player.SubtitleStyle
import dev.aurefin.core.player.VideoAspectMode
import dev.aurefin.core.player.SmtcCommand
import dev.aurefin.core.player.SmtcMetadata
import dev.aurefin.core.player.SmtcPlaybackState
import dev.aurefin.core.player.SmtcPlaybackStatus
import dev.aurefin.core.player.SmtcTimeline
import dev.aurefin.core.player.SystemMediaControls
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToLong

@Stable
class PlayerSessionController(
    private val session: CachedSession,
    initialLaunch: PlayerLaunchInput,
    private val jellyfinClient: AurefinJellyfinClient,
    private val localStore: AurefinLocalStore,
    val mpvController: AurefinPlayerController,
    private val scope: CoroutineScope,
    private val systemMediaControls: SystemMediaControls = NoOpSystemMediaControls,
    private val onRequestExit: (() -> Unit)? = null,
    trickplayMaxEntries: Int = TrickplayTileCache.DEFAULT_MAX_ENTRIES,
) {
    private val _uiState = MutableStateFlow(
        PlayerUiState(
            launch = initialLaunch,
            chapters = initialLaunch.chapters,
        ),
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    /**
     * Session-scoped latch for the startup blackout curtain. Kept on the controller (instead of
     * inside `PlayerOsdContent`) because the OSD overlay window unmounts its content whenever the
     * controls auto-hide; composable-local state would reset on every reopen and blank the video.
     */
    private val firstFrameGate = FirstFrameCurtainGate()
    val firstFrameReady: StateFlow<Boolean> = firstFrameGate.ready

    val mpvState: StateFlow<PlayerEngineState> get() = mpvController.state
    val timeState: StateFlow<PlayerTimeState> get() = mpvController.timeState
    val trackState: StateFlow<PlayerTrackState> get() = mpvController.trackState
    val statsState: StateFlow<PlayerStatsState> get() = mpvController.statsState

    val trickplayCache: TrickplayTileCache = TrickplayTileCache(
        maxEntries = trickplayMaxEntries,
    )

    private val started = AtomicBoolean(false)
    private val stopped = AtomicBoolean(false)
    private val reportedStart = AtomicBoolean(false)
    private val loadGeneration = AtomicLong(0L)

    private val dismissedSegmentIds = ConcurrentHashMap.newKeySet<String>()
    private val autoSkippedSegmentIds = ConcurrentHashMap.newKeySet<String>()
    private val hoveredControlZones = ConcurrentHashMap.newKeySet<String>()

    private var eventCollectorJob: Job? = null
    private var stateSyncJob: Job? = null
    private var firstFrameJob: Job? = null
    private var timeSyncJob: Job? = null
    private var heartbeatJob: Job? = null
    private var osdHideJob: Job? = null
    private var toastHideJob: Job? = null
    private var unlockButtonHideJob: Job? = null
    private var debouncedReportJob: Job? = null
    private var nextEpisodeCountdownJob: Job? = null
    private var playbackLoadJob: Job? = null
    private var prefsInitJob: Job? = null
    private var chaptersJob: Job? = null
    private var segmentsJob: Job? = null

    @Volatile
    private var osdHideDeadlineMs: Long = 0L

    @Volatile
    private var isWindowDragging: Boolean = false

    @Volatile
    private var lastSubtitleTrackId: Int? = null

    private val currentLaunch: PlayerLaunchInput
        get() = _uiState.value.launch

    fun start() {
        if (!started.compareAndSet(false, true)) return

        eventCollectorJob = scope.launch {
            mpvController.events.collect { event ->
                when (event) {
                    PlayerEvent.FileLoaded -> {
                        onMediaLoaded()
                    }

                    is PlayerEvent.EndFile -> {
                        if (event.reason == "eof") {
                            _uiState.update { it.copy(osdVisible = true, activeSegment = null) }
                            reportProgressNow(forceStop = true)
                            maybeStartNextEpisodeCountdown()
                        }
                    }

                    is PlayerEvent.Error -> {
                        _uiState.update {
                            it.copy(
                                errorMessage = event.message,
                                osdVisible = true,
                            )
                        }
                    }

                    PlayerEvent.VideoReconfig -> Unit
                }
            }
        }

        // Sync low-frequency transport state to Windows SMTC and re-arm OSD auto-hide when
        // playback transitions from buffering/paused back to playing while OSD is still visible.
        stateSyncJob = scope.launch {
            var wasPlaying = mpvController.state.value.isPlaying
            mpvController.state.collect { mpv ->
                pushSmtcPlaybackState(mpv)
                if (!wasPlaying && mpv.isPlaying && _uiState.value.osdVisible) {
                    scheduleOsdAutoHide()
                }
                wasPlaying = mpv.isPlaying
            }
        }

        // Track when the first video frame is actually on screen: re-arm the blackout curtain for
        // every plan negotiation (item switch / quality change / retry), then release it only after
        // playback is active with real video dimensions and D3D11 had a couple of frames to present.
        firstFrameJob = scope.launch {
            combine(mpvController.state, _uiState) { mpv, ui -> mpv to ui }
                .collectLatest { (mpv, ui) ->
                    firstFrameGate.onSnapshot(mpv, ui.isLoadingPlan)
                }
        }

        // Sync high-frequency playback clock (4Hz from mpv) -> MediaSegments detection + throttled SMTC timeline
        timeSyncJob = scope.launch {
            mpvController.timeState.collect { time ->
                evaluateActiveSegment(time.positionSeconds)
                if (time.durationSeconds > 0.0 && mpvController.state.value.isNativeAvailable) {
                    systemMediaControls.updateTimeline(
                        SmtcTimeline(
                            positionSeconds = time.positionSeconds,
                            durationSeconds = time.durationSeconds,
                        ),
                        force = false,
                    )
                }
            }
        }

        mpvController.setStatsObservingEnabled(_uiState.value.showStatsOverlay)
        val initial = currentLaunch
        prefsInitJob?.cancel()
        prefsInitJob = scope.launch {
            val prefs = runCatching { localStore.loadPlayerPreferences() }.getOrDefault(PlayerPreferences())
            mpvController.setSubtitleDelay(prefs.subtitleDelaySeconds)
            mpvController.setSubtitleStyle(
                scale = prefs.subtitleScale,
                verticalPosition = prefs.subtitleVerticalPosition,
                backgroundAlpha = prefs.subtitleBackgroundAlpha,
            )
            mpvController.setAspectRatioMode(VideoAspectMode.fromShortCode(prefs.aspectRatioModeCode))
            mpvController.setHdrComputePeak(prefs.hdrComputePeak)
            mpvController.setRenderQualityMode(DesktopRenderQualityMode.fromShortCode(prefs.renderQualityModeCode))
            val savedCodec = PlaybackCodecPreference.fromCode(prefs.transcodeCodecModeCode)
            val savedBitrate = PlaybackBitrateLimit.fromCode(prefs.transcodeBitrateCode)
            val hwCaps = jellyfinClient.currentHardwareCapabilities()
            _uiState.update {
                it.copy(
                    autoSkipIntro = prefs.autoSkipIntro,
                    autoSkipOutro = prefs.autoSkipOutro,
                    autoPlayNextEpisode = prefs.autoPlayNextEpisode,
                    codecPreference = savedCodec,
                    bitrateLimit = savedBitrate,
                    hardwareCapabilities = hwCaps,
                    hardwareCapabilitiesSummary = hwCaps.summaryLabel(),
                    prefsLoaded = true,
                )
            }
            if (!stopped.get() && _uiState.value.launch.itemId == initial.itemId) {
                launchItem(launch = initial, overrideStartTicks = initial.startPositionTicks)
            }
        }
    }

    fun attachOwnerWindow(ownerHwnd: Long) {
        if (ownerHwnd == 0L || stopped.get()) return
        systemMediaControls.attach(ownerHwnd) { command ->
            scope.launch { handleSmtcCommand(command) }
        }
        pushSmtcMetadata(currentLaunch)
        pushSmtcPlaybackState(mpvController.state.value)
    }

    private fun launchItem(
        launch: PlayerLaunchInput,
        overrideStartTicks: Long? = null,
        preset: PlaybackQualityPreset = _uiState.value.qualityPreset,
        codecPreference: PlaybackCodecPreference = _uiState.value.codecPreference,
        bitrateLimit: PlaybackBitrateLimit = _uiState.value.bitrateLimit,
        beforeLoad: (suspend () -> Unit)? = null,
    ) {
        dismissedSegmentIds.clear()
        autoSkippedSegmentIds.clear()
        cancelNextEpisodeCountdown()
        pushSmtcMetadata(launch)
        pushSmtcPlaybackState(mpvController.state.value)

        val generation = loadGeneration.incrementAndGet()
        playbackLoadJob?.cancel()
        playbackLoadJob = scope.launch {
            beforeLoad?.invoke()
            if (generation != loadGeneration.get() || stopped.get()) return@launch
            loadPlaybackPlan(
                launch = launch,
                overrideStartTicks = overrideStartTicks,
                preset = preset,
                codecPreference = codecPreference,
                bitrateLimit = bitrateLimit,
                generation = generation,
            )
        }

        chaptersJob?.cancel()
        chaptersJob = null
        if (launch.chapters.isEmpty()) {
            val targetItemId = launch.itemId
            chaptersJob = scope.launch {
                jellyfinClient.fetchItemChapters(targetItemId).onSuccess { chapters ->
                    if (chapters.isNotEmpty() && _uiState.value.launch.itemId == targetItemId) {
                        _uiState.update { it.copy(chapters = chapters) }
                    }
                }
            }
        }

        val segmentItemId = launch.itemId
        segmentsJob?.cancel()
        segmentsJob = scope.launch {
            jellyfinClient.fetchMediaSegments(segmentItemId).onSuccess { segments ->
                if (_uiState.value.launch.itemId == segmentItemId) {
                    _uiState.update { it.copy(mediaSegments = segments) }
                    evaluateActiveSegment(mpvController.timeState.value.positionSeconds)
                }
            }
        }
    }

    fun retryLoad() {
        val targetLaunch = currentLaunch
        val ui = _uiState.value
        _uiState.update { it.copy(isLoadingPlan = true, errorMessage = null, osdVisible = true) }
        val generation = loadGeneration.incrementAndGet()
        playbackLoadJob?.cancel()
        playbackLoadJob = scope.launch {
            loadPlaybackPlan(
                launch = targetLaunch,
                preset = ui.qualityPreset,
                codecPreference = ui.codecPreference,
                bitrateLimit = ui.bitrateLimit,
                generation = generation,
            )
        }
    }

    fun selectQualityPreset(preset: PlaybackQualityPreset) {
        val codec = PlaybackCodecPreference.fromPreset(preset)
        val bitrate = PlaybackBitrateLimit.fromPreset(preset)
        reloadWithTranscodeSettings(
            codecPreference = codec,
            bitrateLimit = bitrate,
            preset = preset,
            toastLabel = AurefinStringsRuntime.current.player.toastQualityFormat.format(preset.displayLabel),
        )
    }

    fun selectCodecPreference(codecPreference: PlaybackCodecPreference) {
        if (_uiState.value.codecPreference == codecPreference && !_uiState.value.isLoadingPlan) return
        reloadWithTranscodeSettings(
            codecPreference = codecPreference,
            bitrateLimit = _uiState.value.bitrateLimit,
            preset = PlaybackQualityPreset.AUTO_HARDWARE,
            toastLabel = AurefinStringsRuntime.current.player.toastCodecFormat.format(codecPreference.displayLabel),
        )
    }

    fun selectBitrateLimit(bitrateLimit: PlaybackBitrateLimit) {
        if (_uiState.value.bitrateLimit == bitrateLimit && !_uiState.value.isLoadingPlan) return
        reloadWithTranscodeSettings(
            codecPreference = _uiState.value.codecPreference,
            bitrateLimit = bitrateLimit,
            preset = PlaybackQualityPreset.AUTO_HARDWARE,
            toastLabel = AurefinStringsRuntime.current.player.toastBitrateFormat.format(bitrateLimit.displayLabel),
        )
    }

    fun resetTranscodeToAuto() {
        if (_uiState.value.codecPreference == PlaybackCodecPreference.AUTO &&
            _uiState.value.bitrateLimit == PlaybackBitrateLimit.AUTO &&
            !_uiState.value.isLoadingPlan
        ) {
            return
        }
        reloadWithTranscodeSettings(
            codecPreference = PlaybackCodecPreference.AUTO,
            bitrateLimit = PlaybackBitrateLimit.AUTO,
            preset = PlaybackQualityPreset.AUTO_HARDWARE,
            toastLabel = AurefinStringsRuntime.current.player.toastQualityAuto,
        )
    }

    private fun reloadWithTranscodeSettings(
        codecPreference: PlaybackCodecPreference,
        bitrateLimit: PlaybackBitrateLimit,
        preset: PlaybackQualityPreset,
        toastLabel: String,
    ) {
        val targetLaunch = currentLaunch
        val previousPlan = _uiState.value.plan
        val resumeTicks = currentPositionTicks().takeIf { it > 0L } ?: targetLaunch.startPositionTicks
        _uiState.update {
            it.copy(
                qualityPreset = preset,
                codecPreference = codecPreference,
                bitrateLimit = bitrateLimit,
                isLoadingPlan = true,
                errorMessage = null,
                osdVisible = true,
            )
        }
        persistPlayerPreferences()
        showToast(toastLabel)
        pokeOsd()
        val generation = loadGeneration.incrementAndGet()
        playbackLoadJob?.cancel()
        playbackLoadJob = scope.launch {
            if (previousPlan != null) {
                runCatching {
                    jellyfinClient.reportPlaybackStopped(
                        itemId = previousPlan.itemId,
                        mediaSourceId = previousPlan.mediaSourceId,
                        playSessionId = previousPlan.playSessionId,
                        positionTicks = resumeTicks,
                    )
                }
            }
            if (generation != loadGeneration.get() || stopped.get()) return@launch
            reportedStart.set(false)
            loadPlaybackPlan(
                launch = targetLaunch,
                overrideStartTicks = resumeTicks,
                preset = preset,
                codecPreference = codecPreference,
                bitrateLimit = bitrateLimit,
                generation = generation,
            )
        }
    }

    /**
     * Switches to another episode in [PlayerLaunchInput.episodeQueue] seamlessly while keeping the
     * heavyweight HWND and libmpv context attached (zero black-screen window recreation).
     */
    fun playNextEpisode(): Boolean {
        val state = _uiState.value
        if (!state.hasNextEpisode) return false
        switchToQueueIndex(state.launch.currentQueueIndex + 1)
        return true
    }

    fun playPreviousEpisode(): Boolean {
        val state = _uiState.value
        if (!state.hasPreviousEpisode) return false
        switchToQueueIndex(state.launch.currentQueueIndex - 1)
        return true
    }

    fun jumpToQueueIndex(targetIndex: Int): Boolean {
        val state = _uiState.value
        if (targetIndex !in state.launch.episodeQueue.indices) return false
        if (targetIndex == state.launch.currentQueueIndex) {
            closeDrawer()
            return true
        }
        switchToQueueIndex(targetIndex)
        return true
    }

    private fun switchToQueueIndex(targetIndex: Int) {
        val state = _uiState.value
        val queue = state.launch.episodeQueue
        val entry = queue.getOrNull(targetIndex) ?: return
        val previousPlan = state.plan
        val previousPosTicks = currentPositionTicks()
        val previousRuntimeTicks = previousPlan?.let { resolveRuntimeTicks(it) } ?: 0L

        cancelNextEpisodeCountdown()
        trickplayCache.clear()
        reportedStart.set(false)

        val nextLaunch = PlayerLaunchInput(
            itemId = entry.itemId,
            title = entry.title,
            subtitle = entry.subtitle,
            startPositionTicks = entry.startPositionTicks,
            chapters = persistentListOf(),
            posterUrl = entry.posterUrl,
            episodeQueue = queue,
            currentQueueIndex = targetIndex,
        )

        _uiState.update {
            it.copy(
                launch = nextLaunch,
                isLoadingPlan = true,
                plan = null,
                chapters = persistentListOf(),
                mediaSegments = persistentListOf(),
                activeSegment = null,
                nextEpisodeCountdownSeconds = null,
                errorMessage = null,
                osdVisible = true,
            )
        }
        showToast(AurefinStringsRuntime.current.player.toastSwitchingFormat.format(entry.title))

        launchItem(
            launch = nextLaunch,
            overrideStartTicks = nextLaunch.startPositionTicks,
            beforeLoad = if (previousPlan != null) {
                {
                    runCatching {
                        localStore.updateItemPlaybackProgress(
                            serverId = session.serverId,
                            itemId = previousPlan.itemId,
                            positionTicks = previousPosTicks,
                            runtimeTicks = previousRuntimeTicks,
                        )
                    }
                    runCatching {
                        jellyfinClient.reportPlaybackStopped(
                            itemId = previousPlan.itemId,
                            mediaSourceId = previousPlan.mediaSourceId,
                            playSessionId = previousPlan.playSessionId,
                            positionTicks = previousPosTicks,
                        )
                    }
                }
            } else {
                null
            },
        )
    }

    private fun maybeStartNextEpisodeCountdown() {
        val state = _uiState.value
        if (!state.autoPlayNextEpisode || !state.hasNextEpisode) return
        if (nextEpisodeCountdownJob?.isActive == true) return
        nextEpisodeCountdownJob = scope.launch {
            for (sec in NEXT_EPISODE_COUNTDOWN_SECONDS downTo 1) {
                if (stopped.get()) return@launch
                _uiState.update { it.copy(nextEpisodeCountdownSeconds = sec) }
                delay(1_000L)
            }
            if (!stopped.get()) {
                _uiState.update { it.copy(nextEpisodeCountdownSeconds = null) }
                playNextEpisode()
            }
        }
    }

    fun cancelNextEpisodeCountdown() {
        nextEpisodeCountdownJob?.cancel()
        nextEpisodeCountdownJob = null
        if (_uiState.value.nextEpisodeCountdownSeconds != null) {
            _uiState.update { it.copy(nextEpisodeCountdownSeconds = null) }
        }
    }

    private fun evaluateActiveSegment(positionSeconds: Double) {
        val state = _uiState.value
        if (state.mediaSegments.isEmpty() || state.isLoadingPlan || state.isScrubbing) return

        val matched = state.mediaSegments.firstOrNull { seg ->
            seg.contains(positionSeconds) && seg.id !in dismissedSegmentIds
        }

        if (matched != null) {
            val shouldAutoSkipIntro = matched.type == JellyfinMediaSegmentType.INTRO && state.autoSkipIntro
            val shouldAutoSkipOutro = matched.type == JellyfinMediaSegmentType.OUTRO && state.autoSkipOutro
            if ((shouldAutoSkipIntro || shouldAutoSkipOutro) && autoSkippedSegmentIds.add(matched.id)) {
                val duration = mpvController.timeState.value.durationSeconds
                println(
                    "[Aurefin][segment] action=autoSkip type=${matched.type} id=${matched.id} " +
                        "pos=$positionSeconds range=[${matched.startSeconds},${matched.endSeconds}] " +
                        "dur=$duration hasNext=${state.hasNextEpisode}",
                )
                _uiState.update { it.copy(activeSegment = null) }
                if (matched.type == JellyfinMediaSegmentType.OUTRO && state.hasNextEpisode) {
                    showToast(AurefinStringsRuntime.current.player.toastOutroAutoNext)
                    playNextEpisode()
                } else {
                    val targetSeconds = clampSegmentSeekTarget(matched, positionSeconds, duration)
                    mpvController.seekAbsolute(targetSeconds)
                    showToast(matched.type.autoSkippedToast)
                    scheduleDebouncedProgressReport()
                }
                return
            }
        }

        if (matched != state.activeSegment) {
            _uiState.update { it.copy(activeSegment = matched) }
        }
    }

    fun skipActiveSegment(): Boolean {
        val seg = _uiState.value.activeSegment ?: return false
        dismissedSegmentIds.add(seg.id)
        _uiState.update { it.copy(activeSegment = null) }
        if (seg.type == JellyfinMediaSegmentType.OUTRO && _uiState.value.hasNextEpisode) {
            playNextEpisode()
        } else {
            val time = mpvController.timeState.value
            val targetSeconds = clampSegmentSeekTarget(seg, time.positionSeconds, time.durationSeconds)
            mpvController.seekAbsolute(targetSeconds)
            showToast(AurefinStringsRuntime.current.player.toastSkippedPrefixFormat.format(seg.type.skipActionLabel))
            scheduleDebouncedProgressReport()
            pushTimelineImmediate(targetSeconds)
        }
        return true
    }

    fun dismissActiveSegment() {
        val seg = _uiState.value.activeSegment ?: return
        dismissedSegmentIds.add(seg.id)
        _uiState.update { it.copy(activeSegment = null) }
    }

    private fun clampSegmentSeekTarget(
        segment: JellyfinMediaSegment,
        positionSeconds: Double,
        durationSeconds: Double,
    ): Double {
        return if (segment.type == JellyfinMediaSegmentType.OUTRO && durationSeconds > 2.0) {
            minOf(segment.endSeconds, durationSeconds - 1.0).coerceAtLeast(positionSeconds)
        } else {
            segment.endSeconds
        }
    }

    private fun suppressCurrentSegmentsOfType(type: JellyfinMediaSegmentType, positionSeconds: Double) {
        val state = _uiState.value
        val activeMatches = state.mediaSegments.filter { it.type == type && it.contains(positionSeconds) }
        if (activeMatches.isNotEmpty()) {
            activeMatches.forEach { dismissedSegmentIds.add(it.id) }
            if (state.activeSegment?.type == type) {
                _uiState.update { it.copy(activeSegment = null) }
            }
            println(
                "[Aurefin][segment] action=suppressOnToggle type=$type pos=$positionSeconds " +
                    "ids=${activeMatches.joinToString(",") { it.id }}",
            )
        }
    }

    fun toggleAutoSkipIntro() {
        val next = !_uiState.value.autoSkipIntro
        val pos = mpvController.timeState.value.positionSeconds
        println(
            "[Aurefin][segment] action=toggleAutoSkipIntro next=$next pos=$pos " +
                "active=${_uiState.value.activeSegment?.type}",
        )
        if (next) {
            suppressCurrentSegmentsOfType(JellyfinMediaSegmentType.INTRO, pos)
        }
        _uiState.update { it.copy(autoSkipIntro = next) }
        persistPlayerPreferences()
        showToast(if (next) AurefinStringsRuntime.current.player.toastAutoSkipIntroOn else AurefinStringsRuntime.current.player.toastAutoSkipIntroOff)
        pokeOsd()
    }

    fun toggleAutoSkipOutro() {
        val next = !_uiState.value.autoSkipOutro
        val pos = mpvController.timeState.value.positionSeconds
        println(
            "[Aurefin][segment] action=toggleAutoSkipOutro next=$next pos=$pos " +
                "active=${_uiState.value.activeSegment?.type}",
        )
        if (next) {
            suppressCurrentSegmentsOfType(JellyfinMediaSegmentType.OUTRO, pos)
        }
        _uiState.update { it.copy(autoSkipOutro = next) }
        persistPlayerPreferences()
        showToast(if (next) AurefinStringsRuntime.current.player.toastAutoSkipOutroOn else AurefinStringsRuntime.current.player.toastAutoSkipOutroOff)
        pokeOsd()
    }

    fun toggleAutoPlayNextEpisode() {
        val next = !_uiState.value.autoPlayNextEpisode
        _uiState.update { it.copy(autoPlayNextEpisode = next) }
        if (!next) cancelNextEpisodeCountdown()
        persistPlayerPreferences()
        showToast(if (next) AurefinStringsRuntime.current.player.toastAutoPlayNextOn else AurefinStringsRuntime.current.player.toastAutoPlayNextOff)
        pokeOsd()
    }

    private fun persistPlayerPreferences() {
        val ui = _uiState.value
        val mpv = mpvController.state.value
        val prefs = PlayerPreferences(
            autoSkipIntro = ui.autoSkipIntro,
            autoSkipOutro = ui.autoSkipOutro,
            autoPlayNextEpisode = ui.autoPlayNextEpisode,
            subtitleDelaySeconds = mpv.subtitleDelaySeconds,
            subtitleScale = mpv.subtitleStyle.scale,
            subtitleVerticalPosition = mpv.subtitleStyle.verticalPosition,
            subtitleBackgroundAlpha = mpv.subtitleStyle.backgroundAlpha,
            aspectRatioModeCode = mpv.aspectRatioMode.shortCode,
            hdrComputePeak = mpv.hdrComputePeakEnabled,
            renderQualityModeCode = mpv.renderQualityMode.shortCode,
            transcodeCodecModeCode = ui.codecPreference.code,
            transcodeBitrateCode = ui.bitrateLimit.code,
        )
        scope.launch {
            runCatching { localStore.savePlayerPreferences(prefs) }
        }
    }

    fun adjustSubtitleDelay(deltaSeconds: Double) {
        val current = mpvController.state.value.subtitleDelaySeconds
        val next = ((current + deltaSeconds).coerceIn(-30.0, 30.0) * 10.0).roundToLong() / 10.0
        mpvController.setSubtitleDelay(next)
        persistPlayerPreferences()
        val label = if (next >= 0.0) String.format(Locale.US, "+%.1fs", next) else String.format(Locale.US, "%.1fs", next)
        showToast(AurefinStringsRuntime.current.player.toastSubDelayFormat.format(label))
        pokeOsd()
    }

    fun resetSubtitleDelay() {
        mpvController.setSubtitleDelay(0.0)
        persistPlayerPreferences()
        showToast(AurefinStringsRuntime.current.player.toastSubDelayReset)
        pokeOsd()
    }

    fun applySubtitleStyle(style: SubtitleStyle, label: String? = null) {
        val normalized = style.normalized()
        mpvController.setSubtitleStyle(
            scale = normalized.scale,
            verticalPosition = normalized.verticalPosition,
            backgroundAlpha = normalized.backgroundAlpha,
        )
        persistPlayerPreferences()
        if (!label.isNullOrBlank()) {
            showToast(AurefinStringsRuntime.current.player.toastSubStyleFormat.format(label))
        }
        pokeOsd()
    }

    fun setAspectRatioMode(mode: VideoAspectMode) {
        mpvController.setAspectRatioMode(mode)
        persistPlayerPreferences()
        showToast(AurefinStringsRuntime.current.player.toastAspectFormat.format(mode.displayLabel))
        pokeOsd()
    }

    fun cycleAspectRatioMode(): VideoAspectMode {
        val entries = VideoAspectMode.entries
        val current = mpvController.state.value.aspectRatioMode
        val next = entries[(entries.indexOf(current) + 1) % entries.size]
        setAspectRatioMode(next)
        return next
    }

    fun seekToPercent(percent: Int) {
        val duration = mpvController.timeState.value.durationSeconds
        if (duration <= 0.0) return
        val clamped = percent.coerceIn(0, 95)
        val target = duration * (clamped / 100.0)
        seekAbsolute(target)
        showToast(AurefinStringsRuntime.current.player.toastJumpPercentFormat.format(clamped, formatPlaybackTime(target)))
    }

    fun loadLocalSubtitle(path: String) {
        val trimmed = path.trim()
        if (trimmed.isEmpty()) return
        val fileName = trimmed.substringAfterLast('/').substringAfterLast('\\').ifBlank { AurefinStringsRuntime.current.player.localSubtitleFallbackName }
        mpvController.addExternalSubtitle(
            source = ExternalSubtitleSource(
                url = trimmed,
                title = fileName,
                language = null,
                isDefault = true,
            ),
            select = true,
        )
        showToast(AurefinStringsRuntime.current.player.toastLoadedSubFormat.format(fileName))
        pokeOsd()
    }

    fun pickAndLoadLocalSubtitle() {
        scope.launch {
            val selected = pickLocalSubtitleFile()
            if (selected != null) {
                loadLocalSubtitle(selected)
            }
        }
    }

    private suspend fun loadPlaybackPlan(
        launch: PlayerLaunchInput,
        overrideStartTicks: Long? = null,
        preset: PlaybackQualityPreset = _uiState.value.qualityPreset,
        codecPreference: PlaybackCodecPreference = _uiState.value.codecPreference,
        bitrateLimit: PlaybackBitrateLimit = _uiState.value.bitrateLimit,
        generation: Long = loadGeneration.get(),
    ) {
        val effectiveStartTicks = overrideStartTicks ?: launch.startPositionTicks
        val result = jellyfinClient.resolvePlaybackPlan(
            itemId = launch.itemId,
            mediaSourceId = launch.mediaSourceId,
            audioStreamIndex = launch.audioStreamIndex,
            subtitleStreamIndex = launch.subtitleStreamIndex,
            startPositionTicks = effectiveStartTicks,
            qualityPreset = preset,
            codecPreference = codecPreference,
            bitrateLimit = bitrateLimit,
        )
        val hwCaps = jellyfinClient.currentHardwareCapabilities()
        val hwSummary = hwCaps.summaryLabel()
        result.onSuccess { plan ->
            if (generation != loadGeneration.get() || _uiState.value.launch.itemId != launch.itemId) return@onSuccess
            println(
                "[Aurefin][playback] method=${plan.playMethod.displayLabel} container=${plan.streamContainer ?: "-"} " +
                    "codecPref=${codecPreference.code} bitrateLimit=${bitrateLimit.code} " +
                    "codec=${plan.videoCodec ?: "-"} reasons=${plan.transcodeReasons.joinToString(",").ifBlank { "none" }} " +
                    "hwCaps=$hwSummary",
            )
            val previousPlan = _uiState.value.plan
            if (previousPlan != null &&
                (previousPlan.itemId != plan.itemId || previousPlan.mediaSourceId != plan.mediaSourceId)
            ) {
                trickplayCache.clear()
            }
            _uiState.update {
                it.copy(
                    isLoadingPlan = false,
                    plan = plan,
                    qualityPreset = preset,
                    codecPreference = codecPreference,
                    bitrateLimit = bitrateLimit,
                    hardwareCapabilities = hwCaps,
                    hardwareCapabilitiesSummary = hwSummary,
                    errorMessage = null,
                )
            }
            val startSeconds = (effectiveStartTicks / 10_000_000.0).coerceAtLeast(0.0)
            val headers = buildMap {
                plan.authHeader?.let { put("Authorization", it) }
            }
            val externalSubs = plan.externalSubtitles.map { ext ->
                ExternalSubtitleSource(
                    url = ext.deliveryUrl,
                    title = ext.title,
                    language = ext.language,
                    isDefault = ext.isDefault,
                )
            }
            val disableSubs = launch.subtitleStreamIndex == null && plan.selectedSubtitleStreamIndex == null
            val isDirectPlay = plan.playMethod == JellyfinPlayMethod.DIRECT_PLAY
            val needsExternalFonts = !isDirectPlay && externalSubs.any {
                it.url.contains(".ass", ignoreCase = true) || it.url.contains(".ssa", ignoreCase = true)
            }
            val fontAttachments = if (needsExternalFonts) {
                plan.fontAttachments.map { f -> SubtitleFontAttachment(fileName = f.fileName, url = f.deliveryUrl) }
            } else {
                emptyList()
            }
            mpvController.loadMedia(
                MediaLoadOptions(
                    url = plan.streamUrl,
                    startSeconds = startSeconds,
                    httpHeaders = headers,
                    externalSubtitles = externalSubs,
                    fontAttachments = fontAttachments,
                    preferredAudioTrackOrder = if (isDirectPlay) {
                        plan.audioOrderForStreamIndex(plan.selectedAudioStreamIndex)
                    } else {
                        null
                    },
                    preferredSubtitleTrackOrder = if (isDirectPlay) {
                        plan.embeddedSubtitleOrderForStreamIndex(plan.selectedSubtitleStreamIndex)
                    } else {
                        null
                    },
                    disableSubtitles = disableSubs,
                ),
            )
            scheduleOsdAutoHide()
        }.onFailure { err ->
            if (generation != loadGeneration.get() || _uiState.value.launch.itemId != launch.itemId) return@onFailure
            _uiState.update {
                it.copy(
                    isLoadingPlan = false,
                    hardwareCapabilitiesSummary = hwSummary,
                    errorMessage = err.message ?: AurefinStringsRuntime.current.player.errorNoStreamUrl,
                    osdVisible = true,
                )
            }
        }
    }

    private fun onMediaLoaded() {
        val plan = _uiState.value.plan ?: return
        if (reportedStart.compareAndSet(false, true)) {
            val mpv = mpvController.state.value
            val posTicks = currentPositionTicks()
            scope.launch {
                jellyfinClient.reportPlaybackStart(
                    itemId = plan.itemId,
                    mediaSourceId = plan.mediaSourceId,
                    playSessionId = plan.playSessionId,
                    playMethod = plan.playMethod,
                    positionTicks = posTicks,
                    audioStreamIndex = plan.selectedAudioStreamIndex,
                    subtitleStreamIndex = plan.selectedSubtitleStreamIndex,
                    isPaused = !mpv.isPlaying,
                    isMuted = mpv.isMuted,
                    volumeLevel = mpv.volume.coerceIn(0, 100),
                )
            }
        }
        pushSmtcMetadata(currentLaunch)
        pushSmtcPlaybackState(mpvController.state.value)
        val t = mpvController.timeState.value
        if (t.durationSeconds > 0.0) {
            systemMediaControls.updateTimeline(SmtcTimeline(t.positionSeconds, t.durationSeconds), force = true)
        }
        startHeartbeatLoop()
        scheduleOsdAutoHide()
    }

    private fun handleSmtcCommand(command: SmtcCommand) {
        if (stopped.get()) return
        when (command) {
            SmtcCommand.Play -> {
                mpvController.setPaused(false)
                pokeOsd()
                scheduleDebouncedProgressReport()
            }

            SmtcCommand.Pause -> {
                mpvController.setPaused(true)
                pokeOsd()
                scheduleDebouncedProgressReport()
            }

            SmtcCommand.Stop -> {
                if (onRequestExit != null) {
                    onRequestExit.invoke()
                } else {
                    mpvController.setPaused(true)
                }
            }

            SmtcCommand.Next -> {
                if (!playNextEpisode()) {
                    seekRelative(+30.0)
                }
            }

            SmtcCommand.Previous -> {
                val pos = mpvController.timeState.value.positionSeconds
                if (pos > 5.0 || !playPreviousEpisode()) {
                    seekAbsolute(0.0)
                }
            }

            SmtcCommand.FastForward -> seekRelative(+15.0)
            SmtcCommand.Rewind -> seekRelative(-15.0)
            is SmtcCommand.SeekTo -> seekAbsolute(command.positionSeconds)
        }
    }

    private fun pushSmtcMetadata(launch: PlayerLaunchInput) {
        systemMediaControls.updateMetadata(
            SmtcMetadata(
                title = launch.title,
                subtitle = launch.subtitle?.takeIf { it.isNotBlank() } ?: "Aurefin",
                thumbnailUrl = launch.posterUrl,
            ),
        )
    }

    private fun pushSmtcPlaybackState(mpv: PlayerEngineState) {
        val status = when (mpv.status) {
            PlayerPlaybackStatus.PLAYING, PlayerPlaybackStatus.BUFFERING -> SmtcPlaybackStatus.PLAYING
            PlayerPlaybackStatus.PAUSED -> SmtcPlaybackStatus.PAUSED
            PlayerPlaybackStatus.LOADING -> SmtcPlaybackStatus.CHANGING
            PlayerPlaybackStatus.ENDED -> SmtcPlaybackStatus.STOPPED
            PlayerPlaybackStatus.IDLE, PlayerPlaybackStatus.ERROR -> SmtcPlaybackStatus.STOPPED
        }
        val ui = _uiState.value
        systemMediaControls.updatePlaybackState(
            SmtcPlaybackState(
                status = status,
                canNext = ui.hasNextEpisode,
                canPrevious = ui.hasPreviousEpisode,
                playbackRate = mpv.speed,
            ),
        )
    }

    private fun pushTimelineImmediate(positionSeconds: Double) {
        val dur = mpvController.timeState.value.durationSeconds
        if (dur > 0.0) {
            systemMediaControls.updateTimeline(SmtcTimeline(positionSeconds, dur), force = true)
        }
    }

    private fun startHeartbeatLoop() {
        if (heartbeatJob?.isActive == true) return
        heartbeatJob = scope.launch {
            while (isActive && !stopped.get()) {
                delay(HEARTBEAT_INTERVAL_MS)
                if (!stopped.get()) {
                    reportProgressNow(forceStop = false)
                }
            }
        }
    }

    private fun scheduleDebouncedProgressReport() {
        debouncedReportJob?.cancel()
        debouncedReportJob = scope.launch {
            delay(1_200L)
            if (!stopped.get()) {
                reportProgressNow(forceStop = false)
            }
        }
    }

    private suspend fun reportProgressNow(forceStop: Boolean) {
        val plan = _uiState.value.plan ?: return
        val posTicks = currentPositionTicks()
        val runtimeTicks = resolveRuntimeTicks(plan)
        val mpv = mpvController.state.value

        runCatching {
            localStore.updateItemPlaybackProgress(
                serverId = session.serverId,
                itemId = plan.itemId,
                positionTicks = posTicks,
                runtimeTicks = runtimeTicks,
            )
        }

        if (forceStop) {
            jellyfinClient.reportPlaybackStopped(
                itemId = plan.itemId,
                mediaSourceId = plan.mediaSourceId,
                playSessionId = plan.playSessionId,
                positionTicks = posTicks,
            )
        } else {
            jellyfinClient.reportPlaybackProgress(
                itemId = plan.itemId,
                mediaSourceId = plan.mediaSourceId,
                playSessionId = plan.playSessionId,
                playMethod = plan.playMethod,
                positionTicks = posTicks,
                audioStreamIndex = plan.selectedAudioStreamIndex,
                subtitleStreamIndex = plan.selectedSubtitleStreamIndex,
                isPaused = !mpv.isPlaying,
                isMuted = mpv.isMuted,
                volumeLevel = mpv.volume.coerceIn(0, 100),
            )
        }
    }


    fun togglePlayPause() {
        cancelNextEpisodeCountdown()
        mpvController.togglePlayPause()
        pokeOsd()
        scheduleDebouncedProgressReport()
    }

    fun seekAbsolute(seconds: Double) {
        cancelNextEpisodeCountdown()
        mpvController.seekAbsolute(seconds)
        pushTimelineImmediate(seconds)
        pokeOsd()
        scheduleDebouncedProgressReport()
    }

    fun seekRelative(deltaSeconds: Double) {
        cancelNextEpisodeCountdown()
        mpvController.seekRelative(deltaSeconds)
        val nextSec = (mpvController.timeState.value.positionSeconds + deltaSeconds).coerceAtLeast(0.0)
        pushTimelineImmediate(nextSec)
        val label = if (deltaSeconds > 0) AurefinStringsRuntime.current.player.toastSeekForwardFormat.format(deltaSeconds.toInt()) else AurefinStringsRuntime.current.player.toastSeekBackwardFormat.format((-deltaSeconds).toInt())
        showToast(label)
        pokeOsd()
        scheduleDebouncedProgressReport()
    }

    fun setVolume(volumePercent: Int) {
        val clamped = volumePercent.coerceIn(0, 200)
        mpvController.setVolume(clamped)
        if (mpvController.state.value.isMuted && clamped > 0) {
            mpvController.setMuted(false)
        }
        showToast(AurefinStringsRuntime.current.player.toastVolumeFormat.format(clamped))
        pokeOsd()
    }

    fun adjustVolume(delta: Int) {
        setVolume(mpvController.state.value.volume + delta)
    }

    fun toggleMute() {
        mpvController.toggleMute()
        val muted = mpvController.state.value.isMuted
        showToast(if (muted) AurefinStringsRuntime.current.player.toastMuted else AurefinStringsRuntime.current.player.toastVolumeFormat.format(mpvController.state.value.volume))
        pokeOsd()
    }

    fun toggleLoudnessBoost() {
        val next = !mpvController.state.value.loudnessBoostEnabled
        mpvController.setLoudnessBoost(next)
        showToast(if (next) AurefinStringsRuntime.current.player.toastLoudnessOn else AurefinStringsRuntime.current.player.toastLoudnessOff)
        pokeOsd()
    }

    fun setSpeed(speed: Double) {
        val clamped = speed.coerceIn(0.5, 2.5)
        mpvController.setSpeed(clamped)
        showToast(String.format(Locale.US, AurefinStringsRuntime.current.player.toastSpeedFormat, clamped))
        pokeOsd()
    }

    fun resetSpeed() {
        setSpeed(1.0)
    }

    fun stepSpeed(delta: Double) {
        val speeds = SPEED_PRESETS
        val current = mpvController.state.value.speed
        val nearestIdx = speeds.indices.minByOrNull { kotlin.math.abs(speeds[it] - current) } ?: 2
        val targetIdx = (nearestIdx + if (delta > 0) 1 else -1).coerceIn(0, speeds.lastIndex)
        setSpeed(speeds[targetIdx])
    }

    fun selectAudioTrack(trackId: Int) {
        mpvController.selectAudioTrack(trackId)
        val label = mpvController.trackState.value.audioTracks.firstOrNull { it.id == trackId }?.title
        showToast(AurefinStringsRuntime.current.player.toastAudioFormat.format(label ?: "#$trackId"))
        pokeOsd()
    }

    fun selectSubtitleTrack(trackId: Int?) {
        if (trackId != null) {
            lastSubtitleTrackId = trackId
        }
        mpvController.selectSubtitleTrack(trackId)
        val label = if (trackId == null) {
            AurefinStringsRuntime.current.player.toastSubOff
        } else {
            mpvController.trackState.value.subtitleTracks.firstOrNull { it.id == trackId }?.title ?: "#$trackId"
        }
        showToast(AurefinStringsRuntime.current.player.toastSubFormat.format(label))
        pokeOsd()
    }

    fun cycleSubtitleTrack() {
        val tracks = mpvController.trackState.value.subtitleTracks
        if (tracks.isEmpty()) {
            showToast(AurefinStringsRuntime.current.player.toastNoSubtitles)
            return
        }
        val activeId = mpvController.trackState.value.activeSubtitleId
        val nextId = if (activeId == null) {
            tracks.first().id
        } else {
            val idx = tracks.indexOfFirst { it.id == activeId }
            if (idx < 0 || idx == tracks.lastIndex) null else tracks[idx + 1].id
        }
        selectSubtitleTrack(nextId)
    }

    fun toggleSubtitlesEnabled() {
        val tracks = mpvController.trackState.value.subtitleTracks
        if (tracks.isEmpty()) {
            showToast(AurefinStringsRuntime.current.player.toastNoSubtitles)
            return
        }
        val activeId = mpvController.trackState.value.activeSubtitleId
        if (activeId != null) {
            lastSubtitleTrackId = activeId
            selectSubtitleTrack(null)
        } else {
            val restoreId = lastSubtitleTrackId?.takeIf { id -> tracks.any { it.id == id } }
                ?: tracks.firstOrNull { it.isDefault }?.id
                ?: tracks.first().id
            selectSubtitleTrack(restoreId)
        }
    }

    fun setHardwareDecodeMode(mode: HardwareDecodeMode) {
        mpvController.setHardwareDecodeMode(mode)
        showToast(AurefinStringsRuntime.current.player.toastHwdecFormat.format(mode.displayLabel))
        pokeOsd()
    }

    fun toggleHdrComputePeak() {
        val next = !mpvController.state.value.hdrComputePeakEnabled
        mpvController.setHdrComputePeak(next)
        persistPlayerPreferences()
        showToast(if (next) AurefinStringsRuntime.current.player.toastHdrPeakOn else AurefinStringsRuntime.current.player.toastHdrPeakOff)
        pokeOsd()
    }

    fun setRenderQualityMode(mode: DesktopRenderQualityMode) {
        mpvController.setRenderQualityMode(mode)
        persistPlayerPreferences()
        showToast(AurefinStringsRuntime.current.player.toastRenderPresetFormat.format(mode.displayLabel))
        pokeOsd()
    }

    fun toggleDrawer(tab: PlayerDrawerTab) {
        _uiState.update { current ->
            val next = if (current.activeDrawer == tab) null else tab
            current.copy(activeDrawer = next, showShortcutsHelp = false, osdVisible = true)
        }
        scheduleOsdAutoHide()
    }

    fun closeDrawer() {
        _uiState.update { it.copy(activeDrawer = null) }
        scheduleOsdAutoHide()
    }

    fun toggleStatsOverlay(isTouch: Boolean = false) {
        _uiState.update { current ->
            val next = !current.showStatsOverlay
            current.copy(showStatsOverlay = next)
        }
        val enabled = _uiState.value.showStatsOverlay
        mpvController.setStatsObservingEnabled(enabled)
        val toastText = when {
            !enabled -> AurefinStringsRuntime.current.player.toastStatsOff
            isTouch -> AurefinStringsRuntime.current.player.toastStatsOn
            else -> AurefinStringsRuntime.current.player.toastStatsOnHint
        }
        showToast(toastText)
        pokeOsd()
    }

    fun toggleShortcutsHelp() {
        _uiState.update { current ->
            val next = !current.showShortcutsHelp
            current.copy(
                showShortcutsHelp = next,
                activeDrawer = if (next) null else current.activeDrawer,
            )
        }
        pokeOsd()
    }

    fun closeShortcutsHelp() {
        if (_uiState.value.showShortcutsHelp) {
            _uiState.update { it.copy(showShortcutsHelp = false) }
            scheduleOsdAutoHide()
        }
    }

    fun setScrubbing(scrubbing: Boolean) {
        _uiState.update { it.copy(isScrubbing = scrubbing, osdVisible = true) }
        if (scrubbing) {
            osdHideJob?.cancel()
        } else {
            scheduleOsdAutoHide()
        }
    }

    fun setWindowDragging(dragging: Boolean) {
        if (isWindowDragging == dragging) return
        isWindowDragging = dragging
        if (dragging) {
            osdHideJob?.cancel()
        } else if (_uiState.value.osdVisible) {
            scheduleOsdAutoHide()
        }
    }

    /**
     * Fladder-style hover-lock: while the desktop cursor rests over interactive OSD zones
     * (top bar, center controls, bottom bar), pause auto-hide so controls never vanish mid-click.
     */
    fun setControlZoneHovered(zone: String, hovered: Boolean) {
        val changed = if (hovered) hoveredControlZones.add(zone) else hoveredControlZones.remove(zone)
        if (!changed) return
        if (hoveredControlZones.isNotEmpty()) {
            osdHideJob?.cancel()
        } else if (_uiState.value.osdVisible) {
            scheduleOsdAutoHide()
        }
    }

    fun clearControlHoverZones() {
        if (hoveredControlZones.isEmpty()) return
        hoveredControlZones.clear()
        if (_uiState.value.osdVisible) {
            scheduleOsdAutoHide()
        }
    }

    internal fun isHoveringControls(): Boolean = hoveredControlZones.isNotEmpty()

    fun pokeOsd() {
        if (_uiState.value.isScreenLocked) return
        if (!_uiState.value.osdVisible) {
            _uiState.update { it.copy(osdVisible = true) }
        }
        scheduleOsdAutoHide()
    }

    fun hideOsdImmediately(allowWhilePaused: Boolean = false) {
        if (_uiState.value.activeDrawer != null || _uiState.value.isScrubbing || _uiState.value.showShortcutsHelp) return
        if (!allowWhilePaused && !mpvController.state.value.isPlaying) return
        osdHideJob?.cancel()
        _uiState.update { it.copy(osdVisible = false) }
    }

    /**
     * Touch-mode single-tap toggle: closes drawer/help first, otherwise toggles OSD controls
     * cleanly (including hiding while paused so tablet viewers can inspect frames/subtitles).
     */
    fun toggleOsdFromTouch() {
        val ui = _uiState.value
        when {
            ui.isScreenLocked -> pokeUnlockButton()
            ui.showShortcutsHelp -> closeShortcutsHelp()
            ui.activeDrawer != null -> closeDrawer()
            ui.osdVisible -> hideOsdImmediately(allowWhilePaused = true)
            else -> pokeOsd()
        }
    }

    fun toggleScreenLock() {
        val nextLocked = !_uiState.value.isScreenLocked
        unlockButtonHideJob?.cancel()
        if (nextLocked) {
            osdHideJob?.cancel()
            _uiState.update {
                it.copy(
                    isScreenLocked = true,
                    osdVisible = false,
                    activeDrawer = null,
                    showShortcutsHelp = false,
                    lockUnlockButtonVisible = true,
                )
            }
            scheduleUnlockButtonAutoHide()
        } else {
            _uiState.update {
                it.copy(
                    isScreenLocked = false,
                    lockUnlockButtonVisible = false,
                    osdVisible = true,
                )
            }
            scheduleOsdAutoHide()
        }
    }

    fun pokeUnlockButton() {
        if (!_uiState.value.isScreenLocked) return
        _uiState.update { it.copy(lockUnlockButtonVisible = true) }
        scheduleUnlockButtonAutoHide()
    }

    private fun scheduleUnlockButtonAutoHide() {
        unlockButtonHideJob?.cancel()
        unlockButtonHideJob = scope.launch {
            delay(2_800L)
            if (!stopped.get()) {
                _uiState.update { it.copy(lockUnlockButtonVisible = false) }
            }
        }
    }

    // --- Silent touch-gesture methods: NEVER call pokeOsd() or showToast() so full control bars
    //     stay collapsed and ARM64 transparent window avoids 60fps AnimatedContent readbacks. ---

    fun setGestureHud(hud: PlayerGestureHud?) {
        if (_uiState.value.gestureHud != hud) {
            _uiState.update { it.copy(gestureHud = hud) }
        }
    }

    fun togglePlayPauseFromGesture() {
        cancelNextEpisodeCountdown()
        val willPlay = !mpvController.state.value.isPlaying
        mpvController.togglePlayPause()
        setGestureHud(PlayerGestureHud.PlayPausePulse(isNowPlaying = willPlay))
        scheduleDebouncedProgressReport()
    }

    fun seekAbsoluteFromGesture(seconds: Double) {
        cancelNextEpisodeCountdown()
        mpvController.seekAbsolute(seconds)
        pushTimelineImmediate(seconds)
        scheduleDebouncedProgressReport()
    }

    fun seekRelativeFromGesture(deltaSeconds: Double) {
        cancelNextEpisodeCountdown()
        mpvController.seekRelative(deltaSeconds)
        val nextSec = (mpvController.timeState.value.positionSeconds + deltaSeconds).coerceAtLeast(0.0)
        pushTimelineImmediate(nextSec)
        scheduleDebouncedProgressReport()
    }

    fun setVolumeFromGesture(volumePercent: Int) {
        val clamped = volumePercent.coerceIn(0, 150)
        mpvController.setVolume(clamped)
        if (mpvController.state.value.isMuted && clamped > 0) {
            mpvController.setMuted(false)
        }
    }

    fun setTempSpeedFromGesture(speed: Double) {
        mpvController.setSpeed(speed.coerceIn(0.5, 2.5))
    }

    fun shouldShowOsdControls(mpv: PlayerEngineState, ui: PlayerUiState): Boolean {
        if (ui.isScreenLocked) return false
        return ui.osdVisible ||
            ui.activeDrawer != null ||
            ui.isScrubbing ||
            ui.isLoadingPlan ||
            ui.errorMessage != null ||
            !mpv.isNativeAvailable ||
            mpv.status == PlayerPlaybackStatus.ERROR ||
            mpv.status == PlayerPlaybackStatus.ENDED
    }

    fun shouldKeepOsdVisible(
        mpv: PlayerEngineState,
        ui: PlayerUiState,
        useNativePassiveOsd: Boolean = false,
        firstFrameReady: Boolean = true,
    ): Boolean {
        if (!firstFrameReady && mpv.isNativeAvailable && ui.errorMessage == null && mpv.errorMessage == null) {
            return true
        }
        if (shouldShowOsdControls(mpv, ui) ||
            mpv.status == PlayerPlaybackStatus.LOADING ||
            mpv.isBuffering ||
            ui.showShortcutsHelp ||
            ui.activeSegment != null ||
            ui.nextEpisodeCountdownSeconds != null ||
            ui.lockUnlockButtonVisible
        ) {
            return true
        }
        if (useNativePassiveOsd) {
            return false
        }
        return ui.showStatsOverlay ||
            ui.toastMessage != null ||
            ui.gestureHud != null
    }

    /**
     * Returns true when the overlay window only displays passive feedback (gesture HUD / toast /
     * software brightness dim) and has no interactive controls on screen. Applying Win32
     * `WS_EX_TRANSPARENT | WS_EX_NOACTIVATE` in this state preserves continuous pointer capture
     * on `MpvRenderCanvas` throughout drags and long-presses.
     */
    fun shouldOverlayClickThrough(
        mpv: PlayerEngineState,
        ui: PlayerUiState,
        useNativePassiveOsd: Boolean = false,
    ): Boolean {
        if (shouldShowOsdControls(mpv, ui)) return false
        if ((!useNativePassiveOsd && ui.showStatsOverlay) || ui.showShortcutsHelp) return false
        if (ui.activeSegment != null || ui.nextEpisodeCountdownSeconds != null) return false
        if (ui.lockUnlockButtonVisible) return false
        return true
    }

    /**
     * Returns true when the desktop mouse cursor should be hidden over the video surface
     * (active playback with OSD controls, drawers, help, and unlock button all hidden).
     */
    fun shouldHideCursor(mpv: PlayerEngineState, ui: PlayerUiState): Boolean {
        if (!mpv.isPlaying) return false
        if (shouldShowOsdControls(mpv, ui)) return false
        if (ui.showShortcutsHelp || ui.lockUnlockButtonVisible) return false
        return true
    }

    fun handleBackPress(
        isFullscreen: Boolean,
        onToggleFullscreen: () -> Unit,
        onExitPlayer: () -> Unit,
        hideOsdOnBack: Boolean = true,
    ) {
        val ui = _uiState.value
        when (
            resolvePlayerBackAction(
                showShortcutsHelp = ui.showShortcutsHelp,
                hasActiveDrawer = ui.activeDrawer != null,
                hasCountdown = ui.nextEpisodeCountdownSeconds != null,
                isOsdVisible = ui.osdVisible && hideOsdOnBack,
                isFullscreen = isFullscreen,
                isScreenLocked = ui.isScreenLocked,
            )
        ) {
            PlayerBackAction.POKE_UNLOCK -> pokeUnlockButton()
            PlayerBackAction.CLOSE_HELP -> closeShortcutsHelp()
            PlayerBackAction.CLOSE_DRAWER -> closeDrawer()
            PlayerBackAction.CANCEL_COUNTDOWN -> cancelNextEpisodeCountdown()
            PlayerBackAction.HIDE_OSD -> _uiState.update { it.copy(osdVisible = false) }
            PlayerBackAction.EXIT_FULLSCREEN -> onToggleFullscreen()
            PlayerBackAction.EXIT_PLAYER -> onExitPlayer()
        }
    }

    fun handleKeyEvent(
        event: KeyEvent,
        isFullscreen: Boolean,
        onToggleFullscreen: () -> Unit,
        onExitPlayer: () -> Unit,
    ): Boolean {
        if (event.type != KeyEventType.KeyDown) return false
        if (_uiState.value.isScreenLocked) {
            // While screen lock is active, never let playback/navigation/back keys act or exit.
            return when (event.key) {
                Key.VolumeUp, Key.VolumeDown, Key.VolumeMute -> false
                else -> {
                    pokeUnlockButton()
                    true
                }
            }
        }
        return when (event.key) {
            Key.Spacebar, Key.K, Key.MediaPlayPause -> {
                togglePlayPause()
                true
            }

            Key.MediaPlay -> {
                mpvController.setPaused(false)
                pokeOsd()
                true
            }

            Key.MediaPause -> {
                mpvController.setPaused(true)
                pokeOsd()
                true
            }

            Key.MediaStop -> {
                onExitPlayer()
                true
            }

            Key.MediaFastForward -> {
                seekRelative(+10.0)
                true
            }

            Key.MediaRewind -> {
                seekRelative(-10.0)
                true
            }

            Key.DirectionLeft -> {
                val step = when {
                    event.isShiftPressed -> -30.0
                    event.isCtrlPressed -> -5.0
                    else -> -10.0
                }
                seekRelative(step)
                true
            }

            Key.DirectionRight -> {
                val step = when {
                    event.isShiftPressed -> 30.0
                    event.isCtrlPressed -> 5.0
                    else -> 10.0
                }
                seekRelative(step)
                true
            }

            Key.J -> {
                seekRelative(-10.0)
                true
            }

            Key.L -> {
                seekRelative(+10.0)
                true
            }

            Key.DirectionUp -> {
                adjustVolume(+5)
                true
            }

            Key.DirectionDown -> {
                adjustVolume(-5)
                true
            }

            Key.M -> {
                toggleMute()
                true
            }

            Key.F, Key.F11 -> {
                onToggleFullscreen()
                pokeOsd()
                true
            }

            Key.LeftBracket -> {
                stepSpeed(-1.0)
                true
            }

            Key.RightBracket -> {
                stepSpeed(+1.0)
                true
            }

            Key.Backspace -> {
                resetSpeed()
                true
            }

            Key.A, Key.S -> {
                toggleDrawer(PlayerDrawerTab.TRACKS)
                true
            }

            Key.C -> {
                cycleSubtitleTrack()
                true
            }

            Key.V -> {
                toggleSubtitlesEnabled()
                true
            }

            Key.N, Key.PageDown, Key.MediaNext -> {
                if (!playNextEpisode()) {
                    showToast(AurefinStringsRuntime.current.player.toastLastEpisode)
                }
                true
            }

            Key.P, Key.PageUp, Key.MediaPrevious -> {
                if (!playPreviousEpisode()) {
                    showToast(AurefinStringsRuntime.current.player.toastFirstEpisode)
                }
                true
            }

            Key.DirectionCenter -> {
                when {
                    _uiState.value.activeSegment != null -> skipActiveSegment()
                    _uiState.value.nextEpisodeCountdownSeconds != null -> playNextEpisode()
                    else -> {
                        togglePlayPause()
                        true
                    }
                }
            }

            Key.Enter, Key.NumPadEnter, Key.Tab -> {
                when {
                    _uiState.value.activeSegment != null -> skipActiveSegment()
                    _uiState.value.nextEpisodeCountdownSeconds != null -> playNextEpisode()
                    event.key == Key.Enter || event.key == Key.NumPadEnter -> {
                        togglePlayPause()
                        true
                    }
                    else -> false
                }
            }

            Key.I -> {
                toggleStatsOverlay()
                true
            }

            Key.H -> {
                toggleShortcutsHelp()
                true
            }

            Key.Slash -> {
                if (event.isShiftPressed) {
                    toggleShortcutsHelp()
                    true
                } else {
                    false
                }
            }

            Key.Z -> {
                cycleAspectRatioMode()
                true
            }

            Key.B -> {
                if (_uiState.value.chapters.isNotEmpty()) {
                    toggleDrawer(PlayerDrawerTab.CHAPTERS)
                } else {
                    showToast(AurefinStringsRuntime.current.player.toastNoChapters)
                }
                true
            }

            Key.G -> {
                if (_uiState.value.launch.episodeQueue.size > 1) {
                    toggleDrawer(PlayerDrawerTab.QUEUE)
                } else {
                    showToast(AurefinStringsRuntime.current.player.toastQueueSingleItem)
                }
                true
            }

            Key.Comma -> {
                seekRelative(-1.0)
                true
            }

            Key.Period -> {
                seekRelative(+1.0)
                true
            }

            Key.Zero -> {
                if (!event.isCtrlPressed) {
                    seekToPercent(0)
                    true
                } else {
                    false
                }
            }

            Key.One -> if (!event.isCtrlPressed) { seekToPercent(10); true } else false
            Key.Two -> if (!event.isCtrlPressed) { seekToPercent(20); true } else false
            Key.Three -> if (!event.isCtrlPressed) { seekToPercent(30); true } else false
            Key.Four -> if (!event.isCtrlPressed) { seekToPercent(40); true } else false
            Key.Five -> if (!event.isCtrlPressed) { seekToPercent(50); true } else false
            Key.Six -> if (!event.isCtrlPressed) { seekToPercent(60); true } else false
            Key.Seven -> if (!event.isCtrlPressed) { seekToPercent(70); true } else false
            Key.Eight -> if (!event.isCtrlPressed) { seekToPercent(80); true } else false
            Key.Nine -> if (!event.isCtrlPressed) { seekToPercent(90); true } else false

            Key.Escape, Key.Back -> {
                handleBackPress(
                    isFullscreen = isFullscreen,
                    onToggleFullscreen = onToggleFullscreen,
                    onExitPlayer = onExitPlayer,
                    hideOsdOnBack = event.key == Key.Back,
                )
                true
            }

            else -> false
        }
    }

    fun stop() {
        if (!stopped.compareAndSet(false, true)) return
        loadGeneration.incrementAndGet()
        prefsInitJob?.cancel()
        chaptersJob?.cancel()
        segmentsJob?.cancel()
        playbackLoadJob?.cancel()
        osdHideJob?.cancel()
        toastHideJob?.cancel()
        unlockButtonHideJob?.cancel()
        debouncedReportJob?.cancel()
        heartbeatJob?.cancel()
        eventCollectorJob?.cancel()
        stateSyncJob?.cancel()
        firstFrameJob?.cancel()
        timeSyncJob?.cancel()
        nextEpisodeCountdownJob?.cancel()
        mpvController.setStatsObservingEnabled(false)

        val plan = _uiState.value.plan
        val finalPosTicks = currentPositionTicks()
        val runtimeTicks = plan?.let { resolveRuntimeTicks(it) } ?: 0L

        systemMediaControls.clear()
        trickplayCache.clear()
        mpvController.stop()
        mpvController.detachSurface()

        if (plan != null) {
            // If the session scope was already cancelled (e.g. sign-out tears down bgScope before
            // the player leaves composition), a launch on it would silently never run — fall back
            // to a one-shot IO scope so the final "stopped" report still reaches the server.
            val reportScope = if (scope.isActive) scope else CoroutineScope(SupervisorJob() + Dispatchers.IO)
            reportScope.launch {
                withContext(NonCancellable) {
                    runCatching {
                        localStore.updateItemPlaybackProgress(
                            serverId = session.serverId,
                            itemId = plan.itemId,
                            positionTicks = finalPosTicks,
                            runtimeTicks = runtimeTicks,
                        )
                    }
                    runCatching {
                        jellyfinClient.reportPlaybackStopped(
                            itemId = plan.itemId,
                            mediaSourceId = plan.mediaSourceId,
                            playSessionId = plan.playSessionId,
                            positionTicks = finalPosTicks,
                        )
                    }
                }
            }
        }
    }

    private fun scheduleOsdAutoHide() {
        osdHideDeadlineMs = System.currentTimeMillis() + OSD_AUTO_HIDE_MS
        if (osdHideJob?.isActive == true) return
        osdHideJob = scope.launch {
            while (isActive && !stopped.get()) {
                val remaining = osdHideDeadlineMs - System.currentTimeMillis()
                if (remaining <= 0L) break
                delay(remaining)
            }
            val ui = _uiState.value
            val mpv = mpvController.state.value
            val canHide = mpv.isNativeAvailable &&
                mpv.isPlaying &&
                !isWindowDragging &&
                hoveredControlZones.isEmpty() &&
                !ui.isLoadingPlan &&
                ui.errorMessage == null &&
                ui.activeDrawer == null &&
                !ui.showShortcutsHelp &&
                !ui.isScrubbing
            if (canHide) {
                hoveredControlZones.clear()
                _uiState.update { it.copy(osdVisible = false) }
            }
        }
    }

    private fun showToast(message: String) {
        _uiState.update { it.copy(toastMessage = message) }
        toastHideJob?.cancel()
        toastHideJob = scope.launch {
            delay(1_400L)
            _uiState.update { it.copy(toastMessage = null) }
        }
    }

    private fun currentPositionTicks(): Long {
        val posSec = mpvController.timeState.value.positionSeconds
        return (posSec.coerceAtLeast(0.0) * 10_000_000.0).roundToLong()
    }

    private fun resolveRuntimeTicks(plan: JellyfinPlaybackPlan): Long {
        val mpvDurSec = mpvController.timeState.value.durationSeconds
        return if (mpvDurSec > 0.0) {
            (mpvDurSec * 10_000_000.0).roundToLong()
        } else {
            plan.runtimeTicks
        }
    }

    companion object {
        private const val HEARTBEAT_INTERVAL_MS = 10_000L
        private const val OSD_AUTO_HIDE_MS = 3_000L
        private const val NEXT_EPISODE_COUNTDOWN_SECONDS = 5
        val SPEED_PRESETS: List<Double> = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 1.75, 2.0)
    }
}

enum class PlayerBackAction {
    POKE_UNLOCK,
    CLOSE_HELP,
    CLOSE_DRAWER,
    CANCEL_COUNTDOWN,
    HIDE_OSD,
    EXIT_FULLSCREEN,
    EXIT_PLAYER,
}

/**
 * Pure priority resolver for Back / Escape during playback (TV remote + desktop keyboard + Android Back):
 * screen lock -> shortcuts help -> drawer -> countdown -> OSD (on Back) -> fullscreen -> exit player.
 */
fun resolvePlayerBackAction(
    showShortcutsHelp: Boolean,
    hasActiveDrawer: Boolean,
    hasCountdown: Boolean,
    isOsdVisible: Boolean,
    isFullscreen: Boolean,
    isScreenLocked: Boolean = false,
): PlayerBackAction = when {
    isScreenLocked -> PlayerBackAction.POKE_UNLOCK
    showShortcutsHelp -> PlayerBackAction.CLOSE_HELP
    hasActiveDrawer -> PlayerBackAction.CLOSE_DRAWER
    hasCountdown -> PlayerBackAction.CANCEL_COUNTDOWN
    isOsdVisible -> PlayerBackAction.HIDE_OSD
    isFullscreen -> PlayerBackAction.EXIT_FULLSCREEN
    else -> PlayerBackAction.EXIT_PLAYER
}
