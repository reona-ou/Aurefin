package dev.aurefin.android

import android.app.UiModeManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import android.os.Process
import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import dev.aurefin.core.designsystem.LocalInputMode
import dev.aurefin.core.player.SubtitleStyle
import dev.aurefin.core.player.VideoAspectMode
import dev.aurefin.core.player.android.AndroidSubtitleCue
import dev.aurefin.core.player.android.AndroidSubtitleRegion
import dev.aurefin.core.player.android.Media3PlayerController
import dev.aurefin.core.player.computeFittedVideoBounds
import dev.aurefin.feature.player.PlayerGestureEdgeInsets
import dev.aurefin.feature.player.PlayerGestureHud
import dev.aurefin.feature.player.PlayerOsdContent
import dev.aurefin.feature.player.PlayerOsdHostState
import dev.aurefin.feature.player.PlayerSessionController
import dev.aurefin.feature.player.PlayerTouchGestureActions
import dev.aurefin.feature.player.PlayerTouchGestureEngine
import dev.aurefin.feature.settings.AurefinUpdateConstants
import dev.aurefin.shared.AurefinPlatformHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Android implementation of [AurefinPlatformHost].
 *
 * - TV vs tablet: [UiModeManager.currentModeType] == [Configuration.UI_MODE_TYPE_TELEVISION]
 *   (falls back to the resource configuration when the service is unavailable).
 * - Tablets report a touch-first posture (`isSystemTabletMode = true`), so the shared shell
 *   resolves `InputMode.TOUCH`; TV keeps `false` (D-Pad / `InputMode.DPAD` lands with phase 4 TV work).
 * - Video playback is still the phase-1 placeholder: phase 4 replaces [PlayerHost] with
 *   Media3 / mpv-android surfaces. Android layers the OSD in the same window, so [OsdHost] is a no-op.
 */
class AndroidAurefinPlatformHost(
    context: Context,
    private val applySystemBarsTheme: (darkTheme: Boolean) -> Unit = {},
    private val setImmersiveSystemBars: (immersive: Boolean) -> Unit = {},
    private val setKeepScreenOn: (Boolean) -> Unit = {},
    private val setScreenBrightness: (Float) -> Unit = {},
    private val readScreenBrightness: () -> Float = { 0.5f },
    private val adjustSystemVolume: (deltaSteps: Int) -> Unit = {},
    private val updatePipState: (videoWidth: Int, videoHeight: Int, isPlaying: Boolean) -> Unit = { _, _, _ -> },
    private val onImmersiveChanged: (Boolean) -> Unit = {},
    private val setPlaybackOrientation: (Int) -> Unit = {},
) : AurefinPlatformHost {
    private val isTelevision: Boolean = isTelevisionUiMode(context)

    /** True when running on an Android TV (LEANBACK) device. */
    val isTv: Boolean get() = isTelevision

    override val isTvDevice: Boolean get() = isTelevision

    override val isSystemTabletMode: StateFlow<Boolean> = MutableStateFlow(!isTelevision)

    override val supportsTouchModeToggle: Boolean = false

    override val supportsInAppEdgeBackGesture: Boolean = false

    override val appVersion: String = readAppVersionName(context)

    override val platformArch: String = "android-${currentAbi()}"

    override val runtimeLabel: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    override val graphicsLabel: String = "Android HWUI · ${formatAndroidDeviceName(Build.MANUFACTURER, Build.MODEL)}"

    override val mediaEngineLabel: String = ""

    override val mediaEngineSummary: String = "Media3 · ExoPlayer + libass"

    override val supportsOnlineUpdate: Boolean = true

    override val updateFeedUrl: String = AurefinUpdateConstants.DEFAULT_GITHUB_UPDATE_FEED_URL

    override fun applyDarkTitleBar(darkTheme: Boolean) {
        // Android has no title bar; the host toggles system status/navigation bar icon contrast.
        applySystemBarsTheme(darkTheme)
    }

    @Composable
    override fun PlayerHost(
        controller: PlayerSessionController,
        isFullscreen: Boolean,
        onToggleFullscreen: () -> Unit,
        onBack: () -> Unit,
        onRegisterKeyEventHandler: (((KeyEvent) -> Boolean)?) -> Unit,
        onUpdateExternalOsdHost: ((PlayerOsdHostState?) -> Unit)?,
    ) {
        val media3 = controller.mpvController as? Media3PlayerController
        val engineState by controller.mpvState.collectAsState()
        val inputMode = LocalInputMode.current
        val latestInputMode by rememberUpdatedState(inputMode)
        val latestIsFullscreen by rememberUpdatedState(isFullscreen)
        val latestOnToggleFullscreen by rememberUpdatedState(onToggleFullscreen)
        val latestOnBack by rememberUpdatedState(onBack)
        val scope = rememberCoroutineScope()

        val density = LocalDensity.current
        val layoutDirection = LocalLayoutDirection.current
        val systemGestureInsets = WindowInsets.systemGestures
        val mandatoryGestureInsets = WindowInsets.mandatorySystemGestures
        val cutoutInsets = WindowInsets.displayCutout
        val gestureEdgeInsets = if (isTelevision) {
            PlayerGestureEdgeInsets.Zero
        } else {
            with(density) {
                PlayerGestureEdgeInsets(
                    leftPx = maxOf(
                        32.dp.toPx(),
                        systemGestureInsets.getLeft(this, layoutDirection).toFloat(),
                        mandatoryGestureInsets.getLeft(this, layoutDirection).toFloat(),
                        cutoutInsets.getLeft(this, layoutDirection).toFloat(),
                    ),
                    topPx = maxOf(
                        32.dp.toPx(),
                        systemGestureInsets.getTop(this).toFloat(),
                        mandatoryGestureInsets.getTop(this).toFloat(),
                        cutoutInsets.getTop(this).toFloat(),
                    ),
                    rightPx = maxOf(
                        32.dp.toPx(),
                        systemGestureInsets.getRight(this, layoutDirection).toFloat(),
                        mandatoryGestureInsets.getRight(this, layoutDirection).toFloat(),
                        cutoutInsets.getRight(this, layoutDirection).toFloat(),
                    ),
                    bottomPx = maxOf(
                        40.dp.toPx(),
                        systemGestureInsets.getBottom(this).toFloat(),
                        mandatoryGestureInsets.getBottom(this).toFloat(),
                        cutoutInsets.getBottom(this).toFloat(),
                    ),
                )
            }
        }
        val latestGestureEdgeInsets by rememberUpdatedState(gestureEdgeInsets)

        val currentBrightnessState = remember(controller) {
            floatArrayOf(readScreenBrightness().coerceIn(0.05f, 1f))
        }
        val touchGestureEngine = remember(controller) {
            PlayerTouchGestureEngine(
                scope = scope,
                edgeInsetsProvider = { latestGestureEdgeInsets },
                actions = object : PlayerTouchGestureActions {
                    override fun isTabletMode(): Boolean = latestInputMode.isTouchLike
                    override fun isLocked(): Boolean = controller.uiState.value.isScreenLocked
                    override fun currentPositionSeconds(): Double = controller.timeState.value.positionSeconds
                    override fun currentDurationSeconds(): Double = controller.timeState.value.durationSeconds
                    override fun currentVolumePercent(): Int =
                        media3?.syncVolumeFromSystemIfNotBoosted() ?: controller.mpvState.value.volume
                    override fun currentSpeed(): Double = controller.mpvState.value.speed
                    override fun supportsBrightnessGesture(): Boolean = true
                    override fun currentBrightnessPercent(): Int =
                        (currentBrightnessState[0].coerceIn(0.05f, 1f) * 100f).toInt()

                    override fun onLockedScreenTap() = controller.pokeUnlockButton()
                    override fun onSingleTap() = controller.toggleOsdFromTouch()
                    override fun onDesktopSingleClick() {
                        val ui = controller.uiState.value
                        when {
                            ui.activeDrawer != null -> controller.closeDrawer()
                            ui.showShortcutsHelp -> controller.closeShortcutsHelp()
                            ui.osdVisible -> controller.togglePlayPause()
                            else -> controller.pokeOsd()
                        }
                    }
                    override fun onDesktopDoubleClick() {
                        controller.togglePlayPauseFromGesture()
                    }
                    override fun onCenterDoubleTap() = controller.togglePlayPauseFromGesture()
                    override fun onSideDoubleTapSeek(deltaSeconds: Double, accumulatedSeconds: Int) {
                        controller.seekRelativeFromGesture(deltaSeconds)
                    }
                    override fun onCommitSeek(targetSeconds: Double) = controller.seekAbsoluteFromGesture(targetSeconds)
                    override fun onGestureVolumeChange(percent: Int) = controller.setVolumeFromGesture(percent)
                    override fun onGestureBrightnessChange(percent: Int) {
                        val clamped = (percent.coerceIn(5, 100)) / 100f
                        currentBrightnessState[0] = clamped
                        setScreenBrightness(clamped)
                    }
                    override fun onTempSpeedStart(boostSpeed: Double) = controller.setTempSpeedFromGesture(boostSpeed)
                    override fun onTempSpeedEnd(restoreSpeed: Double) = controller.setTempSpeedFromGesture(restoreSpeed)
                    override fun onHudUpdate(hud: PlayerGestureHud?) = controller.setGestureHud(hud)
                },
            )
        }

        LaunchedEffect(engineState.videoWidth, engineState.videoHeight, engineState.isPlaying) {
            updatePipState(engineState.videoWidth, engineState.videoHeight, engineState.isPlaying)
        }

        LaunchedEffect(engineState.videoWidth, engineState.videoHeight) {
            if (!isTelevision) {
                setPlaybackOrientation(
                    resolveAndroidPlaybackOrientation(engineState.videoWidth, engineState.videoHeight),
                )
            }
        }

        val shouldKeepScreenOn = engineState.shouldKeepScreenOn
        LaunchedEffect(shouldKeepScreenOn) {
            setKeepScreenOn(shouldKeepScreenOn)
        }

        DisposableEffect(controller) {
            onImmersiveChanged(true)
            setImmersiveSystemBars(true)
            if (!isTelevision) {
                setPlaybackOrientation(resolveAndroidPlaybackOrientation(0, 0))
            }
            onRegisterKeyEventHandler { keyEvent ->
                controller.handleKeyEvent(
                    event = keyEvent,
                    isFullscreen = latestIsFullscreen,
                    onToggleFullscreen = latestOnToggleFullscreen,
                    onExitPlayer = latestOnBack,
                )
            }
            controller.attachOwnerWindow(1L)
            controller.start()
            onDispose {
                onRegisterKeyEventHandler(null)
                updatePipState(0, 0, false)
                setKeepScreenOn(false)
                setScreenBrightness(-1f)
                if (!isTelevision) {
                    setPlaybackOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
                }
                setImmersiveSystemBars(false)
                onImmersiveChanged(false)
                controller.stop()
                media3?.detachSurface()
            }
        }
        BackHandler {
            controller.handleBackPress(
                isFullscreen = latestIsFullscreen,
                onToggleFullscreen = latestOnToggleFullscreen,
                onExitPlayer = latestOnBack,
            )
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            if (media3 != null) {
                val uiState by controller.uiState.collectAsState()
                val controlsVisible by remember(controller, engineState, uiState) {
                    derivedStateOf { controller.shouldShowOsdControls(engineState, uiState) }
                }
                // Lay out both SurfaceView and AssSubtitleView to the exact same fitted video bounds so
                // AssHandler.onSurfaceSizeChanged (driven by SurfaceView) and AssSubtitleTextureView agree
                // 1:1 on frame dimensions — preventing bottom-edge clipping on letterboxed/pillarboxed screens.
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
                    val assLiftDp = if (controlsVisible) {
                        val avoidDp = computeOsdBottomAvoidDp(maxHeight.value)
                        (avoidDp - videoBounds.bottomInset).coerceIn(
                            0f,
                            (videoBounds.renderedHeight * 0.28f).coerceAtLeast(0f),
                        )
                    } else {
                        0f
                    }
                    val assLiftPx by animateFloatAsState(
                        targetValue = with(density) { assLiftDp.dp.toPx() },
                        label = "androidAssSubtitleLift",
                    )
                    AndroidView(
                        factory = { ctx ->
                            SurfaceView(ctx).also { sv ->
                                media3.attachSurfaceView(sv)
                            }
                        },
                        modifier = fittedVideoModifier,
                    )
                    // Native libass overlay renders ASS/SSA effects and MKV-embedded fonts directly;
                    // lifts ONLY bottom-region dialogue clusters when OSD is expanded while keeping
                    // top notes, OP/ED lyrics, center signs, and positioned typesetting anchored.
                    AndroidView(
                        factory = { ctx -> media3.createAssSubtitleView(ctx) },
                        update = { view -> view.setBottomLiftPx(assLiftPx) },
                        modifier = fittedVideoModifier,
                    )
                }
                Media3SubtitleOverlay(
                    cuesFlow = media3.subtitleCues,
                    style = engineState.subtitleStyle,
                    controlsVisible = controlsVisible,
                    videoWidth = engineState.videoWidth,
                    videoHeight = engineState.videoHeight,
                    aspectMode = engineState.aspectRatioMode,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            PlayerOsdContent(
                controller = controller,
                isFullscreen = isFullscreen,
                onToggleFullscreen = onToggleFullscreen,
                onBack = onBack,
                supportsFullscreenToggle = false,
                touchGestureEngine = touchGestureEngine,
                showBatteryStatus = !isTelevision,
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.displayCutout),
            )
        }
    }

    @Composable
    override fun OsdHost(hostState: PlayerOsdHostState?) {
        // No separate transparent overlay window on Android: the OSD is composed above the video surface.
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Media3SubtitleOverlay(
    cuesFlow: StateFlow<List<AndroidSubtitleCue>>,
    style: SubtitleStyle,
    controlsVisible: Boolean,
    videoWidth: Int,
    videoHeight: Int,
    aspectMode: dev.aurefin.core.player.VideoAspectMode,
    modifier: Modifier = Modifier,
) {
    val cues by cuesFlow.collectAsState()
    if (cues.isEmpty()) return

    val density = LocalDensity.current
    val visibleNavBottomDp = with(density) { WindowInsets.navigationBars.getBottom(this).toDp().value }
    val ignoredNavBottomDp = with(density) { WindowInsets.navigationBarsIgnoringVisibility.getBottom(this).toDp().value }
    val cutoutBottomDp = with(density) { WindowInsets.displayCutout.getBottom(this).toDp().value }
    val safeBottomInsetDp = maxOf(
        if (visibleNavBottomDp > 0f) visibleNavBottomDp + 8f else 0f,
        if (ignoredNavBottomDp > 0f) ignoredNavBottomDp.coerceAtMost(28f) + 12f else 0f,
        if (cutoutBottomDp > 0f) cutoutBottomDp + 8f else 0f,
    )

    val textCues = cues.filter { !it.text.isNullOrBlank() }
    val bitmapCues = cues.filter { it.bitmap != null }
    val topCues = textCues.filter { it.region == AndroidSubtitleRegion.TOP }
    val centerCues = textCues.filter { it.region == AndroidSubtitleRegion.CENTER }
    val bottomCues = textCues.filter { it.region == AndroidSubtitleRegion.BOTTOM }

    BoxWithConstraints(modifier = modifier) {
        val bounds = computeFittedVideoBounds(
            containerWidth = maxWidth.value,
            containerHeight = maxHeight.value,
            videoWidth = videoWidth,
            videoHeight = videoHeight,
            aspectMode = aspectMode,
        )
        val letterboxTopDp = bounds.topInset.dp
        val letterboxBottomDp = bounds.bottomInset.dp
        val renderedWidthDp = bounds.renderedWidth.dp
        val renderedHeightDp = bounds.renderedHeight.dp
        val maxSubtitleWidthDp = (renderedWidthDp * 0.92f).coerceAtLeast(160.dp)

        // Size subtitles relative to the rendered video frame rather than raw screen dimensions.
        val refWidth = minOf(bounds.renderedWidth, bounds.renderedHeight * (16f / 9f)).coerceAtLeast(240f)
        val baseSp = (refWidth / 36f).coerceIn(14f, 28f)
        val fontSizeSp = (baseSp * style.scale.coerceIn(0.5f, 2.5f)).sp
        val lineHeightSp = fontSizeSp * 1.24f

        val topSafeMarginDp = (renderedHeightDp * 0.03f).coerceIn(8.dp, 24.dp)
        // Keep top-aligned cues anchored in place when OSD opens; only bottom cues lift for OSD.
        val topPadding = letterboxTopDp + topSafeMarginDp

        // Anchor subtitle bottom relative to the actual rendered video bottom edge with a comfortable
        // floor above screen edges, rounded corners, and gesture navigation bars.
        val bottomPadding by animateDpAsState(
            targetValue = computeSubtitleBottomPaddingDp(
                containerHeightDp = maxHeight.value,
                renderedHeightDp = bounds.renderedHeight,
                letterboxBottomDp = bounds.bottomInset,
                verticalPosition = style.verticalPosition,
                controlsVisible = controlsVisible,
                safeBottomInsetDp = safeBottomInsetDp,
            ).dp,
            label = "androidBottomSubtitlePadding",
        )
        val useBoxBg = style.backgroundAlpha > 0.01f
        val boxBg = if (useBoxBg) {
            Color.Black.copy(alpha = style.backgroundAlpha.coerceIn(0f, 1f))
        } else {
            Color.Transparent
        }

        for (cue in bitmapCues) {
            val bmp = cue.bitmap ?: continue
            val widthFrac = (cue.sizeFraction ?: 0.85f).coerceIn(0.15f, 1f)
            val align = when (cue.region) {
                AndroidSubtitleRegion.TOP -> Alignment.TopCenter
                AndroidSubtitleRegion.CENTER -> Alignment.Center
                AndroidSubtitleRegion.BOTTOM -> Alignment.BottomCenter
            }
            val padMod = when (cue.region) {
                AndroidSubtitleRegion.TOP -> Modifier.padding(top = topPadding, start = bounds.leftInset.dp, end = bounds.rightInset.dp)
                AndroidSubtitleRegion.CENTER -> Modifier.padding(start = bounds.leftInset.dp, end = bounds.rightInset.dp)
                AndroidSubtitleRegion.BOTTOM -> Modifier.padding(bottom = bottomPadding, start = bounds.leftInset.dp, end = bounds.rightInset.dp)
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

        if (textCues.isNotEmpty()) {
            val fillStyle = remember(fontSizeSp, lineHeightSp) {
                TextStyle(
                    color = Color.White,
                    fontSize = fontSizeSp,
                    lineHeight = lineHeightSp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                )
            }
            val strokeStyle = remember(fontSizeSp, lineHeightSp) {
                TextStyle(
                    color = Color.Black.copy(alpha = 0.92f),
                    fontSize = fontSizeSp,
                    lineHeight = lineHeightSp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    drawStyle = Stroke(
                        miter = 10f,
                        width = 5f,
                        join = StrokeJoin.Round,
                    ),
                )
            }

            if (topCues.isNotEmpty()) {
                SubtitleCueStack(
                    cues = topCues,
                    fillStyle = fillStyle,
                    strokeStyle = strokeStyle,
                    baseFontSizeSp = fontSizeSp.value,
                    useBoxBg = useBoxBg,
                    boxBg = boxBg,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = topPadding, start = bounds.leftInset.dp, end = bounds.rightInset.dp)
                        .widthIn(max = maxSubtitleWidthDp),
                )
            }
            if (centerCues.isNotEmpty()) {
                SubtitleCueStack(
                    cues = centerCues,
                    fillStyle = fillStyle,
                    strokeStyle = strokeStyle,
                    baseFontSizeSp = fontSizeSp.value,
                    useBoxBg = useBoxBg,
                    boxBg = boxBg,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(start = bounds.leftInset.dp, end = bounds.rightInset.dp)
                        .widthIn(max = maxSubtitleWidthDp),
                )
            }
            if (bottomCues.isNotEmpty()) {
                SubtitleCueStack(
                    cues = bottomCues,
                    fillStyle = fillStyle,
                    strokeStyle = strokeStyle,
                    baseFontSizeSp = fontSizeSp.value,
                    useBoxBg = useBoxBg,
                    boxBg = boxBg,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = bottomPadding, start = bounds.leftInset.dp, end = bounds.rightInset.dp)
                        .widthIn(max = maxSubtitleWidthDp),
                )
            }
        }
    }
}

@Composable
private fun SubtitleCueStack(
    cues: List<AndroidSubtitleCue>,
    fillStyle: TextStyle,
    strokeStyle: TextStyle,
    baseFontSizeSp: Float,
    useBoxBg: Boolean,
    boxBg: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier,
    ) {
        for (cue in cues) {
            val rawText = cue.text.orEmpty()
            val styledFill = remember(rawText, cue.spans, baseFontSizeSp) {
                buildStyledSubtitleText(rawText, cue.spans, baseFontSizeSp, includeColor = true)
            }
            val styledStroke = remember(rawText, cue.spans, baseFontSizeSp) {
                buildStyledSubtitleText(rawText, cue.spans, baseFontSizeSp, includeColor = false)
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = if (useBoxBg) {
                    Modifier
                        .background(boxBg, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                } else {
                    Modifier.padding(horizontal = 8.dp, vertical = 1.dp)
                },
            ) {
                if (!useBoxBg) {
                    Text(text = styledStroke, style = strokeStyle)
                }
                Text(text = styledFill, style = fillStyle)
            }
        }
    }
}

private fun buildStyledSubtitleText(
    text: String,
    spans: List<dev.aurefin.core.player.android.AndroidSubtitleSpan>,
    baseFontSizeSp: Float,
    includeColor: Boolean,
): AnnotatedString = buildAnnotatedString {
    append(text)
    for (span in spans) {
        val start = span.start.coerceIn(0, text.length)
        val end = span.end.coerceIn(start, text.length)
        if (end <= start) continue
        val spanColor = span.argbColor
        addStyle(
            style = SpanStyle(
                color = if (includeColor && spanColor != null) Color(spanColor) else Color.Unspecified,
                fontWeight = if (span.bold) FontWeight.Bold else null,
                fontStyle = if (span.italic) FontStyle.Italic else null,
                textDecoration = if (span.underline) TextDecoration.Underline else null,
                fontSize = span.relativeSize?.let { (baseFontSizeSp * it).sp } ?: androidx.compose.ui.unit.TextUnit.Unspecified,
            ),
            start = start,
            end = end,
        )
    }
}

internal fun computeOsdBottomAvoidDp(containerHeightDp: Float): Float {
    val safeH = containerHeightDp.coerceAtLeast(0f)
    return if (safeH < 520f) {
        // Short phone landscape (360-411dp): clear the wavy seekbar (~128-133dp from bottom)
        // while staying below the upward-shifted center transport row (~172-197dp from bottom).
        (safeH * 0.36f).coerceIn(136f, 152f)
    } else {
        minOf(188f, safeH * 0.36f)
    }
}

internal fun computeSubtitleBottomPaddingDp(
    containerHeightDp: Float,
    renderedHeightDp: Float,
    letterboxBottomDp: Float,
    verticalPosition: Int,
    controlsVisible: Boolean,
    safeBottomInsetDp: Float = 0f,
): Float {
    val safeRenderedH = renderedHeightDp.coerceAtLeast(0f)
    val safeLetterboxBottom = letterboxBottomDp.coerceAtLeast(0f)
    val minAboveVideoBottom = (safeRenderedH * 0.08f).coerceIn(18f, 56f)
    val userMarginAboveBottom = safeRenderedH * ((100 - verticalPosition.coerceIn(10, 100)) / 100f)
    val anchoredToVideo = safeLetterboxBottom + maxOf(userMarginAboveBottom, minAboveVideoBottom)
    val baseBottomPadding = maxOf(anchoredToVideo, safeBottomInsetDp.coerceAtLeast(0f))
    // Lift bottom subtitles above the dock + seekbar when OSD controls are visible.
    val bottomControlAvoidDp = computeOsdBottomAvoidDp(containerHeightDp)
    return if (controlsVisible) maxOf(baseBottomPadding, bottomControlAvoidDp) else baseBottomPadding
}

internal fun isTelevisionUiMode(context: Context): Boolean {
    val fromService = (context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager)?.currentModeType
    val modeType = fromService ?: (context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK)
    return modeType == Configuration.UI_MODE_TYPE_TELEVISION
}

internal fun readAppVersionName(context: Context): String = runCatching {
    context.packageManager.getPackageInfo(
        context.packageName,
        PackageManager.PackageInfoFlags.of(0),
    ).versionName
}.getOrNull()?.takeIf { it.isNotBlank() } ?: "0.4.2"

internal fun formatAndroidDeviceName(manufacturer: String?, model: String?): String {
    val mfg = manufacturer.orEmpty().trim()
    val mdl = model.orEmpty().trim()
    return when {
        mdl.isBlank() -> mfg.ifBlank { "Android" }
        mfg.isBlank() -> mdl
        mdl.startsWith(mfg, ignoreCase = true) -> mdl
        else -> "$mfg $mdl"
    }
}

internal fun currentAbi(): String {
    val abis = if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS
    return abis.firstOrNull { it == "arm64-v8a" || it == "armeabi-v7a" }
        ?: abis.firstOrNull()
        ?: if (Process.is64Bit()) "arm64-v8a" else "armeabi-v7a"
}
