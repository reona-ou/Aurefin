package dev.aurefin.feature.player

import dev.aurefin.core.designsystem.AurefinStringsRuntime
import dev.aurefin.core.designsystem.aurefinStrings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Battery0Bar
import androidx.compose.material.icons.rounded.Battery2Bar
import androidx.compose.material.icons.rounded.Battery4Bar
import androidx.compose.material.icons.rounded.Battery6Bar
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.Bookmarks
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
import androidx.compose.runtime.DisposableEffect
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
import kotlinx.coroutines.CancellationException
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
    renderPassiveOverlays: Boolean = true,
    showBatteryStatus: Boolean = true,
) {
    val isTouch = LocalInputMode.current.isTouchLike
    val uiState by controller.uiState.collectAsState()
    val mpvState by controller.mpvState.collectAsState()
    val trackState by controller.trackState.collectAsState()
    val showControls = controller.shouldShowOsdControls(mpvState, uiState)
    val clockText = rememberOsdClockText(enabled = showControls)
    val batteryStatus = rememberOsdBatteryStatus(enabled = showControls && showBatteryStatus)

    val topScrim = remember {
        Brush.verticalGradient(
            colors = listOf(Color.Black.copy(alpha = 0.78f), Color.Black.copy(alpha = 0.28f), Color.Transparent),
        )
    }
    val bottomScrim = remember {
        Brush.verticalGradient(
            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.36f), Color.Black.copy(alpha = 0.88f)),
        )
    }

    // Always clear desktop hover-lock zones when controls hide or the overlay unmounts
    DisposableEffect(controller, showControls) {
        if (!showControls) {
            controller.clearControlHoverZones()
        }
        onDispose {
            controller.clearControlHoverZones()
        }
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
                            } else if (abs(pos.x - prevX) >= 2f || abs(pos.y - prevY) >= 2f) {
                                lastMovePos[0] = pos.x
                                lastMovePos[1] = pos.y
                                val now = System.currentTimeMillis()
                                // Never throttle when OSD is hidden / fading out so mouse movement
                                // wakes controls immediately; only throttle auto-hide resets while visible.
                                if (!uiState.osdVisible || now - lastMovePokeMs[0] >= 250L) {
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
        val isVeryNarrow = maxWidth < 520.dp
        val isShortHeight = maxHeight < 460.dp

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
                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        if (event.changes.count { it.pressed } > 1) {
                                            cancelled = true
                                            break
                                        }
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                        if (change == null) {
                                            cancelled = true
                                            break
                                        }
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
                                } catch (e: CancellationException) {
                                    touchGestureEngine.onPointerCancel()
                                    throw e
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
                                    } else if (uiState.showShortcutsHelp) {
                                        controller.closeShortcutsHelp()
                                    } else if (isTouch && !showControls) {
                                        controller.pokeOsd()
                                    } else if (mpvState.isNativeAvailable) {
                                        controller.togglePlayPause()
                                    } else {
                                        controller.pokeOsd()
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

        // Top Bar with title & live playback summary (Fladder-style hover-lock)
        AnimatedVisibility(
            visibleState = rememberVisibilityState(showControls),
            enter = if (AurefinMotionRuntime.reduceMotion) {
                fadeIn(tween(90, easing = AurefinMotion.Curves.EmphasizedDecelerate))
            } else {
                fadeIn(tween(90, easing = AurefinMotion.Curves.EmphasizedDecelerate)) +
                    slideInVertically(
                        initialOffsetY = { -it / 6 },
                        animationSpec = tween(120, easing = AurefinMotion.Curves.EmphasizedDecelerate),
                    )
            },
            exit = if (AurefinMotionRuntime.reduceMotion) fadeOut(AurefinMotion.slowedTween(120)) else fadeOut(AurefinMotion.slowedTween(110)) + slideOutVertically(targetOffsetY = { -it / 5 }, animationSpec = AurefinMotion.slowedTween(110)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .aurefinDesktopPointerEvents(
                    onEnter = { if (!isTouch) controller.setControlZoneHovered("top", true) },
                    onExit = { if (!isTouch) controller.setControlZoneHovered("top", false) },
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(topScrim)
                    .padding(horizontal = 24.dp, vertical = if (isShortHeight) 12.dp else 20.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    AurefinExpressiveIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = aurefinStrings().back,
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
                        val headerStrings = aurefinStrings()
                        val liveInfoSummary = remember(mpvState, uiState.plan, uiState.launch.subtitle, isNarrow, headerStrings) {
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
                        OsdSystemStatusPill(
                            clockText = clockText,
                            battery = batteryStatus,
                            compact = isVeryNarrow || isShortHeight,
                        )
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
                                contentDescription = aurefinStrings().player.shortcutsCd,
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
                                contentDescription = if (isTouch) aurefinStrings().player.infoCd else aurefinStrings().player.infoShortcutCd,
                                onClick = { controller.toggleStatsOverlay(isTouch = isTouch) },
                                selected = uiState.showStatsOverlay,
                                size = 40.dp,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.82f),
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (supportsFullscreenToggle) {
                            AurefinExpressiveIconButton(
                                icon = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                contentDescription = if (isFullscreen) aurefinStrings().player.exitFullscreen else aurefinStrings().player.enterFullscreen,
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

        // Left-center Screen Lock / Unlock button (48dp touch-friendly) for tablet viewing
        val showLockBtn = mpvState.isNativeAvailable &&
            ((isTouch && showControls && uiState.activeDrawer == null) ||
                (uiState.isScreenLocked && uiState.lockUnlockButtonVisible))

        // Live Playback Info ("Stats for Nerds") Floating Card (Shortcut: I)
        // Shifts right of the 48dp left-center lock button when visible so they never overlap.
        val statsStartPadding = if (showLockBtn) 80.dp else 24.dp
        if (renderPassiveOverlays) {
            AnimatedVisibility(
                visibleState = rememberVisibilityState(uiState.showStatsOverlay && mpvState.isNativeAvailable),
                enter = fadeIn(AurefinMotion.slowedTween(200)),
                exit = fadeOut(AurefinMotion.slowedTween(150)),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(start = statsStartPadding, top = if (showControls) 94.dp else 24.dp),
            ) {
                PlayerStatsOverlayCard(
                    statsFlow = controller.statsState,
                    timeFlow = controller.timeState,
                    plan = uiState.plan,
                    mpvState = mpvState,
                    onClose = { controller.toggleStatsOverlay(isTouch = isTouch) },
                )
            }
        }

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
                contentDescription = if (uiState.isScreenLocked) aurefinStrings().player.unlockScreen else aurefinStrings().player.lockScreen,
                onClick = { controller.toggleScreenLock() },
                selected = uiState.isScreenLocked,
                size = 48.dp,
                iconSize = 22.dp,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                contentColor = MaterialTheme.colorScheme.onSurface,
            )
        }

        // Animation-free lightweight gesture HUD (zero 60fps AnimatedContent churn on ARM64 layered window)
        val activeHud = if (renderPassiveOverlays) uiState.gestureHud else null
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
                        text = String.format(Locale.US, aurefinStrings().player.speedHoldFormat, activeHud.speed),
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

        // Fladder-style Centered Playback Transport Controls
        val isCenterStatusBlocking = !mpvState.isNativeAvailable ||
            uiState.errorMessage != null ||
            mpvState.errorMessage != null ||
            uiState.isLoadingPlan ||
            mpvState.status == PlayerPlaybackStatus.LOADING ||
            mpvState.isBuffering
        val showCenterTransport = mpvState.isNativeAvailable &&
            showControls &&
            !isCenterStatusBlocking &&
            uiState.activeDrawer == null &&
            !uiState.showShortcutsHelp

        AnimatedVisibility(
            visibleState = rememberVisibilityState(showCenterTransport),
            enter = if (AurefinMotionRuntime.reduceMotion) {
                fadeIn(tween(90, easing = AurefinMotion.Curves.EmphasizedDecelerate))
            } else {
                fadeIn(tween(90, easing = AurefinMotion.Curves.EmphasizedDecelerate)) + scaleIn(
                    initialScale = 0.92f,
                    animationSpec = tween(120, easing = AurefinMotion.Curves.EmphasizedDecelerate),
                )
            },
            exit = if (AurefinMotionRuntime.reduceMotion) {
                fadeOut(AurefinMotion.slowedTween(110))
            } else {
                fadeOut(AurefinMotion.slowedTween(110)) + scaleOut(
                    targetScale = 0.92f,
                    animationSpec = AurefinMotion.slowedTween(110),
                )
            },
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = if (isShortHeight) (-20).dp else 0.dp)
                .aurefinDesktopPointerEvents(
                    onEnter = { if (!isTouch) controller.setControlZoneHovered("center", true) },
                    onExit = { if (!isTouch) controller.setControlZoneHovered("center", false) },
                ),
        ) {
            val compactCenter = isVeryNarrow || isShortHeight
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compactCenter) 14.dp else 24.dp),
                // Vertical breathing room prevents AnimatedVisibility's fade/scale saveLayer from
                // clipping the prominent Play/Pause button's bottom edge, shadow, and spring overshoot.
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
            ) {
                if (uiState.launch.episodeQueue.size > 1 && !isVeryNarrow) {
                    AurefinExpressiveIconButton(
                        icon = Icons.Rounded.SkipPrevious,
                        contentDescription = aurefinStrings().player.prevEpisodeCd,
                        onClick = { controller.playPreviousEpisode() },
                        enabled = uiState.hasPreviousEpisode,
                        size = if (isShortHeight) 44.dp else 48.dp,
                        iconSize = if (isShortHeight) 22.dp else 26.dp,
                        containerColor = Color.Black.copy(alpha = 0.44f),
                        contentColor = Color.White,
                    )
                }

                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.Replay10,
                    contentDescription = aurefinStrings().player.rewind10Cd,
                    onClick = { controller.seekRelative(-10.0) },
                    size = if (compactCenter) 46.dp else 54.dp,
                    iconSize = if (compactCenter) 26.dp else 30.dp,
                    containerColor = Color.Black.copy(alpha = 0.44f),
                    contentColor = Color.White,
                )

                ExpressivePlayPauseButton(
                    isPlaying = mpvState.isPlaying,
                    onClick = { controller.togglePlayPause() },
                    prominent = true,
                    compact = compactCenter,
                )

                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.Forward10,
                    contentDescription = aurefinStrings().player.forward10Cd,
                    onClick = { controller.seekRelative(10.0) },
                    size = if (compactCenter) 46.dp else 54.dp,
                    iconSize = if (compactCenter) 26.dp else 30.dp,
                    containerColor = Color.Black.copy(alpha = 0.44f),
                    contentColor = Color.White,
                )

                if (uiState.launch.episodeQueue.size > 1 && !isVeryNarrow) {
                    AurefinExpressiveIconButton(
                        icon = Icons.Rounded.SkipNext,
                        contentDescription = aurefinStrings().player.nextEpisodeCd,
                        onClick = { controller.playNextEpisode() },
                        enabled = uiState.hasNextEpisode,
                        size = if (isShortHeight) 44.dp else 48.dp,
                        iconSize = if (isShortHeight) 22.dp else 26.dp,
                        containerColor = Color.Black.copy(alpha = 0.44f),
                        contentColor = Color.White,
                    )
                }
            }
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
                        reason = mpvState.unavailableReason ?: aurefinStrings().player.libmpvMissing,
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
                                text = if (uiState.isLoadingPlan) aurefinStrings().player.negotiatingDirectPlay else aurefinStrings().player.bufferingHwStream,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            // Quick OSD action toast pill (volume / seek / speed / track switch)
            if (renderPassiveOverlays) {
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
        val skipPillLiftPx = with(LocalDensity.current) { (if (isShortHeight) 128.dp else 132.dp).toPx() }
        val skipPillLift = animateFloatAsState(
            targetValue = if (showControls) skipPillLiftPx else 0f,
            animationSpec = AurefinMotion.fastSpatialSpring(),
            label = "skipPillLift",
        )
        val skipPillModifier = Modifier
            .padding(end = if (isShortHeight) 20.dp else 28.dp, bottom = if (isShortHeight) 16.dp else 32.dp)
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

        // Bottom Fladder-Style Edge-to-Edge Cinema Control Bar (hover-locked on desktop)
        AnimatedVisibility(
            visibleState = rememberVisibilityState(mpvState.isNativeAvailable && showControls),
            enter = if (AurefinMotionRuntime.reduceMotion) {
                fadeIn(tween(90, easing = AurefinMotion.Curves.EmphasizedDecelerate))
            } else {
                fadeIn(tween(90, easing = AurefinMotion.Curves.EmphasizedDecelerate)) +
                    slideInVertically(
                        initialOffsetY = { it / 6 },
                        animationSpec = tween(120, easing = AurefinMotion.Curves.EmphasizedDecelerate),
                    )
            },
            exit = if (AurefinMotionRuntime.reduceMotion) fadeOut(AurefinMotion.slowedTween(120)) else fadeOut(AurefinMotion.slowedTween(110)) + slideOutVertically(targetOffsetY = { it / 6 }, animationSpec = AurefinMotion.slowedTween(110)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .aurefinDesktopPointerEvents(
                    onEnter = { if (!isTouch) controller.setControlZoneHovered("bottom", true) },
                    onExit = { if (!isTouch) controller.setControlZoneHovered("bottom", false) },
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(bottomScrim)
                    .padding(
                        horizontal = if (isVeryNarrow) 14.dp else 28.dp,
                        vertical = if (isVeryNarrow || isShortHeight) 10.dp else 18.dp,
                    ),
            ) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(if (isShortHeight) 6.dp else 10.dp),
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
                        playbackSpeed = mpvState.speed,
                        onChapterClick = if (uiState.chapters.isNotEmpty()) {
                            { controller.toggleDrawer(PlayerDrawerTab.CHAPTERS) }
                        } else {
                            null
                        },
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

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        // Left: compact play/pause + volume cluster over clean bottom scrim
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (isVeryNarrow) 4.dp else 8.dp),
                        ) {
                            AurefinExpressiveIconButton(
                                icon = if (mpvState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (mpvState.isPlaying) aurefinStrings().player.pauseSpace else aurefinStrings().player.playSpace,
                                onClick = { controller.togglePlayPause() },
                                size = if (isVeryNarrow) 36.dp else 40.dp,
                                iconSize = 22.dp,
                                containerColor = Color.White.copy(alpha = 0.12f),
                                contentColor = Color.White,
                            )

                            if (!isNarrow) {
                                VolumeControlCluster(
                                    mpvState = mpvState,
                                    onToggleMute = { controller.toggleMute() },
                                    onVolumeChange = { controller.setVolume(it) },
                                )
                            }
                        }

                        // Right: Fladder-style direct-access utility controls
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(if (isNarrow) 4.dp else 8.dp),
                        ) {
                            if (uiState.launch.episodeQueue.size > 1) {
                                AurefinExpressiveIconButton(
                                    icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                    contentDescription = aurefinStrings().player.queueCd,
                                    selected = uiState.activeDrawer == PlayerDrawerTab.QUEUE,
                                    onClick = { controller.toggleDrawer(PlayerDrawerTab.QUEUE) },
                                    size = if (isVeryNarrow) 36.dp else 40.dp,
                                    containerColor = Color.White.copy(alpha = 0.12f),
                                    contentColor = Color.White,
                                )
                            }
                            if (uiState.chapters.size > 1) {
                                AurefinExpressiveIconButton(
                                    icon = Icons.Rounded.Bookmarks,
                                    contentDescription = aurefinStrings().player.chaptersCd,
                                    selected = uiState.activeDrawer == PlayerDrawerTab.CHAPTERS,
                                    onClick = { controller.toggleDrawer(PlayerDrawerTab.CHAPTERS) },
                                    size = if (isVeryNarrow) 36.dp else 40.dp,
                                    containerColor = Color.White.copy(alpha = 0.12f),
                                    contentColor = Color.White,
                                )
                            }
                            if (!isNarrow) {
                                AurefinExpressiveIconButton(
                                    icon = Icons.Rounded.AspectRatio,
                                    contentDescription = aurefinStrings().player.aspectRatioCdFormat.format(mpvState.aspectRatioMode.displayLabel),
                                    onClick = { controller.cycleAspectRatioMode() },
                                    size = 40.dp,
                                    containerColor = Color.White.copy(alpha = 0.12f),
                                    contentColor = Color.White,
                                )
                                OsdActionPill(
                                    label = aurefinStrings().player.infoLabel,
                                    icon = Icons.Rounded.Info,
                                    selected = uiState.showStatsOverlay,
                                    onClick = { controller.toggleStatsOverlay(isTouch = isTouch) },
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
                                    contentDescription = aurefinStrings().player.tracksSubtitlesLabel,
                                    selected = uiState.activeDrawer == PlayerDrawerTab.TRACKS,
                                    onClick = { controller.toggleDrawer(PlayerDrawerTab.TRACKS) },
                                    size = if (isVeryNarrow) 36.dp else 40.dp,
                                    containerColor = Color.White.copy(alpha = 0.12f),
                                    contentColor = Color.White,
                                )
                            } else {
                                OsdActionPill(
                                    label = aurefinStrings().player.tracksSubtitlesLabel,
                                    icon = Icons.Rounded.Subtitles,
                                    selected = uiState.activeDrawer == PlayerDrawerTab.TRACKS,
                                    onClick = { controller.toggleDrawer(PlayerDrawerTab.TRACKS) },
                                )
                            }
                            AurefinExpressiveIconButton(
                                icon = Icons.Rounded.Tune,
                                contentDescription = aurefinStrings().player.decodeSettingsCd,
                                selected = uiState.activeDrawer == PlayerDrawerTab.SETTINGS,
                                onClick = { controller.toggleDrawer(PlayerDrawerTab.SETTINGS) },
                                size = if (isVeryNarrow) 36.dp else 40.dp,
                                containerColor = Color.White.copy(alpha = 0.12f),
                                contentColor = Color.White,
                            )
                            if (supportsFullscreenToggle) {
                                AurefinExpressiveIconButton(
                                    icon = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                    contentDescription = if (isFullscreen) aurefinStrings().player.exitFullscreenShortcut else aurefinStrings().player.enterFullscreenShortcut,
                                    onClick = onToggleFullscreen,
                                    size = if (isVeryNarrow) 36.dp else 40.dp,
                                    containerColor = Color.White.copy(alpha = 0.12f),
                                    contentColor = Color.White,
                                )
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
                codecPreference = uiState.codecPreference,
                bitrateLimit = uiState.bitrateLimit,
                hardwareCapabilities = uiState.hardwareCapabilities,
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
                onSelectCodecPreference = { codec -> controller.selectCodecPreference(codec) },
                onSelectBitrateLimit = { limit -> controller.selectBitrateLimit(limit) },
                onResetTranscodeAuto = { controller.resetTranscodeToAuto() },
                onSelectHwdec = { mode -> controller.setHardwareDecodeMode(mode) },
                onSelectRenderQuality = { mode -> controller.setRenderQualityMode(mode) },
                onToggleHdrComputePeak = { controller.toggleHdrComputePeak() },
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
private fun OsdSystemStatusPill(
    clockText: String,
    battery: OsdBatteryStatus?,
    compact: Boolean,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.Black.copy(alpha = 0.38f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(if (compact) 6.dp else 8.dp),
            modifier = Modifier.padding(
                horizontal = if (compact) 10.dp else 12.dp,
                vertical = if (compact) 5.dp else 6.dp,
            ),
        ) {
            if (battery != null) {
                val batteryIcon = when {
                    battery.isCharging -> Icons.Rounded.BatteryChargingFull
                    battery.levelPercent <= 15 -> Icons.Rounded.BatteryAlert
                    battery.levelPercent >= 90 -> Icons.Rounded.BatteryFull
                    battery.levelPercent >= 70 -> Icons.Rounded.Battery6Bar
                    battery.levelPercent >= 45 -> Icons.Rounded.Battery4Bar
                    battery.levelPercent >= 20 -> Icons.Rounded.Battery2Bar
                    else -> Icons.Rounded.Battery0Bar
                }
                val batteryTint = when {
                    battery.isCharging -> Color(0xFF81C784)
                    battery.levelPercent <= 15 -> Color(0xFFFF8A80)
                    else -> Color.White.copy(alpha = 0.90f)
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Icon(
                        imageVector = batteryIcon,
                        contentDescription = if (battery.isCharging) aurefinStrings().player.chargingPercentFormat.format(battery.levelPercent) else aurefinStrings().player.batteryPercentFormat.format(battery.levelPercent),
                        tint = batteryTint,
                        modifier = Modifier.size(if (compact) 15.dp else 16.dp),
                    )
                    Text(
                        text = "${battery.levelPercent}%",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = batteryTint,
                    )
                }
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .height(12.dp)
                        .background(Color.White.copy(alpha = 0.24f)),
                )
            }
            Text(
                text = clockText,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.94f),
            )
        }
    }
}

@Composable
private fun rememberVisibilityState(visible: Boolean): MutableTransitionState<Boolean> {
    // Set targetState immediately so AnimatedVisibility starts entering on Frame 0 (zero blank
    // initial frame waiting for a post-commit SideEffect to flip targetState).
    val state = remember {
        MutableTransitionState(false).apply { targetState = visible }
    }
    state.targetState = visible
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
    prominent: Boolean = false,
    compact: Boolean = false,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val (hoveredState, mouseHoverModifier) = rememberMouseOnlyHoverState()
    val hovered = hoveredState.value
    val pressed by interactionSource.collectIsPressedAsState()
    val buttonSize = when {
        prominent && compact -> 60.dp
        prominent -> 70.dp
        else -> 52.dp
    }
    val corner by animateDpAsState(
        targetValue = when {
            pressed -> if (prominent) 18.dp else 11.dp
            isPlaying -> if (prominent) 24.dp else 16.dp
            else -> buttonSize / 2
        },
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "playPauseMorphCorner",
    )
    val shape = RoundedCornerShape(corner.coerceIn(0.dp, buttonSize / 2))

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.primary.copy(alpha = if (prominent) 0.94f else 1f),
        contentColor = MaterialTheme.colorScheme.onPrimary,
        shadowElevation = if (prominent) 10.dp else 0.dp,
        modifier = Modifier
            .size(buttonSize)
            .then(mouseHoverModifier)
            .expressivePointerHand()
            .expressiveInteractiveScale(hovered = hovered, pressed = pressed, hoverScale = 1.07f, pressScale = 0.92f)
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    ((fadeIn(AurefinMotion.slowedTween(110)) + scaleIn(initialScale = 0.72f, animationSpec = AurefinMotion.fastSpatialSpring()))
                        .togetherWith(fadeOut(AurefinMotion.slowedTween(90)) + scaleOut(targetScale = 0.72f, animationSpec = AurefinMotion.slowedTween(90))))
                        .using(SizeTransform(clip = false))
                },
                label = "playPauseIcon",
            ) { playing ->
                Icon(
                    imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playing) aurefinStrings().player.pause else aurefinStrings().player.play,
                    modifier = Modifier.size(if (prominent && !compact) 36.dp else 28.dp),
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
            contentDescription = if (mpvState.isMuted) aurefinStrings().player.unmuteCd else aurefinStrings().player.muteCd,
            onClick = onToggleMute,
            size = 40.dp,
            containerColor = Color.White.copy(alpha = 0.12f),
            contentColor = Color.White,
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
                thumbColor = if (displayVol > 100) MaterialTheme.colorScheme.tertiary else Color.White,
                activeTrackColor = if (displayVol > 100) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                inactiveTrackColor = Color.White.copy(alpha = 0.24f),
            ),
            modifier = Modifier.width(108.dp),
        )
        Text(
            text = "$displayVol%",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (displayVol > 100) MaterialTheme.colorScheme.tertiary else Color.White.copy(alpha = 0.84f),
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
                text = aurefinStrings().player.playbackErrorTitle,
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
                    Text(aurefinStrings().retry)
                }
                FilledTonalButton(onClick = onBack) {
                    Text(aurefinStrings().player.backToDetails)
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
            AurefinMediaBadge(text = aurefinStrings().player.stubBadge, emphasized = true)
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
                        text = aurefinStrings().player.stubDeployHint,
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
                    text = aurefinStrings().player.stubReadyHint,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            Spacer(Modifier.height(4.dp))
            Button(onClick = onBack) {
                Text(aurefinStrings().back)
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
                add(if (isSw) AurefinStringsRuntime.current.player.decodeSw else AurefinStringsRuntime.current.player.decodeHw)
            } else {
                add(AurefinStringsRuntime.current.player.decodePrefixFormat.format(mpvState.hardwareDecoder))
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
            append(String.format(Locale.US, aurefinStrings().player.displayHzFormat, stats.displayFps))
        }
    }

    val fallbackSourceVideoBps = plan?.sourceVideoBitrateBps?.takeIf { it > 0L } ?: 0L
    val videoBitrateLabel: String
    val videoBitrateText: String
    when {
        stats.videoBitrateBps > 0L -> {
            videoBitrateLabel = if (stats.videoBitrateIsMuxed) aurefinStrings().player.bitrateMuxedHls else aurefinStrings().player.bitrateLiveVideo
            videoBitrateText = String.format(Locale.US, "%.2f Mbps", stats.videoBitrateBps / 1_000_000.0)
        }
        fallbackSourceVideoBps > 0L -> {
            videoBitrateLabel = aurefinStrings().player.bitrateSourceVideo
            videoBitrateText = String.format(Locale.US, "%.2f Mbps", fallbackSourceVideoBps / 1_000_000.0)
        }
        else -> {
            videoBitrateLabel = aurefinStrings().player.bitrateLiveVideo
            videoBitrateText = "-"
        }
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
        val effectiveAudioBps = stats.audioBitrateBps.takeIf { it > 0L }
        val fallbackAudioBps = plan?.sourceAudioBitrateBps()
        when {
            effectiveAudioBps != null -> add("${effectiveAudioBps / 1000} kbps")
            fallbackAudioBps != null -> add("${fallbackAudioBps / 1000} kbps${aurefinStrings().player.sourceSuffix}")
        }
    }.joinToString(" · ").ifBlank { "-" }

    val isTouch = LocalInputMode.current.isTouchLike
    // Always use a high-contrast dark scrim surface over video regardless of app light/dark theme.
    // Keep shadowElevation = 0.dp on translucent surfaces to avoid Android RenderNode elevation shadow
    // bleeding through and creating dark halo/double-edge artifacts around rounded corners.
    val panelBg = Color(0xE614171E)
    val panelBorder = Color.White.copy(alpha = 0.14f)
    val titleColor = Color.White
    val labelColor = Color.White.copy(alpha = 0.68f)
    val valueColor = Color.White.copy(alpha = 0.96f)
    val accentColor = Color(0xFF8FB4FF)
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = panelBg,
        border = BorderStroke(1.dp, panelBorder),
        modifier = Modifier
            .widthIn(max = 368.dp)
            .fillMaxWidth(0.92f)
            .heightIn(max = 260.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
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
                        text = aurefinStrings().player.statsTitle,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = titleColor,
                    )
                }
                Text(
                    text = if (isTouch) aurefinStrings().close else aurefinStrings().player.statsPressIToClose,
                    style = MaterialTheme.typography.labelSmall,
                    color = accentColor,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClose)
                        .padding(horizontal = if (isTouch) 12.dp else 6.dp, vertical = if (isTouch) 8.dp else 2.dp),
                )
            }

            StatsMetricRow(aurefinStrings().player.statsTransportContainer, plan?.transportContainerLabel ?: "-", labelColor, valueColor)
            StatsMetricRow(aurefinStrings().player.statsRenderHwdec, "${mpvState.backendName} · ${stats.hwdecCurrent}", labelColor, valueColor)
            StatsMetricRow(aurefinStrings().player.statsVideoSpecs, "$resolutionText ($codecText)", labelColor, valueColor)
            StatsMetricRow(aurefinStrings().player.statsColorRange, colorText, labelColor, valueColor)
            StatsMetricRow(aurefinStrings().player.statsFpsRefresh, fpsText, labelColor, valueColor)
            StatsMetricRow(videoBitrateLabel, videoBitrateText, labelColor, valueColor)
            StatsMetricRow(aurefinStrings().player.statsAudioStream, audioText, labelColor, valueColor)
            StatsMetricRow(aurefinStrings().player.statsDroppedFrames, "${stats.droppedFramesVo} / ${stats.droppedFramesDecoder}", labelColor, valueColor)
            StatsMetricRow(aurefinStrings().player.statsBuffer, String.format(Locale.US, aurefinStrings().player.secondsFormat, bufferedTenths / 10.0), labelColor, valueColor)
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
        aurefinStrings().player.skipOutroNextEpisode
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
                    contentDescription = aurefinStrings().player.dismissSkipHint,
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
                    text = aurefinStrings().player.nextEpisodeCountdownFormat.format(countdownSeconds),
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
                    Text(aurefinStrings().player.playImmediately)
                }
                FilledTonalButton(onClick = onCancel) {
                    Text(aurefinStrings().cancel)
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
                        text = aurefinStrings().player.volumeHudFormat.format(hud.percent),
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
                        text = aurefinStrings().player.brightnessHudFormat.format(hud.percent),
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
            ", / ." to strings.player.shortcutFineSeek,
            "0 ~ 9" to strings.player.shortcutPercentSeek,
            "↑ / ↓ / Wheel" to strings.shortcutVolume,
            "M" to strings.shortcutMute,
            "F / F11 / 2x" to strings.shortcutFullscreen,
            "[ / ] / Backspace" to strings.shortcutSpeed,
            "Z" to strings.player.shortcutAspectCycle,
            "A / S" to strings.shortcutTracks,
            "B / G" to strings.player.shortcutChaptersQueue,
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
        modifier = Modifier
            .widthIn(max = 460.dp)
            .fillMaxWidth(0.92f)
            .heightIn(max = 460.dp),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(22.dp),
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
