package dev.aurefin.feature.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.BrightnessHigh
import androidx.compose.material.icons.rounded.BrightnessLow
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberSliderState
import dev.aurefin.core.designsystem.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinMediaBadge
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.AurefinMotionRuntime
import dev.aurefin.core.designsystem.LocalInputMode
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.designsystem.expressiveInteractiveScale
import dev.aurefin.core.designsystem.expressivePointerHand
import dev.aurefin.core.designsystem.rememberMouseOnlyHoverState
import dev.aurefin.core.jellyfin.JellyfinMediaSegment
import dev.aurefin.core.jellyfin.JellyfinMediaSegmentType
import dev.aurefin.core.jellyfin.JellyfinPlaybackPlan
import dev.aurefin.core.player.PlayerEngineState
import dev.aurefin.core.player.PlayerPlaybackStatus
import dev.aurefin.core.player.PlayerStatsState
import dev.aurefin.core.player.PlayerTimeState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Full transparent Material 3 Expressive OSD rendered inside the companion overlay Window.
 * Uses tonal surface hierarchy and crisp vertical gradient scrims (strictly zero Modifier.blur).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlayerOsdContent(
    controller: PlayerSessionController,
    isFullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    supportsFullscreenToggle: Boolean = true,
    touchGestureEngine: PlayerTouchGestureEngine? = null,
) {
    val isTouch = LocalInputMode.current.isTouchLike
    val uiState by controller.uiState.collectAsState()
    val mpvState by controller.mpvState.collectAsState()
    val trackState by controller.trackState.collectAsState()
    val showControls = controller.shouldShowOsdControls(mpvState, uiState)

    val topScrim = remember {
        Brush.verticalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Black.copy(alpha = 0.25f), Color.Transparent),
        )
    }
    val bottomScrim = remember {
        Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.35f), Color.Black.copy(alpha = 0.86f)),
        )
    }

    val lastMovePokeMs = remember { longArrayOf(0L) }
    val lastMovePos = remember { floatArrayOf(Float.NaN, Float.NaN) }

    // Pure-black cinema curtain over the heavyweight HWND until libmpv has actually presented its
    // first frame. The latch lives on the session controller because the OSD overlay window
    // unmounts this composable whenever controls auto-hide; keeping it here would re-arm the
    // curtain and blank the video every time the OSD is poked back open mid-playback.
    val hasRenderedFirstFrame by controller.firstFrameReady.collectAsState()
    val showStartupBlackout = !hasRenderedFirstFrame &&
        mpvState.isNativeAvailable &&
        uiState.errorMessage == null &&
        mpvState.errorMessage == null

    val hideCursor = !isTouch && controller.shouldHideCursor(mpvState, uiState)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .aurefinHidePointerCursor(hideCursor)
            .aurefinDesktopPointerEvents(
                onMove = { event ->
                    if (!isTouch && !uiState.isScreenLocked) {
                        val pos = event.changes.firstOrNull()?.position
                        if (pos != null) {
                            val prevX = lastMovePos[0]
                            val prevY = lastMovePos[1]
                            if (prevX.isNaN() || prevY.isNaN()) {
                                // Seed initial pointer position without poking so synthetic
                                // Compose Move events dispatched on layout/recomposition while
                                // the cursor is stationary never reset the OSD auto-hide timer.
                                lastMovePos[0] = pos.x
                                lastMovePos[1] = pos.y
                            } else if (abs(pos.x - prevX) >= 3f || abs(pos.y - prevY) >= 3f) {
                                lastMovePos[0] = pos.x
                                lastMovePos[1] = pos.y
                                val now = System.currentTimeMillis()
                                if (now - lastMovePokeMs[0] >= 250L) {
                                    lastMovePokeMs[0] = now
                                    controller.pokeOsd()
                                }
                            }
                        }
                    }
                },
                onScroll = { event ->
                    if (!uiState.isScreenLocked) {
                        val scrollY = event.changes.firstOrNull()?.scrollDelta?.y ?: 0f
                        if (scrollY != 0f) {
                            controller.adjustVolume(if (scrollY < 0f) +5 else -5)
                        }
                    }
                },
            ),
    ) {
        val isNarrow = maxWidth < 820.dp

        // Smooth black curtain covering the unpainted HWND before the first video frame is ready
        AnimatedVisibility(
            visible = showStartupBlackout,
            enter = fadeIn(AurefinMotion.slowedTween(120)),
            exit = fadeOut(
                AurefinMotion.slowedTween(
                    durationMillis = 280,
                    easing = AurefinMotion.Curves.EmphasizedDecelerate,
                ),
            ),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black),
            )
        }

        // Middle interactive hit-target: unified gesture engine handles long-press 2x, horizontal seek,
        // and full-screen vertical volume in BOTH desktop and tablet modes, while branching tap/double-tap by mode.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (touchGestureEngine != null) {
                        Modifier.pointerInput(touchGestureEngine) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                touchGestureEngine.onPointerDown(down.position.x, down.position.y, w, h)
                                var lastX = down.position.x
                                var lastY = down.position.y
                                var cancelled = false
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    lastX = change.position.x
                                    lastY = change.position.y
                                    if (!change.pressed) {
                                        break
                                    }
                                    if (change.isConsumed) {
                                        cancelled = true
                                        break
                                    }
                                    touchGestureEngine.onPointerMove(lastX, lastY, w, h)
                                }
                                if (cancelled) {
                                    touchGestureEngine.onPointerCancel()
                                } else {
                                    touchGestureEngine.onPointerUp(lastX, lastY, w, h)
                                }
                            }
                        }
                    } else {
                        Modifier.pointerInput(uiState.activeDrawer, showControls, uiState.isScreenLocked) {
                            detectTapGestures(
                                onTap = {
                                    if (uiState.isScreenLocked) {
                                        controller.pokeUnlockButton()
                                    } else if (uiState.activeDrawer != null) {
                                        controller.closeDrawer()
                                    } else if (!showControls) {
                                        controller.pokeOsd()
                                    } else if (mpvState.isNativeAvailable) {
                                        controller.togglePlayPause()
                                    }
                                },
                                onDoubleTap = {
                                    if (!uiState.isScreenLocked && supportsFullscreenToggle) {
                                        onToggleFullscreen()
                                        controller.pokeOsd()
                                    }
                                },
                            )
                        }
                    },
                ),
        )

        // Top Bar with title & live playback summary
        AnimatedVisibility(
            visibleState = rememberVisibilityState(showControls),
            enter = if (AurefinMotionRuntime.reduceMotion) fadeIn(AurefinMotion.slowedTween(160)) else fadeIn(AurefinMotion.slowedTween(130)) + slideInVertically(initialOffsetY = { -it / 4 }, animationSpec = AurefinMotion.slowedTween(150)),
            exit = if (AurefinMotionRuntime.reduceMotion) fadeOut(AurefinMotion.slowedTween(120)) else fadeOut(AurefinMotion.slowedTween(110)) + slideOutVertically(targetOffsetY = { -it / 5 }, animationSpec = AurefinMotion.slowedTween(110)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(topScrim)
                    .padding(horizontal = 24.dp, vertical = 20.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    AurefinExpressiveIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "返回",
                        onClick = onBack,
                        size = 42.dp,
                        iconSize = 22.dp,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.86f),
                        contentColor = MaterialTheme.colorScheme.onSurface,
                    )

                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = uiState.launch.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val liveInfoSummary = remember(mpvState, uiState.plan, uiState.launch.subtitle, isNarrow) {
                            buildLiveHeaderSummary(
                                subtitle = uiState.launch.subtitle,
                                mpvState = mpvState,
                                plan = uiState.plan,
                                compact = isNarrow,
                            )
                        }
                        if (liveInfoSummary.isNotBlank()) {
                            Text(
                                text = liveInfoSummary,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.82f),
                                maxLines = if (isNarrow) 2 else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (!isNarrow && !isTouch) {
                            uiState.plan?.let { plan ->
                                AurefinMediaBadge(text = plan.playMethod.displayLabel, emphasized = true)
                                val resBadge = if (mpvState.videoWidth > 0 && mpvState.videoHeight > 0) {
                                    "${mpvState.videoWidth}×${mpvState.videoHeight}"
                                } else {
                                    plan.videoResolution
                                }
                                resBadge?.let { AurefinMediaBadge(text = it) }
                                plan.videoRange?.let { AurefinMediaBadge(text = it, emphasized = true) }
                            }
                            if (mpvState.isNativeAvailable) {
                                AurefinMediaBadge(text = "HW: ${mpvState.hardwareDecoder}")
                            }
                            AurefinExpressiveIconButton(
                                icon = Icons.Rounded.Keyboard,
                                contentDescription = "快捷键说明 (H / ?)",
                                onClick = { controller.toggleShortcutsHelp() },
                                selected = uiState.showShortcutsHelp,
                                size = 40.dp,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (isNarrow) {
                            AurefinExpressiveIconButton(
                                icon = Icons.Rounded.Info,
                                contentDescription = "播放信息 (I)",
                                onClick = { controller.toggleStatsOverlay() },
                                selected = uiState.showStatsOverlay,
                                size = 40.dp,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (supportsFullscreenToggle) {
                            AurefinExpressiveIconButton(
                                icon = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = if (isFullscreen) "退出全屏" else "全屏",
                                onClick = onToggleFullscreen,
                                size = 40.dp,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        // Live Playback Info ("Stats for Nerds") Floating Card (Shortcut: I)
        AnimatedVisibility(
            visibleState = rememberVisibilityState(uiState.showStatsOverlay && mpvState.isNativeAvailable),
            enter = fadeIn(AurefinMotion.slowedTween(200)),
            exit = fadeOut(AurefinMotion.slowedTween(150)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 24.dp, top = if (showControls) 94.dp else 24.dp),
        ) {
            PlayerStatsOverlayCard(
                statsFlow = controller.statsState,
                timeFlow = controller.timeState,
                plan = uiState.plan,
                mpvState = mpvState,
                onClose = { controller.toggleStatsOverlay() },
            )
        }

        // Left-center Screen Lock / Unlock button (48dp touch-friendly) for tablet viewing
        val showLockBtn = mpvState.isNativeAvailable &&
            ((isTouch && showControls && uiState.activeDrawer == null) ||
                (uiState.isScreenLocked && uiState.lockUnlockButtonVisible))
        AnimatedVisibility(
            visibleState = rememberVisibilityState(showLockBtn),
            enter = fadeIn(AurefinMotion.slowedTween(140)),
            exit = fadeOut(AurefinMotion.slowedTween(120)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 20.dp),
        ) {
            AurefinExpressiveIconButton(
                icon = if (uiState.isScreenLocked) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                contentDescription = if (uiState.isScreenLocked) "解锁屏幕" else "锁定屏幕防误触",
                onClick = { controller.toggleScreenLock() },
                selected = uiState.isScreenLocked,
                size = 48.dp,
                iconSize = 22.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        }

        // Animation-free lightweight gesture HUD (zero 60fps AnimatedContent churn on ARM64 layered window)
        val activeHud = uiState.gestureHud
        if (activeHud is PlayerGestureHud.SpeedBoost) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 24.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FastForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = String.format(Locale.US, "%.1f× 倍速中", activeHud.speed),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                    )
                }
            }
        } else if (activeHud != null) {
            PlayerGestureHudCenterPill(
                hud = activeHud,
                modifier = Modifier.align(Alignment.Center),
            )
        }

        // Center Status Overlay (Buffering / Error / Native Missing / Action Toast)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp),
        ) {
            when {
                !mpvState.isNativeAvailable -> {
                    MpvUnavailableCard(
                        title = uiState.launch.title,
                        reason = mpvState.unavailableReason ?: "未检测到 libmpv-2.dll",
                        planUrl = uiState.plan?.streamUrl,
                        onBack = onBack,
                    )
                }

                uiState.errorMessage != null || mpvState.errorMessage != null -> {
                    PlaybackErrorCard(
                        message = uiState.errorMessage ?: mpvState.errorMessage.orEmpty(),
                        onRetry = { controller.retryLoad() },
                        onBack = onBack,
                    )
                }

                uiState.isLoadingPlan || mpvState.status == PlayerPlaybackStatus.LOADING || mpvState.isBuffering -> {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
                        ) {
                            // Low-frequency (2Hz) dot pulse avoids 60fps full-screen UpdateLayeredWindow
                            // readbacks on Windows transparent overlay windows during ARM64 buffering.
                            LowFrequencyBufferingDots()
                            Text(
                                text = if (uiState.isLoadingPlan) "正在与 Jellyfin 协商 Direct Play..." else "正在缓冲硬件解码流...",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            // Quick OSD action toast pill (volume / seek / speed / track switch)
            AnimatedVisibility(
                visibleState = rememberVisibilityState(uiState.toastMessage != null),
                enter = fadeIn(AurefinMotion.slowedTween(160)),
                exit = fadeOut(AurefinMotion.slowedTween(120)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(bottom = 120.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.92f),
                ) {
                    AnimatedContent(
                        targetState = uiState.toastMessage,
                        transitionSpec = {
                            fadeIn(AurefinMotion.slowedTween(180)) togetherWith fadeOut(AurefinMotion.slowedTween(110))
                        },
                        label = "osdToastText",
                    ) { msg ->
                        Text(
                            text = msg.orEmpty(),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        // Keyboard Shortcuts Help Floating Card (Shortcut: H or ?)
        AnimatedVisibility(
            visibleState = rememberVisibilityState(uiState.showShortcutsHelp),
            enter = if (AurefinMotionRuntime.reduceMotion) fadeIn(AurefinMotion.slowedTween(160)) else fadeIn(AurefinMotion.slowedTween(130)) + scaleIn(initialScale = 0.94f, animationSpec = AurefinMotion.fastSpatialSpring()),
            exit = if (AurefinMotionRuntime.reduceMotion) fadeOut(AurefinMotion.slowedTween(120)) else fadeOut(AurefinMotion.slowedTween(100)) + scaleOut(targetScale = 0.95f, animationSpec = AurefinMotion.slowedTween(100)),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp),
        ) {
            PlayerShortcutsHelpCard(onClose = { controller.closeShortcutsHelp() })
        }

        // Bottom-Right Floating Skip Segment Pill (Intro / Outro / Recap — placement-only offset, zero relayout)
        val activeSegment = uiState.activeSegment
        val skipPillLiftPx = with(LocalDensity.current) { 132.dp.toPx() }
        val skipPillLift = animateFloatAsState(
            targetValue = if (showControls) skipPillLiftPx else 0f,
            animationSpec = AurefinMotion.fastSpatialSpring(),
            label = "skipPillLift",
        )
        val skipPillModifier = Modifier
            .padding(end = 28.dp, bottom = 32.dp)
            .offset {
                val lift = if (AurefinMotionRuntime.reduceMotion) {
                    if (showControls) skipPillLiftPx else 0f
                } else {
                    skipPillLift.value
                }
                IntOffset(0, -lift.roundToInt())
            }
        AnimatedVisibility(
            visibleState = rememberVisibilityState(mpvState.isNativeAvailable && activeSegment != null && uiState.activeDrawer == null),
            enter = if (AurefinMotionRuntime.reduceMotion) fadeIn(AurefinMotion.slowedTween(160)) else fadeIn(AurefinMotion.slowedTween(150)) + slideInHorizontally(initialOffsetX = { it / 2 }, animationSpec = AurefinMotion.fastSpatialSpring()),
            exit = if (AurefinMotionRuntime.reduceMotion) fadeOut(AurefinMotion.slowedTween(120)) else fadeOut(AurefinMotion.slowedTween(120)) + slideOutHorizontally(targetOffsetX = { it / 2 }, animationSpec = AurefinMotion.slowedTween(120)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .then(skipPillModifier),
        ) {
            if (activeSegment != null) {
                SkipSegmentFloatingPill(
                    segment = activeSegment,
                    hasNextEpisode = uiState.hasNextEpisode,
                    onSkip = { controller.skipActiveSegment() },
                    onDismiss = { controller.dismissActiveSegment() },
                )
            }
        }

        // Bottom-Right Auto-Play Next Episode Countdown Card
        val countdownSec = uiState.nextEpisodeCountdownSeconds
        AnimatedVisibility(
            visibleState = rememberVisibilityState(mpvState.isNativeAvailable && countdownSec != null && uiState.nextEpisodeTitle != null),
            enter = if (AurefinMotionRuntime.reduceMotion) fadeIn(AurefinMotion.slowedTween(160)) else fadeIn(AurefinMotion.slowedTween(160)) + slideInHorizontally(initialOffsetX = { it / 2 }, animationSpec = AurefinMotion.fastSpatialSpring()),
            exit = if (AurefinMotionRuntime.reduceMotion) fadeOut(AurefinMotion.slowedTween(120)) else fadeOut(AurefinMotion.slowedTween(120)) + slideOutHorizontally(targetOffsetX = { it / 2 }, animationSpec = AurefinMotion.slowedTween(120)),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .then(skipPillModifier),
        ) {
            if (countdownSec != null && uiState.nextEpisodeTitle != null) {
                NextEpisodeCountdownCard(
                    nextTitle = uiState.nextEpisodeTitle.orEmpty(),
                    countdownSeconds = countdownSec,
                    onPlayNow = { controller.playNextEpisode() },
                    onCancel = { controller.cancelNextEpisodeCountdown() },
                )
            }
        }

        // Bottom M3 Expressive Floating Control Dock
        AnimatedVisibility(
            visibleState = rememberVisibilityState(mpvState.isNativeAvailable && showControls),
            enter = if (AurefinMotionRuntime.reduceMotion) fadeIn(AurefinMotion.slowedTween(160)) else fadeIn(AurefinMotion.slowedTween(130)) + slideInVertically(initialOffsetY = { it / 5 }, animationSpec = AurefinMotion.slowedTween(150)),
            exit = if (AurefinMotionRuntime.reduceMotion) fadeOut(AurefinMotion.slowedTween(120)) else fadeOut(AurefinMotion.slowedTween(110)) + slideOutVertically(targetOffsetY = { it / 6 }, animationSpec = AurefinMotion.slowedTween(110)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bottomScrim)
                    .padding(horizontal = 28.dp, vertical = 22.dp),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val currentPlan = uiState.plan
                    val currentTrickplay = currentPlan?.trickplay
                    ExpressiveSeekBar(
                        timeStateFlow = controller.timeState,
                        chapters = uiState.chapters,
                        segments = uiState.mediaSegments,
                        onSeekCommit = { sec -> controller.seekAbsolute(sec) },
                        onScrubbingChanged = { scrubbing -> controller.setScrubbing(scrubbing) },
                        onPointerActivity = { controller.pokeOsd() },
                        isPlaying = mpvState.isPlaying,
                        trickplay = currentTrickplay,
                        peekTrickplayTile = if (currentPlan != null && currentTrickplay != null) {
                            { tileIndex ->
                                val key = "${currentPlan.itemId}:${currentPlan.mediaSourceId}:${currentTrickplay.width}:$tileIndex"
                                controller.trickplayCache.peek(key)
                            }
                        } else {
                            null
                        },
                        loadTrickplayTile = if (currentPlan != null && currentTrickplay != null) {
                            { tileIndex ->
                                val url = currentPlan.trickplayTileUrl(tileIndex)
                                if (url != null) {
                                    val key = "${currentPlan.itemId}:${currentPlan.mediaSourceId}:${currentTrickplay.width}:$tileIndex"
                                    controller.trickplayCache.getOrLoad(
                                        key = key,
                                        url = url,
                                        authHeader = currentPlan.authHeader,
                                    )
                                } else {
                                    null
                                }
                            }
                        } else {
                            null
                        },
                    )

                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                        ) {
                            // Left transport controls + volume
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (uiState.launch.episodeQueue.size > 1) {
                                    AurefinExpressiveIconButton(
                                        icon = Icons.Rounded.SkipPrevious,
                                        contentDescription = "上一集 (P)",
                                        onClick = { controller.playPreviousEpisode() },
                                        enabled = uiState.hasPreviousEpisode,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                    )
                                }

                                AurefinExpressiveIconButton(
                                    icon = Icons.Rounded.Replay10,
                                    contentDescription = "快退 10 秒",
                                    onClick = { controller.seekRelative(-10.0) },
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                )

                                ExpressivePlayPauseButton(
                                    isPlaying = mpvState.isPlaying,
                                    onClick = { controller.togglePlayPause() },
                                )

                                AurefinExpressiveIconButton(
                                    icon = Icons.Rounded.Forward10,
                                    contentDescription = "快进 10 秒",
                                    onClick = { controller.seekRelative(10.0) },
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                )

                                if (uiState.launch.episodeQueue.size > 1) {
                                    AurefinExpressiveIconButton(
                                        icon = Icons.Rounded.SkipNext,
                                        contentDescription = "下一集 (N)",
                                        onClick = { controller.playNextEpisode() },
                                        enabled = uiState.hasNextEpisode,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                    )
                                }

                                if (!isNarrow) {
                                    Spacer(Modifier.width(4.dp))

                                    VolumeControlCluster(
                                        mpvState = mpvState,
                                        onToggleMute = { controller.toggleMute() },
                                        onVolumeChange = { controller.setVolume(it) },
                                    )
                                }
                            }

                            // Right utility pills (collapse text labels to compact icons on narrow screens)
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 4.dp else 8.dp),
                            ) {
                                if (!isNarrow) {
                                    OsdActionPill(
                                        label = "信息",
                                        icon = Icons.Rounded.Info,
                                        selected = uiState.showStatsOverlay,
                                        onClick = { controller.toggleStatsOverlay() },
                                    )
                                }
                                OsdActionPill(
                                    label = String.format(Locale.US, "%.2gx", mpvState.speed),
                                    selected = uiState.activeDrawer == PlayerDrawerTab.SETTINGS,
                                    onClick = { controller.toggleDrawer(PlayerDrawerTab.SETTINGS) },
                                )
                                if (isNarrow) {
                                    AurefinExpressiveIconButton(
                                        icon = Icons.Rounded.Subtitles,
                                        contentDescription = "音轨 / 字幕",
                                        selected = uiState.activeDrawer == PlayerDrawerTab.TRACKS,
                                        onClick = { controller.toggleDrawer(PlayerDrawerTab.TRACKS) },
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                    )
                                } else {
                                    OsdActionPill(
                                        label = "音轨 / 字幕",
                                        icon = Icons.Rounded.Subtitles,
                                        selected = uiState.activeDrawer == PlayerDrawerTab.TRACKS,
                                        onClick = { controller.toggleDrawer(PlayerDrawerTab.TRACKS) },
                                    )
                                }
                                AurefinExpressiveIconButton(
                                    icon = Icons.Rounded.Tune,
                                    contentDescription = "解码与设置",
                                    selected = uiState.activeDrawer == PlayerDrawerTab.SETTINGS,
                                    onClick = { controller.toggleDrawer(PlayerDrawerTab.SETTINGS) },
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                )
                                if (supportsFullscreenToggle) {
                                    AurefinExpressiveIconButton(
                                        icon = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                        contentDescription = if (isFullscreen) "退出全屏" else "全屏",
                                        onClick = onToggleFullscreen,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Preserve the last open tab during the drawer exit glide so closing SETTINGS never flashes TRACKS
        var renderedDrawerTab by remember { mutableStateOf(PlayerDrawerTab.TRACKS) }
        val currentDrawer = uiState.activeDrawer
        if (currentDrawer != null && renderedDrawerTab != currentDrawer) {
            renderedDrawerTab = currentDrawer
        }

        // Right-edge side tonal drawer: full-width M3E Emphasized glide (zero saveLayer alpha churn)
        AnimatedVisibility(
            visibleState = rememberVisibilityState(uiState.activeDrawer != null),
            enter = if (AurefinMotionRuntime.reduceMotion) fadeIn(AurefinMotion.slowedTween(160)) else slideInHorizontally(
                initialOffsetX = { it + 64 },
                animationSpec = AurefinMotion.slowedTween(durationMillis = 230, easing = AurefinMotion.Curves.EmphasizedDecelerate),
            ),
            exit = if (AurefinMotionRuntime.reduceMotion) fadeOut(AurefinMotion.slowedTween(120)) else slideOutHorizontally(
                targetOffsetX = { it + 64 },
                animationSpec = AurefinMotion.slowedTween(durationMillis = 175, easing = AurefinMotion.Curves.EmphasizedAccelerate),
            ),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(top = 20.dp, end = 20.dp, bottom = 20.dp),
        ) {
            PlayerTrackDrawer(
                activeTab = renderedDrawerTab,
                mpvState = mpvState,
                trackState = trackState,
                plan = uiState.plan,
                chapters = uiState.chapters,
                episodeQueue = uiState.launch.episodeQueue,
                currentQueueIndex = uiState.launch.currentQueueIndex,
                qualityPreset = uiState.qualityPreset,
                hardwareCapabilitiesSummary = uiState.hardwareCapabilitiesSummary,
                autoSkipIntro = uiState.autoSkipIntro,
                autoSkipOutro = uiState.autoSkipOutro,
                autoPlayNextEpisode = uiState.autoPlayNextEpisode,
                onSelectTab = { tab -> controller.toggleDrawer(tab) },
                onSelectAudio = { id -> controller.selectAudioTrack(id) },
                onSelectSubtitle = { id -> controller.selectSubtitleTrack(id) },
                onAdjustSubtitleDelay = { delta -> controller.adjustSubtitleDelay(delta) },
                onResetSubtitleDelay = { controller.resetSubtitleDelay() },
                onApplySubtitleStyle = { style, label -> controller.applySubtitleStyle(style, label) },
                onLoadLocalSubtitle = { controller.pickAndLoadLocalSubtitle() },
                onSeekToChapter = { sec ->
                    controller.seekAbsolute(sec)
                    controller.closeDrawer()
                },
                onJumpToQueueIndex = { idx -> controller.jumpToQueueIndex(idx) },
                onSelectSpeed = { spd -> controller.setSpeed(spd) },
                onSelectAspectRatio = { mode -> controller.setAspectRatioMode(mode) },
                onSelectQualityPreset = { preset -> controller.selectQualityPreset(preset) },
                onSelectHwdec = { mode -> controller.setHardwareDecodeMode(mode) },
                onToggleLoudnessBoost = { controller.toggleLoudnessBoost() },
                onToggleAutoSkipIntro = { controller.toggleAutoSkipIntro() },
                onToggleAutoSkipOutro = { controller.toggleAutoSkipOutro() },
                onToggleAutoPlayNextEpisode = { controller.toggleAutoPlayNextEpisode() },
                onClose = { controller.closeDrawer() },
            )
        }
    }
}

@Composable
private fun rememberVisibilityState(visible: Boolean): MutableTransitionState<Boolean> {
    // Initialize at false so the very first mount with visible=true also plays `enter` transition
    val state = remember { MutableTransitionState(false) }
    SideEffect { state.targetState = visible }
    return state
}

@Composable
private fun LowFrequencyBufferingDots() {
    var activeDot by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(450L)
            activeDot = (activeDot + 1) % 3
        }
    }
    val activeColor = MaterialTheme.colorScheme.primary
    val idleColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
    Row(
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (i in 0 until 3) {
            val emphasis = animateFloatAsState(
                targetValue = if (i == activeDot) 1f else 0f,
                animationSpec = AurefinMotion.effectsSpring(),
                label = "bufferDot_$i",
            )
            // Fixed slot + draw-phase radius/alpha interpolation: smooth transition, zero relayout
            Box(
                modifier = Modifier
                    .size(13.dp)
                    .drawBehind {
                        val t = emphasis.value
                        val radiusPx = (3.2f + 1.8f * t).dp.toPx()
                        drawCircle(
                            color = lerp(idleColor, activeColor, t.coerceIn(0f, 1f)),
                            radius = radiusPx,
                        )
                    },
            )
        }
    }
}

@Composable
private fun ExpressivePlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val (hoveredState, mouseHoverModifier) = rememberMouseOnlyHoverState()
    val hovered = hoveredState.value
    val pressed by interactionSource.collectIsPressedAsState()
    val corner by animateDpAsState(
        targetValue = when {
            pressed -> 11.dp
            isPlaying -> 16.dp
            else -> 26.dp
        },
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "playPauseMorphCorner",
    )
    val shape = RoundedCornerShape(corner)

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.primary,
        contentColor = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier
            .size(width = 56.dp, height = 48.dp)
            .then(mouseHoverModifier)
            .expressivePointerHand()
            .expressiveInteractiveScale(hovered = hovered, pressed = pressed, hoverScale = 1.06f, pressScale = 0.92f)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (fadeIn(AurefinMotion.slowedTween(110)) + scaleIn(initialScale = 0.72f, animationSpec = AurefinMotion.fastSpatialSpring()))
                        .togetherWith(fadeOut(AurefinMotion.slowedTween(90)) + scaleOut(targetScale = 0.72f, animationSpec = AurefinMotion.slowedTween(90)))
                },
                label = "playPauseIcon",
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playing) "暂停" else "播放",
                    modifier = Modifier.size(28.dp),
                )
            }
        }
    }
}

@Composable
private fun VolumeControlCluster(
    mpvState: PlayerEngineState,
    onToggleMute: () -> Unit,
    onVolumeChange: (Int) -> Unit,
) {
    val displayVol = if (mpvState.isMuted) 0 else mpvState.volume.coerceIn(0, 200)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        AurefinExpressiveIconButton(
            icon = if (mpvState.isMuted || mpvState.volume == 0) {
                Icons.AutoMirrored.Rounded.VolumeOff
            } else {
                Icons.AutoMirrored.Rounded.VolumeUp
            },
            contentDescription = if (mpvState.isMuted) "取消静音" else "静音",
            onClick = onToggleMute,
            contentColor = MaterialTheme.colorScheme.onSurface,
        )
        val sliderState = rememberSliderState(
            value = displayVol.toFloat().coerceIn(0f, 150f),
            steps = 0,
            trackRange = 0f..150f,
        )
        LaunchedEffect(displayVol) {
            val target = displayVol.toFloat().coerceIn(0f, 150f)
            if (kotlin.math.abs(sliderState.value - target) > 0.5f) {
                sliderState.value = target
            }
        }
        Slider(
            state = sliderState,
            onValueChange = { v -> onVolumeChange(v.roundToInt()) },
            colors = SliderDefaults.colors(
                thumbColor = if (displayVol > 100) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                activeTrackColor = if (displayVol > 100) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f),
            ),
            modifier = Modifier.width(116.dp),
        )
        Text(
            text = "$displayVol%",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = if (displayVol > 100) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(36.dp),
        )
    }
}

@Composable
private fun OsdActionPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val (hoveredState, mouseHoverModifier) = rememberMouseOnlyHoverState()
    val hovered = hoveredState.value
    val pressed by interactionSource.collectIsPressedAsState()
    val corner = animateDpAsState(
        targetValue = when {
            pressed -> 9.dp
            selected -> 12.dp
            else -> 18.dp
        },
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "osdPillCorner",
    )
    val bg = animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            pressed -> MaterialTheme.colorScheme.surfaceContainerHighest
            hovered -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.94f)
            else -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f)
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "osdPillBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "osdPillFg",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .then(mouseHoverModifier)
            .expressivePointerHand()
            .expressiveInteractiveScale(hovered = hovered, pressed = pressed, hoverScale = 1.03f, pressScale = 0.945f)
            .drawBehind {
                val r = corner.value.toPx().coerceIn(0f, size.minDimension / 2f)
                drawRoundRect(color = bg.value, cornerRadius = CornerRadius(r, r))
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(16.dp),
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Medium,
            color = fg,
        )
    }
}

@Composable
private fun PlaybackErrorCard(
    message: String,
    onRetry: () -> Unit,
    onBack: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.4f)),
        modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(0.92f),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            Text(
                text = "播放出现异常",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.error,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = onRetry) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("重试")
                }
                FilledTonalButton(onClick = onBack) {
                    Text("返回详情页")
                }
            }
        }
    }
}

@Composable
fun MpvUnavailableCard(
    title: String,
    reason: String,
    planUrl: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = modifier.widthIn(max = 540.dp).fillMaxWidth(0.92f),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.padding(28.dp),
        ) {
            AurefinMediaBadge(text = "libmpv 原生库待部署", emphasized = true)
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = reason,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(12.dp),
                ) {
                    Text(
                        text = "部署方式：将 shinchiro mpv-winbuild-cmake 的 libmpv-2.dll 放入以下目录后重启：",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "• Windows x64: native-libs/win-x64/libmpv-2.dll\n• Windows ARM64: native-libs/win-arm64/libmpv-2.dll",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            if (!planUrl.isNullOrBlank()) {
                Text(
                    text = "Jellyfin Direct Play 协商已就绪，放好 DLL 后即可零拷贝 4K HDR 硬解直出。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Button(onClick = onBack) {
                Text("返回")
            }
        }
    }
}

internal fun buildLiveHeaderSummary(
    subtitle: String?,
    mpvState: PlayerEngineState,
    plan: JellyfinPlaybackPlan?,
    compact: Boolean = false,
): String {
    val parts = buildList {
        val maxSubLen = if (compact) 24 else 48
        subtitle
            ?.lineSequence()
            ?.firstOrNull()
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?.let { line -> add(if (line.length > maxSubLen) line.take(maxSubLen) + "…" else line) }
        if (mpvState.videoWidth > 0 && mpvState.videoHeight > 0) {
            add("${mpvState.videoWidth}×${mpvState.videoHeight}")
        } else {
            plan?.videoResolution?.let { add(it) }
        }
        (mpvState.videoCodec ?: plan?.videoCodec)?.takeIf { it.isNotBlank() }?.let { add(it.uppercase()) }
        plan?.videoRange?.takeIf { it.isNotBlank() }?.let { add(it) }
        if (mpvState.fps > 1.0) {
            add(
                if (compact) {
                    String.format(Locale.US, "%.0ffps", mpvState.fps)
                } else {
                    String.format(Locale.US, "%.2f fps", mpvState.fps)
                },
            )
        }
        if (mpvState.isNativeAvailable) {
            if (compact) {
                val hw = mpvState.hardwareDecoder.trim().lowercase()
                val isSw = hw.isBlank() || hw == "no" || hw == "none" || hw == "sw" || hw == "software"
                add(if (isSw) "软解" else "硬解")
            } else {
                add("解码 ${mpvState.hardwareDecoder}")
            }
        }
    }
    return parts.distinct().joinToString(" · ")
}

/**
 * Isolated leaf Composable for real-time playback diagnostics ("Stats for Nerds").
 * Subscribes to [statsFlow] and [timeFlow] directly so live bitrate / frame-drop / cache updates
 * never recompose the surrounding OSD controls.
 */
@Composable
private fun PlayerStatsOverlayCard(
    statsFlow: StateFlow<PlayerStatsState>,
    timeFlow: StateFlow<PlayerTimeState>,
    plan: JellyfinPlaybackPlan?,
    mpvState: PlayerEngineState,
    onClose: () -> Unit,
) {
    val stats by statsFlow.collectAsState()
    val timeState = timeFlow.collectAsState()
    val bufferedTenths by remember {
        derivedStateOf { (timeState.value.bufferedSeconds * 10.0).toInt() }
    }

    val resolutionText = when {
        stats.videoWidth > 0 && stats.videoHeight > 0 -> "${stats.videoWidth}×${stats.videoHeight}"
        !plan?.videoResolution.isNullOrBlank() -> plan.videoResolution.orEmpty()
        else -> "-"
    }
    val codecText = listOfNotNull(
        stats.videoFormat?.uppercase() ?: stats.videoCodec ?: plan?.videoCodec,
        stats.hwPixelFormat ?: stats.pixelFormat,
    ).joinToString(" / ").ifBlank { "-" }

    val colorText = listOfNotNull(
        plan?.videoRange,
        stats.colorPrimaries?.uppercase(),
        stats.colorGamma?.uppercase(),
    ).distinct().joinToString(" · ").ifBlank { "SDR" }

    val fpsText = buildString {
        val activeFps = if (stats.estimatedFps > 0.5) stats.estimatedFps else stats.containerFps
        if (activeFps > 0.5) {
            append(String.format(Locale.US, "%.2f fps", activeFps))
        } else {
            append("-")
        }
        if (stats.displayFps > 1.0) {
            append(String.format(Locale.US, " (屏 %.1f Hz)", stats.displayFps))
        }
    }

    val videoBitrateText = if (stats.videoBitrateBps > 0L) {
        String.format(Locale.US, "%.2f Mbps", stats.videoBitrateBps / 1_000_000.0)
    } else {
        "-"
    }

    val audioText = buildList {
        stats.audioCodec?.uppercase()?.let { add(it) }
        if (stats.audioChannels > 0) {
            val chLabel = when (stats.audioChannels) {
                2 -> "2.0"
                6 -> "5.1"
                8 -> "7.1"
                else -> "${stats.audioChannels}ch"
            }
            add(chLabel)
        }
        if (stats.audioSampleRate > 0) {
            add(String.format(Locale.US, "%.1f kHz", stats.audioSampleRate / 1000.0))
        }
        if (stats.audioBitrateBps > 0L) {
            add("${stats.audioBitrateBps / 1000} kbps")
        }
    }.joinToString(" · ").ifBlank { "-" }

    val isTouch = LocalInputMode.current.isTouchLike
    // Always use a high-contrast dark scrim surface over video regardless of app light/dark theme.
    val panelBg = Color(0xDF14171E)
    val panelBorder = Color.White.copy(alpha = 0.14f)
    val titleColor = Color.White
    val labelColor = Color.White.copy(alpha = 0.68f)
    val valueColor = Color.White.copy(alpha = 0.96f)
    val accentColor = Color(0xFF8FB4FF)
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = panelBg,
        border = BorderStroke(1.dp, panelBorder),
        shadowElevation = 8.dp,
        modifier = Modifier.widthIn(max = 368.dp).fillMaxWidth(0.92f),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = "实时播放信息",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = titleColor,
                    )
                }
                Text(
                    text = if (isTouch) "关闭" else "按 I 关闭",
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClose)
                        .padding(horizontal = if (isTouch) 12.dp else 6.dp, vertical = if (isTouch) 8.dp else 2.dp),
                )
            }

            StatsMetricRow("传输 / 容器", listOfNotNull(plan?.playMethod?.displayLabel, plan?.container).joinToString(" · ").ifBlank { "-" }, labelColor, valueColor)
            StatsMetricRow("渲染 / 硬解", "${mpvState.backendName} · ${stats.hwdecCurrent}", labelColor, valueColor)
            StatsMetricRow("视频规格", "$resolutionText ($codecText)", labelColor, valueColor)
            StatsMetricRow("动态范围 / 色域", colorText, labelColor, valueColor)
            StatsMetricRow("帧率 / 刷新率", fpsText, labelColor, valueColor)
            StatsMetricRow("实时视频码率", videoBitrateText, labelColor, valueColor)
            StatsMetricRow("音频流", audioText, labelColor, valueColor)
            StatsMetricRow("丢帧 (VO / 解码)", "${stats.droppedFramesVo} / ${stats.droppedFramesDecoder}", labelColor, valueColor)
            StatsMetricRow("网络缓冲", String.format(Locale.US, "%.1f 秒", bufferedTenths / 10.0), labelColor, valueColor)
        }
    }
}

@Composable
private fun StatsMetricRow(
    label: String,
    value: String,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    valueColor: Color = MaterialTheme.colorScheme.onSurface,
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

@Composable
private fun SkipSegmentFloatingPill(
    segment: JellyfinMediaSegment,
    hasNextEpisode: Boolean,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
) {
    val isTouch = LocalInputMode.current.isTouchLike
    val label = if (segment.type == JellyfinMediaSegmentType.OUTRO && hasNextEpisode) {
        "跳过片尾 · 下一集"
    } else {
        segment.type.skipActionLabel
    }
    val interactionSource = remember { MutableInteractionSource() }
    val rawHovered by interactionSource.collectIsHoveredAsState()
    val hovered = rawHovered && !isTouch
    val pressed by interactionSource.collectIsPressedAsState()

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.96f),
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
        shadowElevation = 10.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .expressivePointerHand(!isTouch)
                    .expressiveInteractiveScale(hovered = hovered, pressed = pressed, hoverScale = 1.03f, pressScale = 0.96f)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(interactionSource = interactionSource, indication = null, onClick = onSkip)
                    .padding(horizontal = 4.dp, vertical = if (isTouch) 8.dp else 4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.FastForward,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                if (!isTouch) {
                    AurefinMediaBadge(text = "Enter", emphasized = true)
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(if (isTouch) 44.dp else 28.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "忽略跳过提示",
                    modifier = Modifier.size(if (isTouch) 20.dp else 16.dp),
                )
            }
        }
    }
}

@Composable
private fun NextEpisodeCountdownCard(
    nextTitle: String,
    countdownSeconds: Int,
    onPlayNow: () -> Unit,
    onCancel: () -> Unit,
) {
    val isTouch = LocalInputMode.current.isTouchLike
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)),
        shadowElevation = 12.dp,
        modifier = Modifier.widthIn(max = 340.dp).fillMaxWidth(0.92f),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(18.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "${countdownSeconds} 秒后播放下一集",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (!isTouch) {
                    AurefinMediaBadge(text = "Enter")
                }
            }
            Text(
                text = nextTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Button(
                    onClick = onPlayNow,
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("立即播放")
                }
                FilledTonalButton(onClick = onCancel) {
                    Text("取消")
                }
            }
        }
    }
}

@Composable
private fun PlayerGestureHudCenterPill(
    hud: PlayerGestureHud,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.90f),
        shadowElevation = 6.dp,
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            val contentColor = MaterialTheme.colorScheme.inverseOnSurface
            when (hud) {
                is PlayerGestureHud.SeekPreview -> {
                    val sign = if (hud.deltaSeconds >= 0) "+" else ""
                    Text(
                        text = "${formatPlaybackTime(hud.targetSeconds)} (${sign}${hud.deltaSeconds}s)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                    )
                }

                is PlayerGestureHud.DoubleTapSeek -> {
                    val icon = if (hud.accumulatedSeconds >= 0) Icons.Rounded.Forward10 else Icons.Rounded.Replay10
                    val sign = if (hud.accumulatedSeconds >= 0) "+" else ""
                    Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(22.dp))
                    Text(
                        text = "${sign}${hud.accumulatedSeconds}s",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                    )
                }

                is PlayerGestureHud.Volume -> {
                    val icon = if (hud.percent <= 0) {
                        Icons.AutoMirrored.Rounded.VolumeOff
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    }
                    Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(22.dp))
                    Text(
                        text = "音量 ${hud.percent}%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                    )
                }

                is PlayerGestureHud.Brightness -> {
                    val icon = when {
                        hud.percent < 35 -> Icons.Rounded.BrightnessLow
                        hud.percent < 75 -> Icons.Rounded.BrightnessMedium
                        else -> Icons.Rounded.BrightnessHigh
                    }
                    Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(22.dp))
                    Text(
                        text = "亮度 ${hud.percent}%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                    )
                }

                is PlayerGestureHud.PlayPausePulse -> {
                    Icon(
                        imageVector = if (hud.isNowPlaying) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(28.dp),
                    )
                }

                is PlayerGestureHud.SpeedBoost -> Unit
            }
        }
    }
}

@Composable
private fun PlayerShortcutsHelpCard(onClose: () -> Unit) {
    val strings = aurefinStrings()
    val shortcuts = remember(strings) {
        listOf(
            "Space / K" to strings.shortcutPlayPause,
            "← / → (J / L)" to strings.shortcutSeek,
            "↑ / ↓ / Wheel" to strings.shortcutVolume,
            "M" to strings.shortcutMute,
            "F / F11 / 2x" to strings.shortcutFullscreen,
            "[ / ] / Backspace" to strings.shortcutSpeed,
            "A / S" to strings.shortcutTracks,
            "C / V" to strings.shortcutSubtitles,
            "N / P (PgDn/PgUp)" to strings.shortcutNextPrev,
            "Enter / Tab" to strings.shortcutSkipOrNext,
            "I" to strings.shortcutStats,
            "H / ?" to strings.shortcutHelp,
            "Esc" to strings.shortcutEsc,
        )
    }
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.36f)),
        shadowElevation = 14.dp,
        modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(0.92f),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(22.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Keyboard,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = strings.playerShortcutsTitle,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Text(
                    text = strings.playerShortcutsEscClose,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClose)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
            Spacer(Modifier.height(2.dp))
            for ((keys, desc) in shortcuts) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    AurefinMediaBadge(text = keys, emphasized = true)
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = desc,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
