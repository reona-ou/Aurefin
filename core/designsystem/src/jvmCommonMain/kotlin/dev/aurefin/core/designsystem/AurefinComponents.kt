package dev.aurefin.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val PosterCornerShape = RoundedCornerShape(16.dp)
private val BackdropCornerShape = RoundedCornerShape(18.dp)
private val BadgeCornerShape = RoundedCornerShape(8.dp)

/**
 * Color-animated tonal Surface for theme/HCT transitions: animates container & border color in
 * Effects spring while keeping [shape] static so Surface does not rebuild outlines per frame.
 */
@Composable
fun AurefinAnimatedSurface(
    color: Color,
    modifier: Modifier = Modifier,
    shape: Shape = MaterialTheme.shapes.medium,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    border: BorderStroke? = null,
    tonalElevation: Dp = 0.dp,
    shadowElevation: Dp = 0.dp,
    content: @Composable () -> Unit,
) {
    val animatedColor by animateColorAsState(
        targetValue = color,
        animationSpec = AurefinMotion.effectsSpring(),
        label = "tonalSurfaceColor",
    )
    Surface(
        color = animatedColor,
        modifier = modifier,
        shape = shape,
        contentColor = contentColor,
        tonalElevation = tonalElevation,
        shadowElevation = shadowElevation,
        border = border,
        content = content,
    )
}

/**
 * M3 Expressive zero-recomposition breathing tonal skeleton:
 * Draws rounded rect directly with animated color alpha (no graphicsLayer offscreen layer allocation).
 */
@Composable
fun AurefinTonalSkeleton(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 16.dp,
) {
    val transition = rememberInfiniteTransition(label = "tonalSkeletonBreath")
    val alphaState = transition.animateFloat(
        initialValue = 0.56f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = AurefinMotion.slowDurationMillis(1250),
                easing = FastOutSlowInEasing,
            ),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonAlpha",
    )
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Box(
        modifier = modifier.drawBehind {
            val r = cornerRadius.toPx().coerceIn(0f, size.minDimension / 2f)
            drawRoundRect(
                color = baseColor.copy(alpha = alphaState.value),
                cornerRadius = CornerRadius(r, r),
            )
        },
    )
}

@Composable
fun AurefinMediaBadge(
    text: String,
    modifier: Modifier = Modifier,
    emphasized: Boolean = false,
) {
    val containerColor = if (emphasized) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val contentColor = if (emphasized) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = contentColor,
        maxLines = 1,
        modifier = modifier
            .background(containerColor, BadgeCornerShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/**
 * Ensures quick touch taps (<16ms DOWN->UP on Windows touchscreens) still display a crisp
 * M3 Expressive press spring & corner morph before bouncing back, without delaying onClick.
 */
@Composable
fun rememberMinDurationPressed(
    rawPressed: Boolean,
    minDurationMs: Long = 90L,
): Boolean {
    var visualPressed by remember { mutableStateOf(false) }
    var pressStartMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(rawPressed) {
        if (rawPressed) {
            pressStartMs = System.currentTimeMillis()
            visualPressed = true
        } else if (visualPressed) {
            val elapsed = System.currentTimeMillis() - pressStartMs
            val remaining = (minDurationMs - elapsed).coerceAtLeast(0L)
            if (remaining > 0L) {
                delay(remaining)
            }
            visualPressed = false
        }
    }
    return visualPressed
}

/**
 * M3 Expressive Morphing Button (DESIGN_M3E.md #3):
 * Morphs corner radius across idle (28dp pill) -> hovered (22dp) -> pressed (10dp squircle)
 * using M3E fastSpatialSpring with tactile graphicsLayer press bounce and hand cursor.
 */
@Composable
fun AurefinMorphingButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val (hoveredState, mouseHoverModifier) = rememberMouseOnlyHoverState()
    val hovered = hoveredState.value
    val rawPressed by interactionSource.collectIsPressedAsState()
    val pressed = rememberMinDurationPressed(rawPressed)
    val rawFocused by interactionSource.collectIsFocusedAsState()
    var focusedByPointer by remember { mutableStateOf(false) }
    if (rawPressed) focusedByPointer = true
    if (!rawFocused) focusedByPointer = false
    val focused = rawFocused && !focusedByPointer
    val cornerRadius by animateDpAsState(
        targetValue = when {
            pressed && enabled -> 10.dp
            hovered && enabled -> 22.dp
            else -> 28.dp
        },
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "morphCorner",
    )
    Button(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interactionSource,
        shape = RoundedCornerShape(cornerRadius),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
        ),
        modifier = modifier
            .then(mouseHoverModifier)
            .expressivePointerHand(enabled)
            .expressiveInteractiveScale(
                hovered = hovered && enabled,
                pressed = pressed && enabled,
                focused = focused && enabled,
                hoverScale = 1.028f,
                pressScale = 0.955f,
            ),
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

/**
 * M3 Expressive Tactile Icon Button:
 * Morphs smoothly from circle to rounded squircle on press with fastSpatialSpring bounce,
 * tonal state layer, keyboard focus ring, and desktop hand cursor.
 */
@Composable
fun AurefinExpressiveIconButton(
    icon: ImageVector,
    contentDescription: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    containerColor: Color = Color.Transparent,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val (hoveredState, mouseHoverModifier) = rememberMouseOnlyHoverState()
    val hovered = hoveredState.value
    val rawPressed by interactionSource.collectIsPressedAsState()
    val pressed = rememberMinDurationPressed(rawPressed)
    val rawFocused by interactionSource.collectIsFocusedAsState()
    var focusedByPointer by remember { mutableStateOf(false) }
    if (rawPressed) focusedByPointer = true
    if (!rawFocused) focusedByPointer = false
    val focused = rawFocused && !focusedByPointer

    val corner = animateDpAsState(
        targetValue = when {
            pressed && enabled -> 10.dp
            selected -> 14.dp
            else -> size / 2
        },
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "iconBtnCorner",
    )
    // State objects read ONLY inside drawBehind/drawWithContent -> zero recomposition during color/corner motion
    val resolvedBg = animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            pressed && enabled -> MaterialTheme.colorScheme.surfaceContainerHighest
            hovered && enabled -> if (containerColor == Color.Transparent) {
                MaterialTheme.colorScheme.surfaceContainerHigh
            } else {
                lerp(containerColor, MaterialTheme.colorScheme.primaryContainer, 0.24f)
            }
            else -> containerColor
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "iconBtnBg",
    )
    val resolvedFg by animateColorAsState(
        targetValue = when {
            !enabled -> contentColor.copy(alpha = 0.38f)
            selected -> MaterialTheme.colorScheme.onSecondaryContainer
            hovered -> MaterialTheme.colorScheme.onSurface
            else -> contentColor
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "iconBtnFg",
    )
    val focusRingColor = MaterialTheme.colorScheme.primary
    val borderStrokePx = with(LocalDensity.current) { 2.dp.toPx() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .then(mouseHoverModifier)
            .expressivePointerHand(enabled)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(size)
                .expressiveInteractiveScale(
                    hovered = hovered && enabled,
                    pressed = pressed && enabled,
                    focused = focused && enabled,
                    hoverScale = 1.06f,
                    pressScale = 0.91f,
                )
                .drawBehind {
                    val r = corner.value.toPx().coerceIn(0f, this.size.minDimension / 2f)
                    drawRoundRect(color = resolvedBg.value, cornerRadius = CornerRadius(r, r))
                    if (focused && enabled) {
                        drawInsetRoundedBorder(
                            color = focusRingColor.copy(alpha = 0.85f),
                            widthPx = borderStrokePx,
                            cornerRadiusPx = r,
                        )
                    }
                },
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = resolvedFg,
                modifier = Modifier.size(iconSize),
            )
        }
    }
}

/**
 * Zero-coroutine-on-mount hover/press/focus physics controller for LazyGrid/LazyRow cards.
 * Launches spring coroutines ONLY on the specific card the pointer interacts with,
 * keeping 0 coroutine allocations per newly scrolled row while delivering genuine M3E spring feel.
 */
private class CardInteractionDriver(
    private val hoverScale: Float,
    private val pressScale: Float,
) {
    val hoverAnim = Animatable(0f)
    val scaleAnim = Animatable(1f)
    val pressAnim = Animatable(0f)
    val focused = mutableStateOf(false)
    private var isHovered: Boolean = false
    private var isPressed: Boolean = false
    private var pressStartMs: Long = 0L
    private var hoverJob: Job? = null
    private var scaleJob: Job? = null
    private var pressJob: Job? = null
    private var releaseDelayJob: Job? = null
    private var intentJob: Job? = null

    fun setHovered(hovered: Boolean, scope: CoroutineScope, onHoverIntent: (() -> Unit)? = null) {
        isHovered = hovered
        val target = if (hovered) 1f else 0f
        if (hoverAnim.targetValue != target || hoverJob?.isActive != true) {
            hoverJob?.cancel()
            hoverJob = scope.launch {
                hoverAnim.animateTo(target, AurefinMotion.fastEffectsSpring())
            }
        }
        syncScale(scope)
        intentJob?.cancel()
        intentJob = if (hovered && onHoverIntent != null) {
            scope.launch {
                delay(360L)
                onHoverIntent()
            }
        } else {
            null
        }
    }

    fun setPressed(pressed: Boolean, scope: CoroutineScope, immediate: Boolean = false) {
        if (pressed) {
            releaseDelayJob?.cancel()
            pressStartMs = System.currentTimeMillis()
            if (isPressed) return
            isPressed = true
            pressJob?.cancel()
            pressJob = scope.launch {
                pressAnim.animateTo(1f, AurefinMotion.fastEffectsSpring())
            }
            syncScale(scope)
        } else {
            releaseDelayJob?.cancel()
            if (!isPressed) return
            val remaining = if (immediate) 0L else (95L - (System.currentTimeMillis() - pressStartMs)).coerceAtLeast(0L)
            if (remaining > 0L) {
                releaseDelayJob = scope.launch {
                    delay(remaining)
                    isPressed = false
                    pressJob?.cancel()
                    pressJob = scope.launch {
                        pressAnim.animateTo(0f, AurefinMotion.fastEffectsSpring())
                    }
                    syncScale(scope)
                }
            } else {
                isPressed = false
                pressJob?.cancel()
                pressJob = scope.launch {
                    pressAnim.animateTo(0f, AurefinMotion.fastEffectsSpring())
                }
                syncScale(scope)
            }
        }
    }

    fun setFocused(isFocused: Boolean, scope: CoroutineScope) {
        if (focused.value == isFocused) return
        focused.value = isFocused
        syncScale(scope)
    }

    private fun syncScale(scope: CoroutineScope) {
        val target = if (AurefinMotionRuntime.reduceMotion) {
            1f
        } else when {
            isPressed -> pressScale
            isHovered || focused.value -> hoverScale
            else -> 1f
        }
        val spec = if (isPressed) AurefinMotion.fastSpatialSpring<Float>() else AurefinMotion.defaultSpatialSpring()
        scaleJob?.cancel()
        scaleJob = scope.launch {
            scaleAnim.animateTo(target, spec)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AurefinPosterCard(
    title: String,
    subtitle: String?,
    progressFraction: Float,
    played: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badge: String? = null,
    onHoverIntent: (() -> Unit)? = null,
    imageContent: @Composable BoxScope.() -> Unit,
) {
    val inputMode = LocalInputMode.current
    val idleBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh

    if (inputMode.isTouchLike) {
        // Lightweight touch path: avoids desktop hover pointerInput coroutines and hover-overlay
        // allocations while preserving draw-phase M3E press spring scale feedback.
        val interactionSource = remember { MutableInteractionSource() }
        val rawPressed by interactionSource.collectIsPressedAsState()
        val pressed = rememberMinDurationPressed(rawPressed)
        Column(
            modifier = modifier
                .expressiveInteractiveScale(
                    hovered = false,
                    pressed = pressed,
                    hoverScale = 1f,
                    pressScale = 0.966f,
                )
                .clip(PosterCornerShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick,
                ),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(2f / 3f)
                    .clip(PosterCornerShape)
                    .background(surfaceHigh)
                    .border(1.dp, idleBorder, PosterCornerShape),
            ) {
                PosterCardOverlays(
                    badge = badge,
                    played = played,
                    progressFraction = progressFraction,
                    imageContent = imageContent,
                )
            }
            PosterCardLabels(title = title, subtitle = subtitle)
        }
        return
    }

    val scope = rememberCoroutineScope()
    val driver = remember { CardInteractionDriver(hoverScale = 1.028f, pressScale = 0.966f) }
    val latestOnHoverIntent by rememberUpdatedState(onHoverIntent)
    val itemTransitionSuspended = LocalItemTransitionSuspended.current
    val latestItemTransitionSuspended by rememberUpdatedState(itemTransitionSuspended)
    LaunchedEffect(itemTransitionSuspended) {
        if (itemTransitionSuspended) {
            driver.setPressed(false, scope, immediate = true)
            driver.setHovered(false, scope)
        }
    }

    val activeBorder = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)
    val playBgColor = MaterialTheme.colorScheme.primaryContainer
    val playFgColor = MaterialTheme.colorScheme.onPrimaryContainer
    val pressTint = MaterialTheme.colorScheme.onSurface
    val playTrianglePath = remember { Path() }

    Column(
        modifier = modifier
            .then(if (inputMode.isTv) Modifier.aurefinTvFocusable() else Modifier)
            .expressivePointerHand()
            .pointerInput(driver) {
                awaitPointerEventScope {
                    var entered = false
                    var mouseHovered = false
                    var entryPos = Offset.Zero
                    var pendingHoverJob: Job? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        when (event.type) {
                            PointerEventType.Enter -> {
                                entered = true
                                entryPos = change?.position ?: Offset.Zero
                                if (!latestItemTransitionSuspended && !mouseHovered) {
                                    pendingHoverJob?.cancel()
                                    pendingHoverJob = scope.launch {
                                        delay(45L)
                                        if (entered && !mouseHovered && !latestItemTransitionSuspended) {
                                            mouseHovered = true
                                            driver.setHovered(true, scope, latestOnHoverIntent)
                                        }
                                    }
                                }
                            }
                            PointerEventType.Move -> {
                                if (event.changes.any { it.isConsumed }) {
                                    driver.setPressed(false, scope, immediate = true)
                                } else if (!latestItemTransitionSuspended && entered && !mouseHovered && event.changes.none { it.pressed }) {
                                    val pos = change?.position
                                    if (pos != null && kotlin.math.hypot((pos.x - entryPos.x).toDouble(), (pos.y - entryPos.y).toDouble()) >= 2.0) {
                                        pendingHoverJob?.cancel()
                                        pendingHoverJob = null
                                        mouseHovered = true
                                        driver.setHovered(true, scope, latestOnHoverIntent)
                                    }
                                }
                            }
                            PointerEventType.Exit -> {
                                entered = false
                                mouseHovered = false
                                pendingHoverJob?.cancel()
                                pendingHoverJob = null
                                driver.setPressed(false, scope, immediate = true)
                                driver.setHovered(false, scope)
                            }
                            PointerEventType.Press -> {
                                if (!mouseHovered) {
                                    entered = false
                                    pendingHoverJob?.cancel()
                                    pendingHoverJob = null
                                }
                                if (event.changes.none { it.isConsumed }) {
                                    driver.setPressed(true, scope)
                                }
                            }
                            PointerEventType.Release -> {
                                if (!mouseHovered) {
                                    entered = false
                                    pendingHoverJob?.cancel()
                                    pendingHoverJob = null
                                }
                                driver.setPressed(false, scope)
                            }
                        }
                    }
                }
            }
            .graphicsLayer {
                val s = if (itemTransitionSuspended) 1f else driver.scaleAnim.value
                if (s != 1f) {
                    scaleX = s
                    scaleY = s
                }
            }
            .clickable(
                interactionSource = null,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .clip(PosterCornerShape)
                .background(surfaceHigh)
                .drawWithContent {
                    drawContent()
                    val t = if (itemTransitionSuspended) 0f else driver.hoverAnim.value
                    val p = if (itemTransitionSuspended) 0f else driver.pressAnim.value
                    val isFocused = driver.focused.value
                    if (t > 0.01f) {
                        drawRect(color = Color.Black.copy(alpha = 0.24f * t))
                        val radius = (21.dp.toPx()) * (0.78f + 0.22f * t - 0.08f * p)
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        drawCircle(
                            color = playBgColor.copy(alpha = 0.94f * t),
                            radius = radius,
                            center = Offset(cx, cy),
                        )
                        val tri = radius * 0.44f
                        playTrianglePath.reset()
                        playTrianglePath.moveTo(cx - tri * 0.65f, cy - tri)
                        playTrianglePath.lineTo(cx + tri * 1.05f, cy)
                        playTrianglePath.lineTo(cx - tri * 0.65f, cy + tri)
                        playTrianglePath.close()
                        drawPath(
                            path = playTrianglePath,
                            color = playFgColor.copy(alpha = t),
                        )
                    }
                    // M3 Expressive press state layer flash
                    if (p > 0.01f) {
                        drawRect(color = pressTint.copy(alpha = 0.11f * p))
                    }
                    val cornerPx = 16.dp.toPx()
                    val highlight = if (isFocused) 1f else t
                    drawRoundRect(
                        color = lerp(idleBorder, activeBorder, highlight),
                        cornerRadius = CornerRadius(cornerPx, cornerPx),
                        style = Stroke(width = if (isFocused) 2.2.dp.toPx() else 1.5.dp.toPx()),
                    )
                },
        ) {
            PosterCardOverlays(
                badge = badge,
                played = played,
                progressFraction = progressFraction,
                imageContent = imageContent,
            )
        }

        PosterCardLabels(title = title, subtitle = subtitle)
    }
}

@Composable
private fun BoxScope.PosterCardOverlays(
    badge: String?,
    played: Boolean,
    progressFraction: Float,
    imageContent: @Composable BoxScope.() -> Unit,
) {
    imageContent()

    if (!badge.isNullOrBlank()) {
        AurefinMediaBadge(
            text = badge,
            emphasized = true,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
        )
    }

    if (played) {
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .size(10.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.tertiary),
        )
    }

    if (progressFraction > 0.01f && !played) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp)
                .height(5.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.55f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun PosterCardLabels(
    title: String,
    subtitle: String?,
) {
    Spacer(Modifier.height(8.dp))
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
    if (!subtitle.isNullOrBlank()) {
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AurefinBackdropCard(
    title: String,
    subtitle: String?,
    progressFraction: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onHoverIntent: (() -> Unit)? = null,
    imageContent: @Composable BoxScope.() -> Unit,
) {
    val inputMode = LocalInputMode.current
    val idleBorder = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
    val scrimBottom = MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.92f)
    val scrimBrush = remember(scrimBottom) {
        Brush.verticalGradient(
            0.0f to Color.Transparent,
            0.45f to Color.Transparent,
            1.0f to scrimBottom,
        )
    }

    if (inputMode.isTouchLike) {
        // Lightweight touch path matching AurefinPosterCard with draw-phase M3E press scale.
        val interactionSource = remember { MutableInteractionSource() }
        val rawPressed by interactionSource.collectIsPressedAsState()
        val pressed = rememberMinDurationPressed(rawPressed)
        Box(
            modifier = modifier
                .expressiveInteractiveScale(
                    hovered = false,
                    pressed = pressed,
                    hoverScale = 1f,
                    pressScale = 0.968f,
                )
                .aspectRatio(16f / 9f)
                .clip(BackdropCornerShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .border(1.dp, idleBorder, BackdropCornerShape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick,
                ),
        ) {
            BackdropCardBody(
                title = title,
                subtitle = subtitle,
                progressFraction = progressFraction,
                scrimBrush = scrimBrush,
                imageContent = imageContent,
            )
        }
        return
    }

    val scope = rememberCoroutineScope()
    val driver = remember { CardInteractionDriver(hoverScale = 1.024f, pressScale = 0.968f) }
    val latestOnHoverIntent by rememberUpdatedState(onHoverIntent)
    val itemTransitionSuspended = LocalItemTransitionSuspended.current
    val latestItemTransitionSuspended by rememberUpdatedState(itemTransitionSuspended)
    LaunchedEffect(itemTransitionSuspended) {
        if (itemTransitionSuspended) {
            driver.setPressed(false, scope, immediate = true)
            driver.setHovered(false, scope)
        }
    }

    val activeBorder = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f)
    val playBgColor = MaterialTheme.colorScheme.primaryContainer
    val playFgColor = MaterialTheme.colorScheme.onPrimaryContainer
    val pressTint = MaterialTheme.colorScheme.onSurface
    val playTrianglePath = remember { Path() }

    Box(
        modifier = modifier
            .expressivePointerHand()
            .pointerInput(driver) {
                awaitPointerEventScope {
                    var entered = false
                    var mouseHovered = false
                    var entryPos = Offset.Zero
                    var pendingHoverJob: Job? = null
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull()
                        when (event.type) {
                            PointerEventType.Enter -> {
                                entered = true
                                entryPos = change?.position ?: Offset.Zero
                                if (!latestItemTransitionSuspended && !mouseHovered) {
                                    pendingHoverJob?.cancel()
                                    pendingHoverJob = scope.launch {
                                        delay(45L)
                                        if (entered && !mouseHovered && !latestItemTransitionSuspended) {
                                            mouseHovered = true
                                            driver.setHovered(true, scope, latestOnHoverIntent)
                                        }
                                    }
                                }
                            }
                            PointerEventType.Move -> {
                                if (event.changes.any { it.isConsumed }) {
                                    driver.setPressed(false, scope, immediate = true)
                                } else if (!latestItemTransitionSuspended && entered && !mouseHovered && event.changes.none { it.pressed }) {
                                    val pos = change?.position
                                    if (pos != null && kotlin.math.hypot((pos.x - entryPos.x).toDouble(), (pos.y - entryPos.y).toDouble()) >= 2.0) {
                                        pendingHoverJob?.cancel()
                                        pendingHoverJob = null
                                        mouseHovered = true
                                        driver.setHovered(true, scope, latestOnHoverIntent)
                                    }
                                }
                            }
                            PointerEventType.Exit -> {
                                entered = false
                                mouseHovered = false
                                pendingHoverJob?.cancel()
                                pendingHoverJob = null
                                driver.setPressed(false, scope, immediate = true)
                                driver.setHovered(false, scope)
                            }
                            PointerEventType.Press -> {
                                if (!mouseHovered) {
                                    entered = false
                                    pendingHoverJob?.cancel()
                                    pendingHoverJob = null
                                }
                                if (event.changes.none { it.isConsumed }) {
                                    driver.setPressed(true, scope)
                                }
                            }
                            PointerEventType.Release -> {
                                if (!mouseHovered) {
                                    entered = false
                                    pendingHoverJob?.cancel()
                                    pendingHoverJob = null
                                }
                                driver.setPressed(false, scope)
                            }
                        }
                    }
                }
            }
            .graphicsLayer {
                val s = if (itemTransitionSuspended) 1f else driver.scaleAnim.value
                if (s != 1f) {
                    scaleX = s
                    scaleY = s
                }
            }
            .aspectRatio(16f / 9f)
            .clip(BackdropCornerShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .drawWithContent {
                drawContent()
                val t = if (itemTransitionSuspended) 0f else driver.hoverAnim.value
                val p = if (itemTransitionSuspended) 0f else driver.pressAnim.value
                val isFocused = driver.focused.value
                if (t > 0.01f) {
                    val radius = (18.dp.toPx()) * (0.80f + 0.20f * t - 0.08f * p)
                    val cx = size.width - 28.dp.toPx()
                    val cy = 28.dp.toPx()
                    drawCircle(
                        color = playBgColor.copy(alpha = 0.94f * t),
                        radius = radius,
                        center = Offset(cx, cy),
                    )
                    val tri = radius * 0.44f
                    playTrianglePath.reset()
                    playTrianglePath.moveTo(cx - tri * 0.65f, cy - tri)
                    playTrianglePath.lineTo(cx + tri * 1.05f, cy)
                    playTrianglePath.lineTo(cx - tri * 0.65f, cy + tri)
                    playTrianglePath.close()
                    drawPath(
                        path = playTrianglePath,
                        color = playFgColor.copy(alpha = t),
                    )
                }
                if (p > 0.01f) {
                    drawRect(color = pressTint.copy(alpha = 0.11f * p))
                }
                val cornerPx = 18.dp.toPx()
                val highlight = if (isFocused) 1f else t
                drawRoundRect(
                    color = lerp(idleBorder, activeBorder, highlight),
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                    style = Stroke(width = if (isFocused) 2.2.dp.toPx() else 1.5.dp.toPx()),
                )
            }
            .clickable(
                interactionSource = null,
                indication = null,
                onClick = onClick,
            ),
    ) {
        BackdropCardBody(
            title = title,
            subtitle = subtitle,
            progressFraction = progressFraction,
            scrimBrush = scrimBrush,
            imageContent = imageContent,
        )
    }
}

@Composable
private fun BoxScope.BackdropCardBody(
    title: String,
    subtitle: String?,
    progressFraction: Float,
    scrimBrush: Brush,
    imageContent: @Composable BoxScope.() -> Unit,
) {
    imageContent()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scrimBrush),
    )

    Column(
        verticalArrangement = Arrangement.Bottom,
        modifier = Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .padding(14.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (progressFraction > 0.01f) {
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                )
            }
        }
    }
}
