package dev.aurefin.tv.ui

import android.view.SurfaceView
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.designsystem.AurefinStrings
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.jellyfin.JellyfinMediaSegmentType
import dev.aurefin.core.jellyfin.JellyfinPlayMethod
import dev.aurefin.core.jellyfin.JellyfinPlaybackPlan
import dev.aurefin.core.jellyfin.PlaybackBitrateLimit
import dev.aurefin.core.jellyfin.PlaybackCodecPreference
import dev.aurefin.core.player.PlayerEngineState
import dev.aurefin.core.player.PlayerStatsState
import dev.aurefin.core.player.PlayerTimeState
import dev.aurefin.core.player.computeFittedVideoBounds
import dev.aurefin.core.player.android.AndroidSubtitleRegion
import dev.aurefin.core.player.android.Media3PlayerController
import dev.aurefin.feature.player.PlayerLaunchInput
import dev.aurefin.feature.player.PlayerSessionController
import dev.aurefin.feature.player.rememberOsdClockText
import dev.aurefin.tv.TvAppContainer
import kotlinx.coroutines.delay
import java.util.Locale

private enum class TvPlayerDrawerMode {
    AUDIO,
    SUBTITLE,
    SPEED,
    QUALITY,
    QUALITY_CODEC,
    QUALITY_BITRATE,
}

private val TV_SPEED_OPTIONS = listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0)

/**
 * 10-foot Android TV fullscreen player:
 * - Clears Coil memory cache before opening playback to protect ULTRA_LOW devices.
 * - Mounts `AssSubtitleView` ONLY when `media3Controller.hasActiveAssSubtitle` is true.
 * - Two-state D-Pad interaction:
 *   - OSD hidden: LEFT/RIGHT seek ±10s, CENTER/ENTER toggle play/pause, UP/DOWN show OSD, BACK exits.
 *   - OSD visible: full Compose focus tree, defaults to Play/Pause button; BACK closes drawer -> OSD -> exits.
 *   - Never intercepts system VOLUME_UP / VOLUME_DOWN / VOLUME_MUTE keys.
 */
@Composable
fun TvPlayerScreen(
    container: TvAppContainer,
    session: CachedSession,
    launch: PlayerLaunchInput,
    onKeepScreenOn: (Boolean) -> Unit,
    onExit: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val strings = aurefinStrings()
    val ps = strings.player
    val media3Controller: Media3PlayerController = container.media3Controller

    val playerController = remember(session.serverId, launch.itemId) {
        PlayerSessionController(
            session = session,
            initialLaunch = launch,
            jellyfinClient = container.jellyfinClient,
            localStore = container.localStore,
            mpvController = media3Controller,
            scope = scope,
            systemMediaControls = container.systemMediaControls,
            onRequestExit = onExit,
            trickplayMaxEntries = container.memoryProfile.trickplayMaxEntries,
        )
    }

    val uiState by playerController.uiState.collectAsState()
    val engineState by playerController.mpvState.collectAsState()
    val timeState by playerController.timeState.collectAsState()
    val trackState by playerController.trackState.collectAsState()
    val statsState by playerController.statsState.collectAsState()
    val hasActiveAss by media3Controller.hasActiveAssSubtitle.collectAsState()
    val subtitleCues by media3Controller.subtitleCues.collectAsState()

    var osdVisible by remember { mutableStateOf(true) }
    var activeDrawer by remember { mutableStateOf<TvPlayerDrawerMode?>(null) }
    var lastDrawerMode by remember { mutableStateOf<TvPlayerDrawerMode?>(null) }
    var interactionTick by remember { mutableStateOf(0) }

    val playPauseRequester = remember { FocusRequester() }
    val audioButtonRequester = remember { FocusRequester() }
    val subtitleButtonRequester = remember { FocusRequester() }
    val qualityButtonRequester = remember { FocusRequester() }
    val speedButtonRequester = remember { FocusRequester() }
    val statsButtonRequester = remember { FocusRequester() }
    val drawerFocusRequester = remember { FocusRequester() }
    val hiddenCaptureRequester = remember { FocusRequester() }

    LaunchedEffect(playerController) {
        // Release UI bitmap memory before allocating MediaCodec buffers.
        container.clearImageMemoryCache()
        onKeepScreenOn(true)
        playerController.start()
    }

    DisposableEffect(playerController) {
        onDispose {
            onKeepScreenOn(false)
            playerController.stop()
            media3Controller.detachSurface()
        }
    }

    // Manage auto-hide timer when OSD is visible, playing, and no drawer is open.
    LaunchedEffect(osdVisible, activeDrawer, engineState.isPlaying, interactionTick) {
        if (osdVisible && activeDrawer == null && engineState.isPlaying && !uiState.isLoadingPlan && uiState.errorMessage == null) {
            delay(4_500L)
            osdVisible = false
        }
    }

    // Manage deterministic focus handoff across OSD/drawer states.
    LaunchedEffect(osdVisible, activeDrawer) {
        when {
            activeDrawer != null -> runCatching { drawerFocusRequester.requestFocus() }
            osdVisible -> {
                val returnTarget = when (lastDrawerMode) {
                    TvPlayerDrawerMode.AUDIO -> audioButtonRequester
                    TvPlayerDrawerMode.SUBTITLE -> subtitleButtonRequester
                    TvPlayerDrawerMode.SPEED -> speedButtonRequester
                    TvPlayerDrawerMode.QUALITY,
                    TvPlayerDrawerMode.QUALITY_CODEC,
                    TvPlayerDrawerMode.QUALITY_BITRATE -> qualityButtonRequester
                    null -> playPauseRequester
                }
                lastDrawerMode = null
                runCatching { returnTarget.requestFocus() }
            }
            else -> runCatching { hiddenCaptureRequester.requestFocus() }
        }
    }

    BackHandler {
        when {
            activeDrawer == TvPlayerDrawerMode.QUALITY_CODEC || activeDrawer == TvPlayerDrawerMode.QUALITY_BITRATE -> {
                activeDrawer = TvPlayerDrawerMode.QUALITY
            }
            activeDrawer != null -> activeDrawer = null
            uiState.showStatsOverlay -> playerController.toggleStatsOverlay()
            osdVisible -> osdVisible = false
            uiState.activeSegment != null -> playerController.dismissActiveSegment()
            else -> onExit()
        }
    }

    val bumpOsd: () -> Unit = {
        osdVisible = true
        interactionTick++
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onPreviewKeyEvent { ev ->
                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                // Never hijack system volume keys.
                if (ev.key == Key.VolumeUp || ev.key == Key.VolumeDown || ev.key == Key.VolumeMute) {
                    return@onPreviewKeyEvent false
                }
                if (ev.key == Key.I || ev.key == Key.Info) {
                    playerController.toggleStatsOverlay()
                    interactionTick++
                    return@onPreviewKeyEvent true
                }
                if (!osdVisible && activeDrawer == null) {
                    when (ev.key) {
                        Key.DirectionLeft -> {
                            playerController.seekRelative(-10.0)
                            true
                        }
                        Key.DirectionRight -> {
                            playerController.seekRelative(+10.0)
                            true
                        }
                        Key.DirectionCenter, Key.Enter -> {
                            if (uiState.activeSegment != null) {
                                playerController.skipActiveSegment()
                            } else {
                                playerController.togglePlayPause()
                                bumpOsd()
                            }
                            true
                        }
                        Key.Spacebar -> {
                            playerController.togglePlayPause()
                            bumpOsd()
                            true
                        }
                        Key.DirectionUp, Key.DirectionDown -> {
                            bumpOsd()
                            true
                        }
                        Key.MediaPlayPause -> {
                            playerController.togglePlayPause()
                            true
                        }
                        else -> false
                    }
                } else {
                    interactionTick++
                    false
                }
            },
    ) {
        // 1 & 2. Hardware video SurfaceView + native libass surface fitted to exact video aspect ratio
        // so 16:9 content is never stretched horizontally on 21:9 / 32:9 ultrawide displays.
        BoxWithConstraints(modifier = Modifier.fillMaxSize().clipToBounds()) {
            val videoBounds = computeFittedVideoBounds(
                containerWidth = maxWidth.value,
                containerHeight = maxHeight.value,
                videoWidth = engineState.videoWidth,
                videoHeight = engineState.videoHeight,
                aspectMode = engineState.aspectRatioMode,
            )
            val fittedVideoModifier = Modifier
                .fillMaxSize()
                .padding(
                    start = videoBounds.leftInset.dp,
                    top = videoBounds.topInset.dp,
                    end = videoBounds.rightInset.dp,
                    bottom = videoBounds.bottomInset.dp,
                )

            AndroidView(
                factory = { ctx ->
                    SurfaceView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        keepScreenOn = true
                        media3Controller.attachSurfaceView(this)
                    }
                },
                modifier = fittedVideoModifier,
            )

            // Native libass subtitle surface mounted ONLY when an ASS/SSA track is active
            if (hasActiveAss) {
                val density = LocalDensity.current
                val maxLiftDp = (videoBounds.renderedHeight * 0.24f).coerceIn(0f, 140f)
                val targetLiftDp = if (osdVisible) {
                    (minOf(156f, maxHeight.value * 0.34f) - videoBounds.bottomInset).coerceIn(0f, maxLiftDp)
                } else {
                    0f
                }
                val assLiftPx by animateFloatAsState(
                    targetValue = with(density) { targetLiftDp.dp.toPx() },
                    label = "tvAssSubtitleLift",
                )
                AndroidView(
                    factory = { ctx ->
                        media3Controller.createAssSubtitleView(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            )
                        }
                    },
                    update = { view -> view.setBottomLiftPx(assLiftPx) },
                    modifier = fittedVideoModifier.clipToBounds(),
                )
            } else if (subtitleCues.isNotEmpty()) {
                // Split text & bitmap cues by vertical region so TOP and CENTER cues stay anchored
                // while ONLY bottom cues smoothly lift above the TV OSD.
                val baseBottomDp = maxOf(videoBounds.bottomInset + 24f, 36f)
                val bottomPadDp by animateDpAsState(
                    targetValue = if (osdVisible) {
                        maxOf(baseBottomDp, minOf(156f, maxHeight.value * 0.36f)).dp
                    } else {
                        baseBottomDp.dp
                    },
                    label = "tvBottomSubtitlePadding",
                )
                val topPadDp = maxOf(videoBounds.topInset + 20f, 24f).dp
                val sidePadDp = maxOf(videoBounds.leftInset + 32f, 48f).dp
                val subtitleFontSize = if (maxHeight < 450.dp) 20.sp else 24.sp

                val bitmapCues = subtitleCues.filter { it.bitmap != null }
                val textCues = subtitleCues.filter { !it.text.isNullOrBlank() }
                val topCues = textCues.filter { it.region == AndroidSubtitleRegion.TOP }
                val centerCues = textCues.filter { it.region == AndroidSubtitleRegion.CENTER }
                val bottomCues = textCues.filter { it.region == AndroidSubtitleRegion.BOTTOM }

                for (cue in bitmapCues) {
                    val bmp = cue.bitmap ?: continue
                    val widthFrac = (cue.sizeFraction ?: 0.85f).coerceIn(0.15f, 1f)
                    val align = when (cue.region) {
                        AndroidSubtitleRegion.TOP -> Alignment.TopCenter
                        AndroidSubtitleRegion.CENTER -> Alignment.Center
                        AndroidSubtitleRegion.BOTTOM -> Alignment.BottomCenter
                    }
                    val padMod = when (cue.region) {
                        AndroidSubtitleRegion.TOP -> Modifier.padding(top = topPadDp, start = sidePadDp, end = sidePadDp)
                        AndroidSubtitleRegion.CENTER -> Modifier.padding(start = sidePadDp, end = sidePadDp)
                        AndroidSubtitleRegion.BOTTOM -> Modifier.padding(bottom = bottomPadDp, start = sidePadDp, end = sidePadDp)
                    }
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .align(align)
                            .then(padMod)
                            .fillMaxWidth(widthFrac),
                    )
                }

                if (topCues.isNotEmpty()) {
                    TvSubtitleCueStack(
                        cues = topCues,
                        subtitleFontSize = subtitleFontSize,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(start = sidePadDp, end = sidePadDp, top = topPadDp),
                    )
                }
                if (centerCues.isNotEmpty()) {
                    TvSubtitleCueStack(
                        cues = centerCues,
                        subtitleFontSize = subtitleFontSize,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(start = sidePadDp, end = sidePadDp),
                    )
                }
                if (bottomCues.isNotEmpty()) {
                    TvSubtitleCueStack(
                        cues = bottomCues,
                        subtitleFontSize = subtitleFontSize,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = sidePadDp, end = sidePadDp, bottom = bottomPadDp),
                    )
                }
            }
        }

        // Hidden focus anchor when OSD is collapsed so D-Pad keys always reach onPreviewKeyEvent
        if (!osdVisible) {
            Box(
                modifier = Modifier
                    .size(1.dp)
                    .align(Alignment.Center)
                    .focusTarget()
                    .focusRequester(hiddenCaptureRequester),
            )
        }

        // 3. Loading / Error indicators
        if (uiState.isLoadingPlan || engineState.isBuffering) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        CircularProgressIndicator(
                            color = Color.White,
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 3.dp,
                        )
                        Text(
                            text = if (uiState.isLoadingPlan) ps.negotiatingDirectPlay else ps.bufferingHwStream,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                        )
                    }
                }
            }
        }

        // 4. Toast feedback (e.g. seek/speed/track notifications) — shifts below top OSD bar when visible
        uiState.toastMessage?.let { msg ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.78f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(top = if (osdVisible) 96.dp else 28.dp),
            ) {
                Text(
                    text = msg,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                )
            }
        }

        // 4b. Optional playback diagnostics card ("统计信息")
        if (uiState.showStatsOverlay) {
            TvPlayerStatsCard(
                stats = statsState,
                timeState = timeState,
                plan = uiState.plan,
                engineState = engineState,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .padding(
                        start = 32.dp,
                        top = if (osdVisible) 96.dp else 28.dp,
                    ),
            )
        }

        // 5. Two-state OSD overlay + Skip Intro/Outro capsule (clock only on TV, no battery)
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isCompactTv = maxWidth < 800.dp || maxHeight < 420.dp
            val activeSegment = uiState.activeSegment
            val clockText = rememberOsdClockText(enabled = osdVisible)

            if (activeSegment != null && activeDrawer == null) {
                val baseLabel = if (activeSegment.type == JellyfinMediaSegmentType.OUTRO && uiState.hasNextEpisode) {
                    strings.tvPick("跳过片尾 · 下一集", "Skip Outro · Next", "ED をスキップ・次へ")
                } else {
                    activeSegment.type.skipActionLabel
                }
                val skipLabel = if (!osdVisible) "$baseLabel (${strings.tvPick("确认", "OK", "決定")})" else baseLabel
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(
                            end = if (isCompactTv) 16.dp else 32.dp,
                            bottom = when {
                                osdVisible && isCompactTv -> 114.dp
                                osdVisible -> 146.dp
                                isCompactTv -> 24.dp
                                else -> 36.dp
                            },
                        ),
                ) {
                    TvButton(
                        label = skipLabel,
                        icon = Icons.Rounded.FastForward,
                        primary = true,
                        compact = true,
                        dense = isCompactTv,
                        onClick = {
                            playerController.skipActiveSegment()
                            if (osdVisible) bumpOsd()
                        },
                    )
                }
            }

            if (osdVisible) {
                // Top bar
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent),
                            ),
                        )
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(
                            horizontal = if (isCompactTv) 20.dp else 40.dp,
                            vertical = if (isCompactTv) 14.dp else 24.dp,
                        ),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = uiState.launch.title,
                                style = if (isCompactTv) {
                                    MaterialTheme.typography.titleLarge
                                } else {
                                    MaterialTheme.typography.headlineMedium
                                },
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = buildList {
                                uiState.plan?.let { plan ->
                                    val delivery = plan.streamContainer ?: plan.container
                                    val label = if (!delivery.isNullOrBlank()) {
                                        "${plan.playMethod.tvDisplayLabel(strings)} · $delivery"
                                    } else {
                                        plan.playMethod.tvDisplayLabel(strings)
                                    }
                                    add(label)
                                }
                                if (engineState.videoWidth > 0 && engineState.videoHeight > 0) {
                                    add("${engineState.videoWidth}×${engineState.videoHeight}")
                                }
                                engineState.videoCodec?.takeIf { it.isNotBlank() }?.let { add(it.uppercase(Locale.US)) }
                                if (container.maxDirectPlayHeight != null) {
                                    add(strings.tvPick("上限 ${container.maxDirectPlayHeight}p", "Max ${container.maxDirectPlayHeight}p", "上限 ${container.maxDirectPlayHeight}p"))
                                }
                                if (hasActiveAss) add("ASS")
                            }.joinToString("  ·  ")
                            if (meta.isNotEmpty()) {
                                Text(
                                    text = meta,
                                    style = if (isCompactTv) {
                                        MaterialTheme.typography.bodyMedium
                                    } else {
                                        MaterialTheme.typography.bodyLarge
                                    },
                                    color = Color.White.copy(alpha = 0.78f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            uiState.errorMessage?.let { err ->
                                Text(
                                    text = err,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Black.copy(alpha = 0.42f),
                        ) {
                            Text(
                                text = clockText,
                                style = if (isCompactTv) {
                                    MaterialTheme.typography.titleMedium
                                } else {
                                    MaterialTheme.typography.titleLarge
                                },
                                fontWeight = FontWeight.Medium,
                                color = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier.padding(
                                    horizontal = if (isCompactTv) 10.dp else 14.dp,
                                    vertical = if (isCompactTv) 4.dp else 6.dp,
                                ),
                            )
                        }
                    }
                }

                // Bottom transport controls
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.9f)),
                            ),
                        )
                        .windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(
                            horizontal = if (isCompactTv) 16.dp else 28.dp,
                            vertical = if (isCompactTv) 14.dp else 24.dp,
                        ),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(if (isCompactTv) 10.dp else 14.dp)) {
                        val progress = if (timeState.durationSeconds > 0.0) {
                            (timeState.positionSeconds / timeState.durationSeconds).toFloat().coerceIn(0f, 1f)
                        } else {
                            0f
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = formatTvTime(timeState.positionSeconds),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                            )
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                                    .clip(RoundedCornerShape(3.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.White.copy(alpha = 0.25f),
                            )
                            Text(
                                text = if (timeState.durationSeconds > 0.0) {
                                    formatTvTime(timeState.durationSeconds)
                                } else {
                                    "--:--"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (isCompactTv) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                                .focusGroup(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (isCompactTv) 6.dp else 10.dp),
                        ) {
                            TvButton(
                                label = if (engineState.isPlaying) ps.pause else ps.play,
                                icon = if (engineState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                primary = true,
                                compact = true,
                                dense = isCompactTv,
                                onClick = {
                                    playerController.togglePlayPause()
                                    bumpOsd()
                                },
                                modifier = Modifier.focusRequester(playPauseRequester),
                            )
                            TvButton(
                                label = if (isCompactTv) "" else "-10s",
                                contentDescription = ps.rewind10Cd,
                                icon = Icons.Rounded.FastRewind,
                                compact = true,
                                dense = isCompactTv,
                                onClick = {
                                    playerController.seekRelative(-10.0)
                                    bumpOsd()
                                },
                            )
                            TvButton(
                                label = if (isCompactTv) "" else "+10s",
                                contentDescription = ps.forward10Cd,
                                icon = Icons.Rounded.FastForward,
                                compact = true,
                                dense = isCompactTv,
                                onClick = {
                                    playerController.seekRelative(+10.0)
                                    bumpOsd()
                                },
                            )
                            if (uiState.hasPreviousEpisode) {
                                TvButton(
                                    label = if (isCompactTv) "" else ps.prevEpisodeCd,
                                    contentDescription = ps.prevEpisodeCd,
                                    icon = Icons.Rounded.SkipPrevious,
                                    compact = true,
                                    dense = isCompactTv,
                                    onClick = {
                                        playerController.playPreviousEpisode()
                                        bumpOsd()
                                    },
                                )
                            }
                            if (uiState.hasNextEpisode) {
                                TvButton(
                                    label = if (isCompactTv) "" else ps.nextEpisodeCd,
                                    contentDescription = ps.nextEpisodeCd,
                                    icon = Icons.Rounded.SkipNext,
                                    compact = true,
                                    dense = isCompactTv,
                                    onClick = {
                                        playerController.playNextEpisode()
                                        bumpOsd()
                                    },
                                )
                            }
                            Spacer(Modifier.weight(1f))
                            TvButton(
                                label = strings.tvPick("音轨", "Audio", "音声"),
                                icon = Icons.Rounded.Audiotrack,
                                compact = true,
                                dense = isCompactTv,
                                onClick = {
                                    lastDrawerMode = TvPlayerDrawerMode.AUDIO
                                    activeDrawer = TvPlayerDrawerMode.AUDIO
                                },
                                modifier = Modifier.focusRequester(audioButtonRequester),
                            )
                            TvButton(
                                label = strings.tvPick("字幕", "Subtitles", "字幕"),
                                icon = Icons.Rounded.Subtitles,
                                compact = true,
                                dense = isCompactTv,
                                onClick = {
                                    lastDrawerMode = TvPlayerDrawerMode.SUBTITLE
                                    activeDrawer = TvPlayerDrawerMode.SUBTITLE
                                },
                                modifier = Modifier.focusRequester(subtitleButtonRequester),
                            )
                            TvButton(
                                label = strings.tvPick("画质", "Quality", "画質"),
                                icon = Icons.Rounded.Tune,
                                compact = true,
                                dense = isCompactTv,
                                onClick = {
                                    lastDrawerMode = TvPlayerDrawerMode.QUALITY
                                    activeDrawer = TvPlayerDrawerMode.QUALITY
                                },
                                modifier = Modifier.focusRequester(qualityButtonRequester),
                            )
                            TvButton(
                                label = "${engineState.speed}x",
                                icon = if (isCompactTv) null else Icons.Rounded.Speed,
                                compact = true,
                                dense = isCompactTv,
                                onClick = {
                                    lastDrawerMode = TvPlayerDrawerMode.SPEED
                                    activeDrawer = TvPlayerDrawerMode.SPEED
                                },
                                modifier = Modifier.focusRequester(speedButtonRequester),
                            )
                            TvButton(
                                label = if (isCompactTv) "" else ps.infoLabel,
                                contentDescription = ps.infoCd,
                                icon = Icons.Rounded.Info,
                                primary = uiState.showStatsOverlay,
                                compact = true,
                                dense = isCompactTv,
                                onClick = {
                                    playerController.toggleStatsOverlay()
                                    bumpOsd()
                                },
                                modifier = Modifier.focusRequester(statsButtonRequester),
                            )
                            TvButton(
                                label = if (isCompactTv) "" else strings.back,
                                contentDescription = strings.back,
                                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                                compact = true,
                                dense = isCompactTv,
                                onClick = onExit,
                            )
                        }
                    }
                }
            }
        }

        // 6. Right-side drawer for Audio / Subtitles / Speed
        activeDrawer?.let { mode ->
            Surface(
                shape = RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.96f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(340.dp)
                    .fillMaxHeight(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = when (mode) {
                            TvPlayerDrawerMode.AUDIO -> strings.tvPick("选择音轨", "Select Audio", "音声トラックを選択")
                            TvPlayerDrawerMode.SUBTITLE -> strings.tvPick("选择字幕", "Select Subtitles", "字幕を選択")
                            TvPlayerDrawerMode.SPEED -> strings.tvPick("播放倍速", "Playback Speed", "再生速度")
                            TvPlayerDrawerMode.QUALITY -> strings.tvPick("画质与服务端转码", "Quality & Transcoding", "画質とトランスコード")
                            TvPlayerDrawerMode.QUALITY_CODEC -> strings.tvPick("编码方式", "Video Codec", "ビデオコーデック")
                            TvPlayerDrawerMode.QUALITY_BITRATE -> strings.tvPick("码率上限", "Bitrate Limit", "最大ビットレート")
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(vertical = 4.dp),
                        modifier = Modifier
                            .weight(1f)
                            .focusGroup(),
                    ) {
                        when (mode) {
                            TvPlayerDrawerMode.AUDIO -> {
                                items(trackState.audioTracks, key = { it.id }) { track ->
                                    val selected = track.id == trackState.activeAudioId
                                    val label = buildString {
                                        append(track.title.ifBlank { strings.tvPick("音轨 ${track.id}", "Audio ${track.id}", "音声 ${track.id}") })
                                        track.language?.takeIf { it.isNotBlank() }?.let { append(" ($it)") }
                                    }
                                    TvChip(
                                        label = label,
                                        selected = selected,
                                        onClick = {
                                            playerController.selectAudioTrack(track.id)
                                            activeDrawer = null
                                            bumpOsd()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(
                                                if (selected || track == trackState.audioTracks.firstOrNull()) {
                                                    Modifier.focusRequester(drawerFocusRequester)
                                                } else {
                                                    Modifier
                                                },
                                            ),
                                    )
                                }
                            }

                            TvPlayerDrawerMode.SUBTITLE -> {
                                item(key = "sub_off") {
                                    val offSelected = trackState.activeSubtitleId == null
                                    TvChip(
                                        label = strings.tvPick("关闭字幕", "Subtitles Off", "字幕オフ"),
                                        selected = offSelected,
                                        onClick = {
                                            playerController.selectSubtitleTrack(null)
                                            activeDrawer = null
                                            bumpOsd()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(if (offSelected) Modifier.focusRequester(drawerFocusRequester) else Modifier),
                                    )
                                }
                                items(trackState.subtitleTracks, key = { it.id }) { track ->
                                    val selected = track.id == trackState.activeSubtitleId
                                    val label = buildString {
                                        append(track.title.ifBlank { strings.tvPick("字幕 ${track.id}", "Subtitle ${track.id}", "字幕 ${track.id}") })
                                        track.language?.takeIf { it.isNotBlank() }?.let { append(" ($it)") }
                                        if (track.isAssOrSsa) append(" · ASS")
                                    }
                                    TvChip(
                                        label = label,
                                        selected = selected,
                                        onClick = {
                                            playerController.selectSubtitleTrack(track.id)
                                            activeDrawer = null
                                            bumpOsd()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(if (selected) Modifier.focusRequester(drawerFocusRequester) else Modifier),
                                    )
                                }
                            }

                            TvPlayerDrawerMode.SPEED -> {
                                items(TV_SPEED_OPTIONS, key = { it.toString() }) { speed ->
                                    val selected = kotlin.math.abs(engineState.speed - speed) < 0.01
                                    TvChip(
                                        label = "${speed}x",
                                        selected = selected,
                                        onClick = {
                                            playerController.setSpeed(speed)
                                            activeDrawer = null
                                            bumpOsd()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(if (selected) Modifier.focusRequester(drawerFocusRequester) else Modifier),
                                    )
                                }
                            }

                            TvPlayerDrawerMode.QUALITY -> {
                                val isAuto = uiState.codecPreference == PlaybackCodecPreference.AUTO &&
                                    uiState.bitrateLimit == PlaybackBitrateLimit.AUTO
                                val forceDirect = uiState.codecPreference == PlaybackCodecPreference.FORCE_DIRECT
                                item(key = "quality_auto") {
                                    TvChip(
                                        label = strings.tvPick("自动（直连 → AV1 → HEVC → AVC）", "Auto (Direct → AV1 → HEVC → AVC)", "自動（ダイレクト → AV1 → HEVC → AVC）"),
                                        selected = isAuto,
                                        onClick = {
                                            playerController.resetTranscodeToAuto()
                                            activeDrawer = null
                                            bumpOsd()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(drawerFocusRequester),
                                    )
                                }
                                item(key = "quality_codec") {
                                    TvChip(
                                        label = "${strings.tvPick("编码方式", "Codec", "コーデック")} · ${uiState.codecPreference.displayLabel}",
                                        selected = uiState.codecPreference != PlaybackCodecPreference.AUTO,
                                        onClick = { activeDrawer = TvPlayerDrawerMode.QUALITY_CODEC },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                item(key = "quality_bitrate") {
                                    val label = if (forceDirect) {
                                        strings.tvPick("码率上限 · 已忽略（原画直出）", "Bitrate Limit · Ignored (Direct Play)", "最大ビットレート · 無視（原画再生）")
                                    } else {
                                        "${strings.tvPick("码率上限", "Bitrate Limit", "最大ビットレート")} · ${uiState.bitrateLimit.displayLabel}"
                                    }
                                    TvChip(
                                        label = label,
                                        selected = !forceDirect && uiState.bitrateLimit != PlaybackBitrateLimit.AUTO,
                                        onClick = {
                                            if (!forceDirect) {
                                                activeDrawer = TvPlayerDrawerMode.QUALITY_BITRATE
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                                if (uiState.hardwareCapabilitiesSummary.isNotBlank()) {
                                    item(key = "quality_hw_caps") {
                                        Text(
                                            text = "${strings.tvPick("本机硬解：", "HW Decode: ", "端末デコード: ")}${uiState.hardwareCapabilitiesSummary}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }

                            TvPlayerDrawerMode.QUALITY_CODEC -> {
                                items(PlaybackCodecPreference.entries, key = { it.code }) { pref ->
                                    val selected = uiState.codecPreference == pref
                                    val hwHint = when (pref) {
                                        PlaybackCodecPreference.AV1 -> if (uiState.hardwareCapabilities.av1) strings.tvPick(" (硬解)", " (HW)", " (HW)") else strings.tvPick(" (无硬解)", " (SW)", " (SW)")
                                        PlaybackCodecPreference.HEVC -> if (uiState.hardwareCapabilities.hevc) strings.tvPick(" (硬解)", " (HW)", " (HW)") else strings.tvPick(" (无硬解)", " (SW)", " (SW)")
                                        else -> ""
                                    }
                                    TvChip(
                                        label = "${pref.displayLabel}$hwHint",
                                        selected = selected,
                                        onClick = {
                                            playerController.selectCodecPreference(pref)
                                            activeDrawer = TvPlayerDrawerMode.QUALITY
                                            bumpOsd()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(if (selected) Modifier.focusRequester(drawerFocusRequester) else Modifier),
                                    )
                                }
                            }

                            TvPlayerDrawerMode.QUALITY_BITRATE -> {
                                items(PlaybackBitrateLimit.entries, key = { it.code }) { limit ->
                                    val selected = uiState.bitrateLimit == limit
                                    TvChip(
                                        label = limit.displayLabel,
                                        selected = selected,
                                        onClick = {
                                            playerController.selectBitrateLimit(limit)
                                            activeDrawer = TvPlayerDrawerMode.QUALITY
                                            bumpOsd()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(if (selected) Modifier.focusRequester(drawerFocusRequester) else Modifier),
                                    )
                                }
                            }
                        }
                    }

                    TvButton(
                        label = if (mode == TvPlayerDrawerMode.QUALITY_CODEC || mode == TvPlayerDrawerMode.QUALITY_BITRATE) strings.back else strings.close,
                        onClick = {
                            activeDrawer = when (mode) {
                                TvPlayerDrawerMode.QUALITY_CODEC,
                                TvPlayerDrawerMode.QUALITY_BITRATE -> TvPlayerDrawerMode.QUALITY
                                else -> null
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

@Composable
private fun TvSubtitleCueStack(
    cues: List<dev.aurefin.core.player.android.AndroidSubtitleCue>,
    subtitleFontSize: androidx.compose.ui.unit.TextUnit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        cues.forEach { cue ->
            val text = cue.text?.takeIf { it.isNotBlank() } ?: return@forEach
            Surface(
                color = Color.Black.copy(alpha = 0.58f),
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(
                    text = text,
                    color = Color.White,
                    fontSize = subtitleFontSize,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun TvPlayerStatsCard(
    stats: PlayerStatsState,
    timeState: PlayerTimeState,
    plan: JellyfinPlaybackPlan?,
    engineState: PlayerEngineState,
    modifier: Modifier = Modifier,
) {
    val ps = aurefinStrings().player
    val resolutionText = when {
        stats.videoWidth > 0 && stats.videoHeight > 0 -> "${stats.videoWidth}×${stats.videoHeight}"
        !plan?.videoResolution.isNullOrBlank() -> plan.videoResolution.orEmpty()
        else -> "-"
    }
    val codecText = listOfNotNull(
        stats.videoFormat?.uppercase(Locale.US) ?: stats.videoCodec ?: plan?.videoCodec,
        stats.hwPixelFormat ?: stats.pixelFormat,
    ).joinToString(" / ").ifBlank { "-" }

    val colorText = listOfNotNull(
        plan?.videoRange,
        stats.colorPrimaries?.uppercase(Locale.US),
        stats.colorGamma?.uppercase(Locale.US),
    ).distinct().joinToString(" · ").ifBlank { "SDR" }

    val fpsText = buildString {
        val activeFps = if (stats.estimatedFps > 0.5) stats.estimatedFps else stats.containerFps
        append(if (activeFps > 0.5) String.format(Locale.US, "%.2f fps", activeFps) else "-")
        if (stats.displayFps > 1.0) {
            append(String.format(Locale.US, ps.displayHzFormat, stats.displayFps))
        }
    }

    val fallbackSourceVideoBps = plan?.sourceVideoBitrateBps?.takeIf { it > 0L } ?: 0L
    val videoBitrateLabel: String
    val videoBitrateText: String
    when {
        stats.videoBitrateBps > 0L -> {
            videoBitrateLabel = if (stats.videoBitrateIsMuxed) ps.bitrateMuxedHls else ps.bitrateLiveVideo
            videoBitrateText = String.format(Locale.US, "%.2f Mbps", stats.videoBitrateBps / 1_000_000.0)
        }
        fallbackSourceVideoBps > 0L -> {
            videoBitrateLabel = ps.bitrateSourceVideo
            videoBitrateText = String.format(Locale.US, "%.2f Mbps", fallbackSourceVideoBps / 1_000_000.0)
        }
        else -> {
            videoBitrateLabel = ps.bitrateLiveVideo
            videoBitrateText = "-"
        }
    }

    val audioText = buildList {
        stats.audioCodec?.uppercase(Locale.US)?.let { add(it) }
        if (stats.audioChannels > 0) {
            add(
                when (stats.audioChannels) {
                    2 -> "2.0"
                    6 -> "5.1"
                    8 -> "7.1"
                    else -> "${stats.audioChannels}ch"
                },
            )
        }
        if (stats.audioSampleRate > 0) {
            add(String.format(Locale.US, "%.1f kHz", stats.audioSampleRate / 1000.0))
        }
        val effectiveAudioBps = stats.audioBitrateBps.takeIf { it > 0L }
        val fallbackAudioBps = plan?.sourceAudioBitrateBps()
        when {
            effectiveAudioBps != null -> add("${effectiveAudioBps / 1000} kbps")
            fallbackAudioBps != null -> add("${fallbackAudioBps / 1000} kbps${ps.sourceSuffix}")
        }
    }.joinToString(" · ").ifBlank { "-" }

    val labelColor = Color.White.copy(alpha = 0.7f)
    val valueColor = Color.White.copy(alpha = 0.96f)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xE614171E),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = modifier.width(380.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Text(
                text = ps.statsTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            TvStatsRow(ps.statsTransportContainer, plan?.transportContainerLabel ?: "-", labelColor, valueColor)
            TvStatsRow(ps.statsRenderHwdec, "${engineState.backendName} · ${stats.hwdecCurrent}", labelColor, valueColor)
            TvStatsRow(ps.statsVideoSpecs, "$resolutionText ($codecText)", labelColor, valueColor)
            TvStatsRow(ps.statsColorRange, colorText, labelColor, valueColor)
            TvStatsRow(ps.statsFpsRefresh, fpsText, labelColor, valueColor)
            TvStatsRow(videoBitrateLabel, videoBitrateText, labelColor, valueColor)
            TvStatsRow(ps.statsAudioStream, audioText, labelColor, valueColor)
            TvStatsRow(ps.statsDroppedFrames, "${stats.droppedFramesVo} / ${stats.droppedFramesDecoder}", labelColor, valueColor)
            TvStatsRow(ps.statsBuffer, String.format(Locale.US, ps.secondsFormat, timeState.bufferedSeconds.coerceAtLeast(0.0)), labelColor, valueColor)
        }
    }
}

@Composable
private fun TvStatsRow(
    label: String,
    value: String,
    labelColor: Color,
    valueColor: Color,
) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = labelColor,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun JellyfinPlayMethod.tvDisplayLabel(strings: AurefinStrings): String = when (this) {
    JellyfinPlayMethod.DIRECT_PLAY -> strings.tvPick("原画直出", "Direct Play", "ダイレクト再生")
    JellyfinPlayMethod.DIRECT_STREAM -> strings.tvPick("直接串流", "Direct Stream", "ダイレクトストリーム")
    JellyfinPlayMethod.TRANSCODE -> strings.tvPick("服务端转码", "Transcode", "トランスコード")
}

private fun formatTvTime(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0L)
    val h = total / 3600L
    val m = (total % 3600L) / 60L
    val s = total % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
