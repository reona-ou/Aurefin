package dev.aurefin.core.player.android

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Typeface
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.view.SurfaceView
import android.view.View
import androidx.media3.common.C
import androidx.media3.common.ColorInfo
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.extractor.DefaultExtractorsFactory
import io.github.peerless2012.ass.media.AssHandler
import io.github.peerless2012.ass.media.kt.withAssMkvSupport
import io.github.peerless2012.ass.media.kt.withAssSupport
import io.github.peerless2012.ass.media.parser.AssSubtitleParserFactory
import io.github.peerless2012.ass.media.type.AssRenderType
import android.os.SystemClock
import dev.aurefin.core.player.AurefinPlayerController
import dev.aurefin.core.player.ExternalSubtitleSource
import dev.aurefin.core.player.HardwareDecodeMode
import dev.aurefin.core.player.MediaLoadOptions
import dev.aurefin.core.player.PlayerI18n
import dev.aurefin.core.player.PlayerEngineState
import dev.aurefin.core.player.PlayerEvent
import dev.aurefin.core.player.PlayerPlaybackStatus
import dev.aurefin.core.player.PlayerStatsState
import dev.aurefin.core.player.PlayerTimeState
import dev.aurefin.core.player.PlayerTrack
import dev.aurefin.core.player.PlayerTrackState
import dev.aurefin.core.player.PlayerTrackType
import dev.aurefin.core.player.SubtitleFontAttachment
import dev.aurefin.core.player.SubtitleStyle
import dev.aurefin.core.player.VideoAspectMode
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Computes actual media bitrate (bps) for a completed HLS/DASH segment using its media timeline
 * duration rather than network download time, so burst LAN throughput does not skew the reading.
 * Ignores tiny trailing fragments (< 500 ms) and implausible outliers.
 */
internal fun computeSegmentBitrateBps(
    bytesLoaded: Long,
    mediaStartTimeMs: Long,
    mediaEndTimeMs: Long,
    minDurationMs: Long = 500L,
): Long {
    if (bytesLoaded <= 0L) return 0L
    if (mediaStartTimeMs == C.TIME_UNSET || mediaEndTimeMs == C.TIME_UNSET) return 0L
    val durationMs = mediaEndTimeMs - mediaStartTimeMs
    if (durationMs < minDurationMs) return 0L
    val bps = (bytesLoaded.toDouble() * 8.0 * 1000.0) / durationMs.toDouble()
    val rounded = bps.toLong()
    return rounded.takeIf { it in 1_000L..500_000_000L } ?: 0L
}

/**
 * Lightweight style span extracted from Android [Spanned] subtitle text so bilingual / styled
 * ASS cues keep their color, weight, italic, underline, and relative size distinctions.
 */
data class AndroidSubtitleSpan(
    val start: Int,
    val end: Int,
    val argbColor: Int? = null,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val relativeSize: Float? = null,
)

enum class AndroidSubtitleRegion {
    TOP,
    CENTER,
    BOTTOM,
}

/**
 * Lightweight Media3-free subtitle cue snapshot consumed by the Android Compose overlay.
 * Supports both text subtitles (SRT / VTT / ASS / SSA) and bitmap subtitles (PGS / VobSub).
 */
data class AndroidSubtitleCue(
    val text: String? = null,
    val bitmap: Bitmap? = null,
    val positionFraction: Float? = null,
    val lineFraction: Float? = null,
    val sizeFraction: Float? = null,
    val spans: List<AndroidSubtitleSpan> = emptyList(),
) {
    val region: AndroidSubtitleRegion
        get() = when {
            lineFraction != null && lineFraction < 0.35f -> AndroidSubtitleRegion.TOP
            lineFraction != null && lineFraction <= 0.65f -> AndroidSubtitleRegion.CENTER
            else -> AndroidSubtitleRegion.BOTTOM
        }
}

private val ASS_OVERRIDE_TAG_REGEX = Regex("""\{[^}]*\}""")
private val MULTI_BLANK_LINE_REGEX = Regex("""\n{3,}""")

/**
 * Normalizes raw subtitle cue text (ASS `\N`/`\n`/`\h`, leftover `{...}` override tags, excess blanks).
 */
fun cleanSubtitleCueText(raw: String): String {
    if (raw.isEmpty()) return ""
    return raw
        .replace("\\N", "\n")
        .replace("\\n", "\n")
        .replace("\\h", " ")
        .replace(ASS_OVERRIDE_TAG_REGEX, "")
        .replace(MULTI_BLANK_LINE_REGEX, "\n\n")
        .lines()
        .map { it.trim() }
        .dropWhile { it.isEmpty() }
        .dropLastWhile { it.isEmpty() }
        .joinToString("\n")
}

/**
 * Deduplicates twin-layer ASS effect cues (same text at nearly identical vertical positions) and
 * orders cues top-to-bottom by [AndroidSubtitleCue.lineFraction] so bilingual tracks keep the
 * intended upper/lower ordering and top-aligned notes/lyrics stay at the top.
 */
fun normalizeAndOrderSubtitleCues(cues: List<AndroidSubtitleCue>): List<AndroidSubtitleCue> {
    if (cues.isEmpty()) return emptyList()
    val cleaned = cues.mapNotNull { cue ->
        if (cue.bitmap != null) {
            cue
        } else {
            val raw = cue.text ?: return@mapNotNull null
            val norm = cleanSubtitleCueText(raw)
            if (norm.isBlank()) return@mapNotNull null
            // Keep spans only when text length stayed intact (no stripped tags shifting offsets).
            val safeSpans = if (norm == raw) cue.spans else emptyList()
            cue.copy(text = norm, spans = safeSpans)
        }
    }
    val deduped = mutableListOf<AndroidSubtitleCue>()
    for (candidate in cleaned) {
        if (candidate.bitmap != null) {
            deduped.add(candidate)
            continue
        }
        val duplicateIndex = deduped.indexOfFirst { existing ->
            existing.bitmap == null &&
                existing.text == candidate.text &&
                (
                    existing.lineFraction == null ||
                        candidate.lineFraction == null ||
                        kotlin.math.abs(existing.lineFraction - candidate.lineFraction) < 0.03f
                    )
        }
        if (duplicateIndex < 0) {
            deduped.add(candidate)
        } else if (deduped[duplicateIndex].spans.isEmpty() && candidate.spans.isNotEmpty()) {
            deduped[duplicateIndex] = candidate
        }
    }
    return deduped.sortedWith(
        compareBy<AndroidSubtitleCue>(
            { it.lineFraction ?: 0.95f },
            { it.positionFraction ?: 0.5f },
        ),
    )
}

private fun extractSpans(text: CharSequence): List<AndroidSubtitleSpan> {
    if (text !is Spanned) return emptyList()
    val len = text.length
    val spans = mutableListOf<AndroidSubtitleSpan>()
    for (s in text.getSpans(0, len, ForegroundColorSpan::class.java)) {
        val start = text.getSpanStart(s).coerceIn(0, len)
        val end = text.getSpanEnd(s).coerceIn(start, len)
        if (end > start) spans.add(AndroidSubtitleSpan(start, end, argbColor = s.foregroundColor))
    }
    for (s in text.getSpans(0, len, StyleSpan::class.java)) {
        val start = text.getSpanStart(s).coerceIn(0, len)
        val end = text.getSpanEnd(s).coerceIn(start, len)
        if (end > start) {
            val bold = s.style == Typeface.BOLD || s.style == Typeface.BOLD_ITALIC
            val italic = s.style == Typeface.ITALIC || s.style == Typeface.BOLD_ITALIC
            spans.add(AndroidSubtitleSpan(start, end, bold = bold, italic = italic))
        }
    }
    for (s in text.getSpans(0, len, UnderlineSpan::class.java)) {
        val start = text.getSpanStart(s).coerceIn(0, len)
        val end = text.getSpanEnd(s).coerceIn(start, len)
        if (end > start) spans.add(AndroidSubtitleSpan(start, end, underline = true))
    }
    for (s in text.getSpans(0, len, RelativeSizeSpan::class.java)) {
        val start = text.getSpanStart(s).coerceIn(0, len)
        val end = text.getSpanEnd(s).coerceIn(start, len)
        if (end > start && s.sizeChange > 0f) {
            spans.add(AndroidSubtitleSpan(start, end, relativeSize = s.sizeChange.coerceIn(0.6f, 2.0f)))
        }
    }
    return spans
}

/**
 * Android Media3 (ExoPlayer) implementation of [AurefinPlayerController].
 *
 * Designed for Android TV (default) and tablets:
 * - Binds directly to a [SurfaceView] (zero CPU frame copy).
 * - Applies `Surface.setFrameRate` when video frame rate is known.
 * - Supports HTTP headers, external subtitles, audio/subtitle track switching, speed, volume,
 *   and [VideoAspectMode] layout scaling.
 */
data class Media3BufferConfig(
    val targetBufferBytes: Int = 32 * 1024 * 1024,
    val minBufferMs: Int = 15_000,
    val maxBufferMs: Int = 30_000,
    val bufferForPlaybackMs: Int = 2_000,
    val bufferForPlaybackAfterRebufferMs: Int = 4_000,
    val maxAssFontBytes: Long = 32L * 1024L * 1024L,
)

class Media3PlayerController(
    private val appContext: Context,
    private val httpClient: OkHttpClient = OkHttpClient(),
    private val bufferConfig: Media3BufferConfig = Media3BufferConfig(),
) : AurefinPlayerController {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager: AudioManager? =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    @Volatile
    private var loudnessEnhancer: LoudnessEnhancer? = null
    @Volatile
    private var loudnessEnhancerSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    @Volatile
    private var updatingSystemVolume: Boolean = false
    private val volumeChangedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (updatingSystemVolume) return
            val stream = intent?.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) ?: -1
            if (stream != AudioManager.STREAM_MUSIC) return
            val sysPercent = readSystemVolumePercent() ?: return
            val prev = _state.value
            if (prev.volume != sysPercent || prev.isMuted && sysPercent > 0) {
                _state.update { it.copy(volume = sysPercent, isMuted = if (sysPercent > 0) false else it.isMuted) }
                onMain { applyAudioVolumeToPlayer(exoPlayer, sysPercent, muted = sysPercent == 0, syncSystemStream = false) }
            }
        }
    }
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mediaLoadGen = AtomicInteger(0)
    private val loadedFontUrls = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val _state = MutableStateFlow(
        PlayerEngineState(
            isReady = true,
            isNativeAvailable = true,
            status = PlayerPlaybackStatus.IDLE,
            backendName = "media3-exoplayer",
            volume = readSystemVolumePercent() ?: 100,
        ),
    )
    override val state: StateFlow<PlayerEngineState> = _state.asStateFlow()

    init {
        runCatching {
            appContext.registerReceiver(
                volumeChangedReceiver,
                IntentFilter("android.media.VOLUME_CHANGED_ACTION"),
                Context.RECEIVER_EXPORTED,
            )
        }
    }

    fun readSystemVolumePercent(): Int? {
        val am = audioManager ?: return null
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return null
        val current = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
        return ((current * 100f) / max).roundToInt().coerceIn(0, 100)
    }

    fun syncVolumeFromSystemIfNotBoosted(): Int {
        val current = _state.value.volume
        if (current > 100) return current
        val sys = readSystemVolumePercent() ?: return current
        if (sys != current) {
            _state.update { it.copy(volume = sys) }
        }
        return sys
    }

    private val _timeState = MutableStateFlow(PlayerTimeState())
    override val timeState: StateFlow<PlayerTimeState> = _timeState.asStateFlow()

    private val _trackState = MutableStateFlow(PlayerTrackState())
    override val trackState: StateFlow<PlayerTrackState> = _trackState.asStateFlow()

    private val _statsState = MutableStateFlow(PlayerStatsState())
    override val statsState: StateFlow<PlayerStatsState> = _statsState.asStateFlow()

    private val _subtitleCues = MutableStateFlow<List<AndroidSubtitleCue>>(emptyList())
    val subtitleCues: StateFlow<List<AndroidSubtitleCue>> = _subtitleCues.asStateFlow()

    private val _hasActiveAssSubtitle = MutableStateFlow(false)
    val hasActiveAssSubtitle: StateFlow<Boolean> = _hasActiveAssSubtitle.asStateFlow()

    private val _events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 16)
    override val events: SharedFlow<PlayerEvent> = _events.asSharedFlow()

    @Volatile
    private var exoPlayer: ExoPlayer? = null

    @Volatile
    private var assHandler: AssHandler? = null

    @Volatile
    private var assParserFactory: AssSubtitleParserFactory? = null

    @Volatile
    private var activeSubtitleIsAss: Boolean = false

    private fun setActiveSubtitleIsAss(active: Boolean) {
        activeSubtitleIsAss = active
        _hasActiveAssSubtitle.value = active
    }

    @Volatile
    private var attachedSurfaceView: SurfaceView? = null

    @Volatile
    private var statsObservingEnabled: Boolean = false

    private var trackMappings = mutableMapOf<Int, Pair<androidx.media3.common.TrackGroup, Int>>()
    private var lastReportedFps: Float = 0f
    private var currentHeaders: Map<String, String> = emptyMap()
    private var lastLoadOptions: MediaLoadOptions? = null
    private val extraExternalSubtitles = mutableListOf<ExternalSubtitleSource>()
    private var pendingDisableSubtitles: Boolean = false
    private var pendingPreferredAudioOrder: Int? = null
    private var pendingPreferredSubtitleOrder: Int? = null
    private var pendingTrackSelectionApply: Boolean = false
    private var statsTickCount: Int = 0
    private var lastRenderedBufferCount: Int = 0
    private var lastRenderedSampleTimeMs: Long = 0L
    private var estimatedRenderFps: Double = 0.0
    @Volatile
    private var measuredVideoBitrateBps: Long = 0L
    @Volatile
    private var measuredAudioBitrateBps: Long = 0L
    @Volatile
    private var measuredMuxedBitrateBps: Long = 0L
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
                statsTickCount++
                if (statsObservingEnabled && statsTickCount % 2 == 0) {
                    refreshStats(player)
                } else if (statsTickCount % 8 == 0) {
                    refreshStats(player)
                }
            }
            mainHandler.postDelayed(this, 250L)
        }
    }

    override fun setStatsObservingEnabled(enabled: Boolean) {
        statsObservingEnabled = enabled
        if (enabled) {
            onMain {
                exoPlayer?.let { refreshStats(it) }
            }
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

    /**
     * Creates a native libass [BottomAwareAssSubtitleView] bound to this controller's [AssHandler].
     * Renders full ASS/SSA effects and MKV-embedded fonts while lifting only bottom-region
     * dialogue clusters when the OSD opens (keeping top/center/positioned ASS anchored).
     */
    fun createAssSubtitleView(context: Context): BottomAwareAssSubtitleView {
        val handler = ensureAssHandler()
        return BottomAwareAssSubtitleView(context, handler)
    }

    private fun ensureAssHandler(): AssHandler {
        assHandler?.let { return it }
        val handler = AssHandler(renderType = AssRenderType.OVERLAY_CANVAS)
        assHandler = handler
        assParserFactory = AssSubtitleParserFactory(handler)
        return handler
    }

    private fun createAssMediaSourceFactory(
        httpHeaders: Map<String, String>,
    ): DefaultMediaSourceFactory {
        val handler = ensureAssHandler()
        val parserFactory = assParserFactory ?: AssSubtitleParserFactory(handler).also { assParserFactory = it }
        val dataSourceFactory = OkHttpDataSource.Factory(httpClient)
            .setDefaultRequestProperties(httpHeaders)
        val extractorsFactory = DefaultExtractorsFactory()
            .withAssMkvSupport(parserFactory, handler)
        return DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory)
            .setSubtitleParserFactory(parserFactory)
    }

    override fun detachSurface() {
        mediaLoadGen.incrementAndGet()
        onMain {
            mainHandler.removeCallbacks(positionTicker)
            val sv = attachedSurfaceView
            attachedSurfaceView = null
            if (sv != null) {
                exoPlayer?.clearVideoSurfaceView(sv)
            }
            // Release ExoPlayer buffer pool, MediaCodec decoders, and libass OpenGL/font state
            // when leaving PlayerScreen so Android does not retain 60-150+ MB while browsing.
            releasePlaybackResourcesOnMain()
        }
    }

    private fun releasePlaybackResourcesOnMain() {
        _subtitleCues.value = emptyList()
        setActiveSubtitleIsAss(false)
        trackMappings.clear()
        extraExternalSubtitles.clear()
        lastLoadOptions = null
        synchronized(loadedFontUrls) { loadedFontUrls.clear() }
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        loudnessEnhancerSessionId = C.AUDIO_SESSION_ID_UNSET
        runCatching { exoPlayer?.release() }
        exoPlayer = null
        runCatching { assHandler?.release() }
        assHandler = null
        assParserFactory = null
        _timeState.value = PlayerTimeState()
        _trackState.value = PlayerTrackState()
        _statsState.value = PlayerStatsState()
        _state.update {
            it.copy(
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
        onMain {
            currentHeaders = options.httpHeaders
            lastLoadOptions = options
            extraExternalSubtitles.clear()
            pendingDisableSubtitles = options.disableSubtitles
            pendingPreferredAudioOrder = options.preferredAudioTrackOrder
            pendingPreferredSubtitleOrder = options.preferredSubtitleTrackOrder
            pendingTrackSelectionApply = true
            lastRenderedBufferCount = 0
            lastRenderedSampleTimeMs = 0L
            estimatedRenderFps = 0.0
            measuredVideoBitrateBps = 0L
            measuredAudioBitrateBps = 0L
            measuredMuxedBitrateBps = 0L
            _subtitleCues.value = emptyList()

            val player = ensurePlayer()
            // Apply subtitle enabled/disabled flag upfront so tracks initialize cleanly.
            player.trackSelectionParameters = player.trackSelectionParameters
                .buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, options.disableSubtitles)
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                .build()

            val mediaItem = buildMediaItem(options, extraExternalSubtitles)
            val mediaSourceFactory = createAssMediaSourceFactory(options.httpHeaders)
            val gen = mediaLoadGen.incrementAndGet()
            val startPosMs = (options.startSeconds * 1000.0).toLong().coerceAtLeast(0L)

            setActiveSubtitleIsAss(false)
            _state.update {
                it.copy(
                    status = PlayerPlaybackStatus.LOADING,
                    isBuffering = true,
                    errorMessage = null,
                )
            }

            val pendingFonts = if (!options.disableSubtitles) {
                options.fontAttachments.filter { it.url.isNotBlank() && it.url !in loadedFontUrls }
            } else {
                emptyList()
            }

            val startPlayback = {
                if (mediaLoadGen.get() == gen && exoPlayer === player) {
                    player.setMediaSource(
                        mediaSourceFactory.createMediaSource(mediaItem),
                        startPosMs,
                    )
                    player.prepare()
                    player.playWhenReady = true
                }
            }

            if (pendingFonts.isNotEmpty()) {
                val handler = ensureAssHandler()
                ioScope.launch {
                    preloadFontsIntoLibass(handler, pendingFonts, options.httpHeaders)
                    onMain { startPlayback() }
                }
            } else {
                startPlayback()
            }
        }
    }

    private suspend fun preloadFontsIntoLibass(
        handler: AssHandler,
        fonts: List<SubtitleFontAttachment>,
        httpHeaders: Map<String, String>,
    ) {
        val maxTotalBytes = bufferConfig.maxAssFontBytes.coerceAtLeast(4L * 1024L * 1024L)
        val totalBytes = AtomicLong(0L)
        val loadedCount = AtomicInteger(0)
        val semaphore = Semaphore(4)
        withTimeoutOrNull(4_500L) {
            fonts.map { font ->
                ioScope.async {
                    semaphore.withPermit {
                        if (totalBytes.get() >= maxTotalBytes) return@withPermit
                        runCatching {
                            val reqBuilder = Request.Builder().url(font.url)
                            for ((k, v) in httpHeaders) reqBuilder.header(k, v)
                            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                                if (!resp.isSuccessful) return@use
                                val body = resp.body ?: return@use
                                val contentLength = body.contentLength()
                                if (contentLength > 24L * 1024L * 1024L) return@use
                                val bytes = body.bytes()
                                if (bytes.isEmpty()) return@use
                                val newTotal = totalBytes.addAndGet(bytes.size.toLong())
                                if (newTotal <= maxTotalBytes) {
                                    // Add directly to Ass instance BEFORE createRender()/ass_set_fonts() runs
                                    // (AssHandler.addFont queues into pendingFonts which is flushed AFTER createRender()).
                                    synchronized(handler) {
                                        if (handler.render == null) {
                                            handler.ass.addFont(font.fileName, bytes)
                                        } else {
                                            handler.addFont(font.fileName, bytes)
                                        }
                                    }
                                    synchronized(loadedFontUrls) { loadedFontUrls.add(font.url) }
                                    val idx = loadedCount.incrementAndGet()
                                    if (idx <= 5) {
                                        Log.i("AurefinFonts", "  font[$idx]: ${font.fileName} (${bytes.size / 1024} KB)")
                                    }
                                }
                            }
                        }
                    }
                }
            }.awaitAll()
        }
        Log.i("AurefinFonts", "Preloaded ${loadedCount.get()}/${fonts.size} font attachment(s) into libass (${totalBytes.get() / 1024} KB)")
    }

    private fun buildMediaItem(
        options: MediaLoadOptions,
        extraSubs: List<ExternalSubtitleSource>,
    ): MediaItem {
        val mergedSubs = options.externalSubtitles + extraSubs
        val subtitleConfigs = mergedSubs.mapIndexed { index, sub ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                // ass-media keys tracks by Format.id and calls checkNotNull(format.id) in createTrack().
                .setId("ext-sub-$index")
                .setMimeType(guessSubtitleMime(sub.url))
                .setLanguage(sub.language)
                .setLabel(sub.title)
                .setSelectionFlags(if (sub.isDefault) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
        return MediaItem.Builder()
            .setUri(options.url)
            .setMediaMetadata(pendingMediaMetadata)
            .setSubtitleConfigurations(subtitleConfigs)
            .build()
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
            _subtitleCues.value = emptyList()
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
        _state.update { it.copy(volume = clamped) }
        onMain {
            applyAudioVolumeToPlayer(
                player = exoPlayer,
                volumePercent = clamped,
                muted = _state.value.isMuted,
                syncSystemStream = true,
            )
        }
    }

    override fun setMuted(muted: Boolean) {
        _state.update { it.copy(isMuted = muted) }
        onMain {
            applyAudioVolumeToPlayer(
                player = exoPlayer,
                volumePercent = _state.value.volume,
                muted = muted,
                syncSystemStream = false,
            )
        }
    }

    override fun toggleMute() {
        setMuted(!_state.value.isMuted)
    }

    override fun setLoudnessBoost(enabled: Boolean) {
        _state.update { it.copy(loudnessBoostEnabled = enabled) }
        onMain {
            applyAudioVolumeToPlayer(
                player = exoPlayer,
                volumePercent = _state.value.volume,
                muted = _state.value.isMuted,
                syncSystemStream = false,
            )
        }
    }

    private fun applyAudioVolumeToPlayer(
        player: ExoPlayer?,
        volumePercent: Int,
        muted: Boolean,
        syncSystemStream: Boolean,
    ) {
        val clamped = volumePercent.coerceIn(0, 200)
        if (muted || clamped <= 0) {
            if (syncSystemStream && !muted) {
                setSystemMusicStreamVolume(0)
            }
            player?.volume = 0f
            updateLoudnessEnhancer(player?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET, gainMb = 0, enabled = false)
            return
        }

        val am = audioManager
        if (clamped <= 100) {
            var playerVol = clamped / 100f
            if (am != null) {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val targetStep = ceil((clamped * max) / 100f).toInt().coerceIn(1, max)
                if (syncSystemStream) {
                    setSystemMusicStreamVolume(targetStep)
                }
                val appliedStep = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, max)
                playerVol = if (appliedStep > 0) {
                    ((clamped * max) / 100f / appliedStep).coerceIn(0.1f, 1f)
                } else {
                    0f
                }
            }
            player?.volume = playerVol
            val boostMb = if (_state.value.loudnessBoostEnabled) 600 else 0
            updateLoudnessEnhancer(player?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET, gainMb = boostMb, enabled = boostMb > 0)
        } else {
            if (am != null && syncSystemStream) {
                val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                setSystemMusicStreamVolume(max)
            }
            player?.volume = 1f
            val boostMb = ((clamped - 100) * 12 + if (_state.value.loudnessBoostEnabled) 600 else 0).coerceIn(0, 1800)
            updateLoudnessEnhancer(player?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET, gainMb = boostMb, enabled = boostMb > 0)
        }
    }

    private fun setSystemMusicStreamVolume(step: Int) {
        val am = audioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val clamped = step.coerceIn(0, max)
        if (am.getStreamVolume(AudioManager.STREAM_MUSIC) == clamped) return
        updatingSystemVolume = true
        try {
            runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, clamped, 0) }
        } finally {
            updatingSystemVolume = false
        }
    }

    private fun updateLoudnessEnhancer(sessionId: Int, gainMb: Int, enabled: Boolean) {
        if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId <= 0) {
            return
        }
        if (!enabled && loudnessEnhancer == null) return
        runCatching {
            var enhancer = loudnessEnhancer
            if (enhancer == null || loudnessEnhancerSessionId != sessionId) {
                runCatching { enhancer?.release() }
                enhancer = LoudnessEnhancer(sessionId)
                loudnessEnhancer = enhancer
                loudnessEnhancerSessionId = sessionId
            }
            enhancer.setTargetGain(gainMb.coerceIn(0, 1800))
            enhancer.enabled = enabled
        }.onFailure {
            runCatching { loudnessEnhancer?.release() }
            loudnessEnhancer = null
            loudnessEnhancerSessionId = C.AUDIO_SESSION_ID_UNSET
        }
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
                _subtitleCues.value = emptyList()
            } else {
                val target = trackMappings[trackId] ?: return@onMain
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                builder.setOverrideForType(TrackSelectionOverride(target.first, target.second))
            }
            player.trackSelectionParameters = builder.build()
        }
    }

    override fun addExternalSubtitle(source: ExternalSubtitleSource, select: Boolean) {
        onMain {
            val baseOptions = lastLoadOptions ?: return@onMain
            val player = exoPlayer ?: return@onMain
            extraExternalSubtitles.add(source.copy(isDefault = select || source.isDefault))
            val resumePosMs = player.currentPosition.coerceAtLeast(0L)
            val wasPlaying = player.playWhenReady
            val mediaSourceFactory = createAssMediaSourceFactory(currentHeaders)
            val mediaItem = buildMediaItem(baseOptions, extraExternalSubtitles)
            if (select) {
                pendingDisableSubtitles = false
                pendingPreferredSubtitleOrder = null
                player.trackSelectionParameters = player.trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                    .build()
            }
            player.setMediaSource(mediaSourceFactory.createMediaSource(mediaItem), resumePosMs)
            player.prepare()
            player.playWhenReady = wasPlaying
        }
    }

    override fun setSubtitleDelay(seconds: Double) {
        _state.update { it.copy(subtitleDelaySeconds = seconds.coerceIn(-30.0, 30.0)) }
    }

    override fun setSubtitleStyle(scale: Float, verticalPosition: Int, backgroundAlpha: Float) {
        val normalized = SubtitleStyle(scale, verticalPosition, backgroundAlpha).normalized()
        _state.update { it.copy(subtitleStyle = normalized) }
        onMain { applySubtitleScaleToAss(normalized.scale) }
    }

    private fun applySubtitleScaleToAss(scale: Float) {
        val render = assHandler?.render ?: return
        runCatching {
            if (!render.released) {
                render.setFontScale(scale.coerceIn(0.5f, 2.5f))
            }
        }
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
        mediaLoadGen.incrementAndGet()
        ioScope.cancel()
        onMain {
            mainHandler.removeCallbacks(positionTicker)
            attachedSurfaceView = null
            _subtitleCues.value = emptyList()
            synchronized(loadedFontUrls) { loadedFontUrls.clear() }
            runCatching { appContext.unregisterReceiver(volumeChangedReceiver) }
            runCatching { loudnessEnhancer?.release() }
            loudnessEnhancer = null
            loudnessEnhancerSessionId = C.AUDIO_SESSION_ID_UNSET
            exoPlayer?.release()
            exoPlayer = null
            runCatching { assHandler?.release() }
            assHandler = null
            assParserFactory = null
        }
    }

    private fun ensurePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val handler = ensureAssHandler()
        val renderersFactory = DefaultRenderersFactory(appContext)
            .setEnableDecoderFallback(true)
            .withAssSupport(handler)
        val mediaSourceFactory = createAssMediaSourceFactory(currentHeaders)
        val loadControl = DefaultLoadControl.Builder()
            .setTargetBufferBytes(bufferConfig.targetBufferBytes)
            .setBufferDurationsMs(
                bufferConfig.minBufferMs,
                bufferConfig.maxBufferMs,
                bufferConfig.bufferForPlaybackMs,
                bufferConfig.bufferForPlaybackAfterRebufferMs,
            )
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        val player = ExoPlayer.Builder(appContext, renderersFactory)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .build()
        handler.init(player)
        player.addAnalyticsListener(
            object : AnalyticsListener {
                override fun onLoadCompleted(
                    eventTime: AnalyticsListener.EventTime,
                    loadEventInfo: LoadEventInfo,
                    mediaLoadData: MediaLoadData,
                ) {
                    if (mediaLoadData.dataType != C.DATA_TYPE_MEDIA) return
                    val bps = computeSegmentBitrateBps(
                        bytesLoaded = loadEventInfo.bytesLoaded,
                        mediaStartTimeMs = mediaLoadData.mediaStartTimeMs,
                        mediaEndTimeMs = mediaLoadData.mediaEndTimeMs,
                    )
                    if (bps <= 0L) return
                    when (mediaLoadData.trackType) {
                        C.TRACK_TYPE_VIDEO -> measuredVideoBitrateBps = bps
                        C.TRACK_TYPE_AUDIO -> measuredAudioBitrateBps = bps
                        C.TRACK_TYPE_DEFAULT -> measuredMuxedBitrateBps = bps
                        else -> return
                    }
                    if (statsObservingEnabled && exoPlayer === player) {
                        refreshStats(player)
                    }
                }
            },
        )
        player.addListener(
            object : Player.Listener {
                override fun onAudioSessionIdChanged(audioSessionId: Int) {
                    applyAudioVolumeToPlayer(
                        player = player,
                        volumePercent = _state.value.volume,
                        muted = _state.value.isMuted,
                        syncSystemStream = false,
                    )
                }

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
                        refreshStats(player)
                        _events.tryEmit(PlayerEvent.FileLoaded)
                    } else if (playbackState == Player.STATE_ENDED) {
                        _events.tryEmit(PlayerEvent.EndFile("eof"))
                    }
                }

                override fun onCues(cueGroup: CueGroup) {
                    // When an ASS/SSA track is active, native libass (AssSubtitleView) renders it directly;
                    // skip Compose cue rendering to avoid duplicated subtitles.
                    if (activeSubtitleIsAss) {
                        if (_subtitleCues.value.isNotEmpty()) {
                            _subtitleCues.value = emptyList()
                        }
                        return
                    }
                    val raw = cueGroup.cues.mapNotNull { cue ->
                        val rawCs = cue.text
                        val rawStr = rawCs?.toString()?.takeIf { it.isNotBlank() }
                        val bmp = cue.bitmap
                        if (rawStr == null && bmp == null) return@mapNotNull null
                        val lineFrac = when {
                            cue.line != Cue.DIMEN_UNSET && cue.lineType == Cue.LINE_TYPE_FRACTION && cue.line in 0f..1f -> cue.line
                            else -> null
                        }
                        AndroidSubtitleCue(
                            text = rawStr,
                            bitmap = bmp,
                            positionFraction = cue.position.takeIf { it != Cue.DIMEN_UNSET && it in 0f..1f },
                            lineFraction = lineFrac,
                            sizeFraction = cue.size.takeIf { it != Cue.DIMEN_UNSET && it > 0f && it <= 1f },
                            spans = if (rawCs != null) extractSpans(rawCs) else emptyList(),
                        )
                    }
                    _subtitleCues.value = normalizeAndOrderSubtitleCues(raw)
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
                    refreshStats(player)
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
                                    }.joinToString(" · ").ifBlank {
                                        PlayerI18n.pick("音轨 ${audio.size + 1}", "Audio ${audio.size + 1}", "音声 ${audio.size + 1}")
                                    }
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
                                    val subTitle = fmt.label?.takeIf { it.isNotBlank() } ?: buildList {
                                        fmt.language?.takeIf { it.isNotBlank() && it != "und" }?.let { add(it.uppercase()) }
                                        prettyCodecName(fmt.sampleMimeType)?.let { add(it) }
                                    }.joinToString(" · ").ifBlank {
                                        PlayerI18n.pick("字幕 ${subs.size + 1}", "Subtitle ${subs.size + 1}", "字幕 ${subs.size + 1}")
                                    }
                                    subs.add(
                                        PlayerTrack(
                                            id = id,
                                            type = PlayerTrackType.SUBTITLE,
                                            title = subTitle,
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
                    val selectedSubTrack = subs.firstOrNull { it.id == activeSub }
                    val isAssMime = selectedSubTrack?.codec?.lowercase()?.let {
                        it == MimeTypes.TEXT_SSA.lowercase() || it.contains("ssa") || it.contains("ass")
                    } == true
                    setActiveSubtitleIsAss(isAssMime || selectedSubTrack?.isAssOrSsa == true)
                    if (activeSubtitleIsAss) {
                        _subtitleCues.value = emptyList()
                        applySubtitleScaleToAss(_state.value.subtitleStyle.scale)
                    }

                    if (pendingTrackSelectionApply && (audio.isNotEmpty() || subs.isNotEmpty())) {
                        pendingTrackSelectionApply = false
                        val builder = player.trackSelectionParameters.buildUpon()
                        var changed = false
                        pendingPreferredAudioOrder?.let { order ->
                            audio.getOrNull(order)?.let { targetTrack ->
                                trackMappings[targetTrack.id]?.let { (group, idx) ->
                                    builder.setOverrideForType(TrackSelectionOverride(group, idx))
                                    changed = true
                                }
                            }
                        }
                        val preferredSubOrder = pendingPreferredSubtitleOrder
                        if (pendingDisableSubtitles) {
                            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            changed = true
                        } else if (preferredSubOrder != null) {
                            subs.getOrNull(preferredSubOrder)?.let { targetTrack ->
                                trackMappings[targetTrack.id]?.let { (group, idx) ->
                                    builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    builder.setOverrideForType(TrackSelectionOverride(group, idx))
                                    changed = true
                                }
                            }
                        } else if (subs.isNotEmpty() && activeSub == null) {
                            // Keep text tracks enabled so embedded/external default subtitles render automatically.
                            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                            changed = true
                        }
                        if (changed) {
                            player.trackSelectionParameters = builder.build()
                        }
                    }

                    refreshStats(player)
                }

                override fun onPlayerError(error: PlaybackException) {
                    val cause = error.cause
                    val causeDetail = if (cause != null) {
                        val causeMsg = cause.message?.takeIf { it.isNotBlank() }
                        if (causeMsg != null) {
                            "${cause.javaClass.simpleName}: $causeMsg"
                        } else {
                            cause.javaClass.simpleName
                        }
                    } else {
                        null
                    }
                    Log.e(
                        "Media3Player",
                        "Playback error code=${error.errorCodeName} msg=${error.message} cause=$causeDetail",
                        error,
                    )
                    val baseMsg = error.localizedMessage ?: PlayerI18n.pick(
                        "Media3 播放出错 (${error.errorCodeName})",
                        "Media3 playback error (${error.errorCodeName})",
                        "Media3 再生エラー (${error.errorCodeName})",
                    )
                    val msg = if (causeDetail != null) "$baseMsg [$causeDetail]" else baseMsg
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
                // SurfaceView is already laid out to computeFittedVideoBounds in AndroidAurefinPlatformHost.
                surfaceView.scaleX = 1f
                surfaceView.scaleY = 1f
            }
        }
    }

    private fun refreshStats(player: ExoPlayer) {
        val vFmt = player.videoFormat
        val aFmt = player.audioFormat
        val vCounters = player.videoDecoderCounters
        val videoSize = player.videoSize

        val nowMs = SystemClock.elapsedRealtime()
        if (vCounters != null) {
            val rendered = vCounters.renderedOutputBufferCount
            if (lastRenderedSampleTimeMs > 0L && nowMs > lastRenderedSampleTimeMs && rendered >= lastRenderedBufferCount) {
                val dtSec = (nowMs - lastRenderedSampleTimeMs) / 1000.0
                if (dtSec >= 0.4) {
                    val fpsSample = (rendered - lastRenderedBufferCount) / dtSec
                    if (fpsSample in 0.5..240.0) {
                        estimatedRenderFps = fpsSample
                    }
                    lastRenderedBufferCount = rendered
                    lastRenderedSampleTimeMs = nowMs
                }
            } else {
                lastRenderedBufferCount = rendered
                lastRenderedSampleTimeMs = nowMs
            }
        }

        val containerFps = vFmt?.frameRate?.takeIf { it > 0f }?.toDouble() ?: 0.0
        val displayFps = runCatching {
            attachedSurfaceView?.display?.refreshRate?.toDouble() ?: 0.0
        }.getOrDefault(0.0)

        val formatVideoBitrate = when {
            vFmt != null && vFmt.bitrate > 0 -> vFmt.bitrate.toLong()
            vFmt != null && vFmt.averageBitrate > 0 -> vFmt.averageBitrate.toLong()
            vFmt != null && vFmt.peakBitrate > 0 -> vFmt.peakBitrate.toLong()
            else -> 0L
        }
        val videoBitrate: Long
        val videoBitrateIsMuxed: Boolean
        val videoBitrateMeasured: Boolean
        when {
            measuredVideoBitrateBps > 0L -> {
                videoBitrate = measuredVideoBitrateBps
                videoBitrateIsMuxed = false
                videoBitrateMeasured = true
            }
            measuredMuxedBitrateBps > 0L -> {
                videoBitrate = measuredMuxedBitrateBps
                videoBitrateIsMuxed = true
                videoBitrateMeasured = true
            }
            formatVideoBitrate > 0L -> {
                videoBitrate = formatVideoBitrate
                videoBitrateIsMuxed = false
                videoBitrateMeasured = false
            }
            else -> {
                videoBitrate = 0L
                videoBitrateIsMuxed = false
                videoBitrateMeasured = false
            }
        }
        val audioBitrate = when {
            measuredAudioBitrateBps > 0L -> measuredAudioBitrateBps
            aFmt != null && aFmt.bitrate > 0 -> aFmt.bitrate.toLong()
            aFmt != null && aFmt.averageBitrate > 0 -> aFmt.averageBitrate.toLong()
            aFmt != null && aFmt.peakBitrate > 0 -> aFmt.peakBitrate.toLong()
            else -> 0L
        }

        val prettyVideoFormat = prettyCodecName(vFmt?.sampleMimeType)
        val prettyAudioCodec = prettyCodecName(aFmt?.sampleMimeType)
        val colorInfo: ColorInfo? = vFmt?.colorInfo
        val colorPrimaries = when (colorInfo?.colorSpace) {
            C.COLOR_SPACE_BT709 -> "BT.709"
            C.COLOR_SPACE_BT2020 -> "BT.2020"
            C.COLOR_SPACE_BT601 -> "BT.601"
            else -> null
        }
        val colorGamma = when (colorInfo?.colorTransfer) {
            C.COLOR_TRANSFER_ST2084 -> "HDR10"
            C.COLOR_TRANSFER_HLG -> "HLG"
            C.COLOR_TRANSFER_SDR -> "SDR"
            C.COLOR_TRANSFER_LINEAR -> "Linear"
            else -> null
        }
        val pixelInfo = colorInfo?.let { info ->
            if (info.lumaBitdepth > 0) "${info.lumaBitdepth}-bit" else null
        }

        val resolvedWidth = if (videoSize.width > 0) videoSize.width else (vFmt?.width?.takeIf { it > 0 } ?: 0)
        val resolvedHeight = if (videoSize.height > 0) videoSize.height else (vFmt?.height?.takeIf { it > 0 } ?: 0)
        val activeFps = if (containerFps > 0.5) containerFps else estimatedRenderFps

        _statsState.update {
            it.copy(
                videoFormat = prettyVideoFormat ?: it.videoFormat,
                videoCodec = vFmt?.codecs?.takeIf { c -> c.isNotBlank() } ?: vFmt?.sampleMimeType ?: it.videoCodec,
                videoWidth = resolvedWidth.takeIf { w -> w > 0 } ?: it.videoWidth,
                videoHeight = resolvedHeight.takeIf { h -> h > 0 } ?: it.videoHeight,
                pixelFormat = pixelInfo ?: it.pixelFormat,
                colorPrimaries = colorPrimaries ?: it.colorPrimaries,
                colorGamma = colorGamma ?: it.colorGamma,
                containerFps = if (containerFps > 0.5) containerFps else it.containerFps,
                estimatedFps = if (estimatedRenderFps > 0.5) estimatedRenderFps else it.estimatedFps,
                displayFps = if (displayFps > 1.0) displayFps else it.displayFps,
                videoBitrateBps = if (videoBitrate > 0L) videoBitrate else it.videoBitrateBps,
                videoBitrateIsMuxed = if (videoBitrate > 0L) videoBitrateIsMuxed else it.videoBitrateIsMuxed,
                videoBitrateMeasured = if (videoBitrate > 0L) videoBitrateMeasured else it.videoBitrateMeasured,
                audioCodec = prettyAudioCodec ?: it.audioCodec,
                audioChannels = aFmt?.channelCount?.takeIf { c -> c > 0 } ?: it.audioChannels,
                audioSampleRate = aFmt?.sampleRate?.takeIf { s -> s > 0 } ?: it.audioSampleRate,
                audioBitrateBps = if (audioBitrate > 0L) audioBitrate else it.audioBitrateBps,
                droppedFramesDecoder = vCounters?.droppedBufferCount?.toLong() ?: it.droppedFramesDecoder,
                droppedFramesVo = vCounters?.droppedToKeyframeCount?.toLong() ?: it.droppedFramesVo,
                hwdecCurrent = "mediacodec",
            )
        }
        _state.update {
            it.copy(
                videoWidth = resolvedWidth.takeIf { w -> w > 0 } ?: it.videoWidth,
                videoHeight = resolvedHeight.takeIf { h -> h > 0 } ?: it.videoHeight,
                fps = if (activeFps > 0.5) activeFps else it.fps,
                videoCodec = prettyVideoFormat ?: vFmt?.sampleMimeType ?: it.videoCodec,
                hardwareDecoder = "mediacodec",
            )
        }
    }

    private fun prettyCodecName(mime: String?): String? {
        if (mime.isNullOrBlank()) return null
        return when (mime.lowercase()) {
            MimeTypes.VIDEO_H264 -> "H.264"
            MimeTypes.VIDEO_H265 -> "HEVC"
            MimeTypes.VIDEO_AV1 -> "AV1"
            MimeTypes.VIDEO_VP9 -> "VP9"
            MimeTypes.VIDEO_VP8 -> "VP8"
            MimeTypes.VIDEO_DOLBY_VISION -> "Dolby Vision"
            MimeTypes.VIDEO_MPEG2 -> "MPEG-2"
            MimeTypes.AUDIO_AAC -> "AAC"
            MimeTypes.AUDIO_AC3 -> "AC-3"
            MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "E-AC-3"
            MimeTypes.AUDIO_TRUEHD -> "TrueHD"
            MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS -> "DTS"
            MimeTypes.AUDIO_FLAC -> "FLAC"
            MimeTypes.AUDIO_OPUS -> "OPUS"
            MimeTypes.AUDIO_VORBIS -> "Vorbis"
            MimeTypes.AUDIO_MPEG -> "MP3"
            MimeTypes.TEXT_SSA -> "ASS/SSA"
            MimeTypes.TEXT_VTT -> "WebVTT"
            MimeTypes.APPLICATION_SUBRIP -> "SRT"
            MimeTypes.APPLICATION_PGS -> "PGS"
            MimeTypes.APPLICATION_VOBSUB -> "VobSub"
            else -> mime.substringAfter('/').uppercase()
        }
    }

    private fun guessSubtitleMime(url: String): String {
        val path = url.substringBefore('?').lowercase()
        return when {
            path.endsWith(".ass") || path.endsWith(".ssa") || url.contains(".ass", ignoreCase = true) || url.contains(".ssa", ignoreCase = true) -> MimeTypes.TEXT_SSA
            path.endsWith(".vtt") || url.contains(".vtt", ignoreCase = true) -> MimeTypes.TEXT_VTT
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}
