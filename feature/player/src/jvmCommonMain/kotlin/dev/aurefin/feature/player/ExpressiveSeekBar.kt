package dev.aurefin.feature.player

import dev.aurefin.core.designsystem.aurefinStrings

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.widthIn
import dev.aurefin.core.designsystem.LocalInputMode
import dev.aurefin.core.designsystem.mouseOnlyHover
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import dev.aurefin.core.designsystem.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.size
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.expressivePointerHand
import dev.aurefin.core.jellyfin.JellyfinChapterMarker
import dev.aurefin.core.jellyfin.JellyfinMediaSegment
import dev.aurefin.core.jellyfin.JellyfinMediaSegmentType
import dev.aurefin.core.jellyfin.JellyfinTrickplayInfo
import dev.aurefin.core.player.PlayerTimeState
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Isolated leaf Composable for the M3 Expressive Seek Bar (DESIGN_M3E.md #13):
 * - Subscribes directly to high-frequency [timeStateFlow] so time-pos updates NEVER recompose
 *   the surrounding OSD overlay or drawers.
 * - Expands track height and vertical pill handle elastically on hover/drag using fastSpatialSpring.
 * - Renders M3 Expressive wavy active track while playing (driven by existing playback clock for
 *   zero extra transparent-window wakeups) and flattens cleanly when paused or scrubbing.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ExpressiveSeekBar(
    timeStateFlow: StateFlow<PlayerTimeState>,
    chapters: ImmutableList<JellyfinChapterMarker>,
    segments: ImmutableList<JellyfinMediaSegment> = persistentListOf(),
    onSeekCommit: (Double) -> Unit,
    onScrubbingChanged: (Boolean) -> Unit,
    onPointerActivity: () -> Unit,
    isPlaying: Boolean = false,
    playbackSpeed: Double = 1.0,
    onChapterClick: (() -> Unit)? = null,
    trickplay: JellyfinTrickplayInfo? = null,
    peekTrickplayTile: ((tileIndex: Int) -> ImageBitmap?)? = null,
    loadTrickplayTile: (suspend (tileIndex: Int) -> ImageBitmap?)? = null,
    modifier: Modifier = Modifier,
) {
    val isTouch = LocalInputMode.current.isTouchLike
    val timeState = timeStateFlow.collectAsState()
    var isHovered by remember { mutableStateOf(false) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var hoverFraction by remember { mutableFloatStateOf(0f) }
    var showRemaining by remember { mutableStateOf(false) }
    val effectiveHovered = isHovered

    val durationSec by remember {
        derivedStateOf { timeState.value.durationSeconds.coerceAtLeast(0.0) }
    }
    val displayPosWholeSec by remember {
        derivedStateOf {
            val sec = if (isDragging) (dragFraction * durationSec) else timeState.value.positionSeconds
            sec.toLong().coerceAtLeast(0L)
        }
    }
    val durationWholeSec by remember {
        derivedStateOf { durationSec.toLong().coerceAtLeast(0L) }
    }

    val trackHeightState = animateDpAsState(
        targetValue = when {
            isDragging -> 12.dp
            effectiveHovered -> 9.dp
            else -> 6.dp
        },
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "seekBarTrackHeight",
    )
    val thumbWidthState = animateDpAsState(
        targetValue = if (isDragging || effectiveHovered) 6.dp else 4.dp,
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "seekBarThumbW",
    )
    val thumbHeightState = animateDpAsState(
        targetValue = when {
            isDragging -> 22.dp
            effectiveHovered -> 18.dp
            else -> 14.dp
        },
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "seekBarThumbH",
    )
    val waveAmpState = animateDpAsState(
        targetValue = if (isDragging) 0.dp else 1.6.dp,
        animationSpec = AurefinMotion.effectsSpring(),
        label = "seekBarWaveAmp",
    )
    val bubbleVisible = (effectiveHovered || isDragging) && durationSec > 0.0
    val bubbleAnimState = animateFloatAsState(
        targetValue = if (bubbleVisible) 1f else 0f,
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "seekBarBubbleAlpha",
    )

    val primaryColor = MaterialTheme.colorScheme.primary
    val onPrimaryColor = MaterialTheme.colorScheme.onPrimary
    val introSegmentColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.72f)
    val otherSegmentColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.62f)
    val bufferedColor = Color.White.copy(alpha = 0.34f)
    val trackBgColor = Color.White.copy(alpha = 0.16f)
    val chapterDotColor = Color.White.copy(alpha = 0.72f)
    val wavePath = remember { Path() }

    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (isTouch) 84.dp else 72.dp),
        ) {
            val density = LocalDensity.current
            val maxWidthPx = with(density) { maxWidth.toPx().coerceAtLeast(1f) }
            val previewFraction = if (isDragging) dragFraction else hoverFraction
            val previewSeconds = previewFraction * durationSec
            // Measure the real bubble width: with a chapter tag it is wide, with plain time ("11:13")
            // it is only ~48dp. Hardcoding 64.dp half-width shifts narrow bubbles ~40dp left of pointer.
            var bubbleWidthPx by remember { mutableIntStateOf(0) }
            var bubbleHeightPx by remember { mutableIntStateOf(0) }
            val measuredBubbleWidthPx = if (bubbleWidthPx > 0) {
                bubbleWidthPx.toFloat()
            } else {
                with(density) { 56.dp.toPx() }
            }
            val targetClampedX = seekBarBubbleTargetX(previewFraction, maxWidthPx, measuredBubbleWidthPx)
            val smoothBubbleX = animateFloatAsState(
                targetValue = targetClampedX,
                animationSpec = AurefinMotion.pointerTrackingSpring(),
                label = "seekBarBubbleX",
            )

            val previewFrame = remember(trickplay, previewSeconds, bubbleVisible, durationSec) {
                if (bubbleVisible && durationSec > 0.0) {
                    trickplay?.frameAt((previewSeconds * 1000.0).toLong())
                } else {
                    null
                }
            }
            var loadedTileIndex by remember(trickplay) { mutableIntStateOf(-1) }
            var loadedTileBitmap by remember(trickplay) { mutableStateOf<ImageBitmap?>(null) }

            val activeTileBitmap: ImageBitmap? = if (previewFrame != null) {
                peekTrickplayTile?.invoke(previewFrame.tileIndex)
                    ?: loadedTileBitmap.takeIf { loadedTileIndex == previewFrame.tileIndex }
            } else {
                null
            }

            if (previewFrame != null && loadTrickplayTile != null && activeTileBitmap == null) {
                LaunchedEffect(trickplay, previewFrame.tileIndex, bubbleVisible) {
                    if (!bubbleVisible) return@LaunchedEffect
                    val fetched = loadTrickplayTile(previewFrame.tileIndex)
                    if (fetched != null) {
                        loadedTileIndex = previewFrame.tileIndex
                        loadedTileBitmap = fetched
                    }
                }
            }

            if (bubbleAnimState.value > 0.01f && durationSec > 0.0) {
                val hoveredSegment = segments.firstOrNull { previewSeconds >= it.startSeconds && previewSeconds <= it.endSeconds }
                val activeChapter = chapters.lastOrNull { it.startSeconds <= previewSeconds }?.name
                val contextTag = hoveredSegment?.type?.displayLabel ?: activeChapter
                val bubbleText = if (contextTag != null) {
                    "${formatPlaybackTime(previewSeconds)} · $contextTag"
                } else {
                    formatPlaybackTime(previewSeconds)
                }

                val trackTopReservePx = with(density) { (if (isTouch) 56.dp else 44.dp).toPx() }
                val bubbleYOffset = if (activeTileBitmap != null && bubbleHeightPx > 0) {
                    (trackTopReservePx - bubbleHeightPx - with(density) { 8.dp.toPx() }).roundToInt()
                } else {
                    0
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .onSizeChanged {
                            bubbleWidthPx = it.width
                            bubbleHeightPx = it.height
                        }
                        .offset { IntOffset(smoothBubbleX.value.roundToInt(), bubbleYOffset) }
                        .graphicsLayer {
                            val a = bubbleAnimState.value
                            alpha = a
                            val s = 0.88f + 0.12f * a
                            scaleX = s
                            scaleY = s
                        },
                ) {
                    if (previewFrame != null && activeTileBitmap != null) {
                        val previewWidthDp = 160.dp
                        val aspect = (previewFrame.height.toFloat() / previewFrame.width.toFloat())
                            .coerceIn(0.35f, 1.2f)
                        val previewHeightDp = previewWidthDp * aspect
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color.Black,
                            shadowElevation = 6.dp,
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .size(width = previewWidthDp, height = previewHeightDp)
                                    .clip(RoundedCornerShape(12.dp)),
                            ) {
                                drawImage(
                                    image = activeTileBitmap,
                                    srcOffset = IntOffset(previewFrame.srcX, previewFrame.srcY),
                                    srcSize = IntSize(previewFrame.width, previewFrame.height),
                                    dstOffset = IntOffset.Zero,
                                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.96f),
                        shadowElevation = 4.dp,
                    ) {
                        Text(
                            text = bubbleText,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            val lastHoverMoveX = remember { floatArrayOf(Float.NaN) }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(if (isTouch) 48.dp else 36.dp)
                    .expressivePointerHand()
                    .mouseOnlyHover { hovered ->
                        isHovered = hovered
                        if (hovered) {
                            onPointerActivity()
                        } else {
                            lastHoverMoveX[0] = Float.NaN
                        }
                    }
                    .aurefinDesktopPointerEvents(
                        onMove = { event ->
                            if (isHovered) {
                                val x = event.changes.firstOrNull()?.position?.x
                                if (x != null) {
                                    hoverFraction = (x / maxWidthPx).coerceIn(0f, 1f)
                                    val prevX = lastHoverMoveX[0]
                                    if (prevX.isNaN()) {
                                        lastHoverMoveX[0] = x
                                    } else if (abs(x - prevX) >= 3f) {
                                        lastHoverMoveX[0] = x
                                        onPointerActivity()
                                    }
                                }
                            }
                        },
                    )
                    .pointerInput(durationSec) {
                        detectTapGestures { offset ->
                            if (durationSec <= 0.0) return@detectTapGestures
                            val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                            onSeekCommit(frac * durationSec)
                        }
                    }
                    .pointerInput(durationSec) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                if (durationSec <= 0.0) return@detectHorizontalDragGestures
                                isDragging = true
                                dragFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                onScrubbingChanged(true)
                            },
                            onHorizontalDrag = { change, _ ->
                                if (durationSec <= 0.0) return@detectHorizontalDragGestures
                                change.consume()
                                dragFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                hoverFraction = dragFraction
                            },
                            onDragEnd = {
                                if (isDragging) {
                                    isDragging = false
                                    onScrubbingChanged(false)
                                    if (durationSec > 0.0) {
                                        onSeekCommit(dragFraction * durationSec)
                                    }
                                }
                            },
                            onDragCancel = {
                                if (isDragging) {
                                    isDragging = false
                                    onScrubbingChanged(false)
                                }
                            },
                        )
                    },
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(22.dp),
                ) {
                    val barHeight = trackHeightState.value.toPx()
                    val centerY = size.height / 2f
                    val topY = centerY - barHeight / 2f
                    val radius = CornerRadius(barHeight / 2f, barHeight / 2f)

                    val currentTime = timeState.value
                    val activeFraction = if (isDragging) dragFraction else currentTime.progressFraction
                    val playedWidth = (activeFraction * size.width).coerceIn(0f, size.width)
                    val thumbW = thumbWidthState.value.toPx()
                    val thumbH = thumbHeightState.value.toPx()
                    val thumbGap = if (playedWidth > 1f) thumbW / 2f + 4.dp.toPx() else 0f
                    val unplayedStartX = (playedWidth + thumbGap).coerceAtMost(size.width)
                    val unplayedWidth = (size.width - unplayedStartX).coerceAtLeast(0f)

                    // Background track ONLY on the unplayed side (keeps the wavy active track completely clean underneath)
                    if (unplayedWidth > 1f) {
                        drawRoundRect(
                            color = trackBgColor,
                            topLeft = Offset(unplayedStartX, topY),
                            size = Size(unplayedWidth, barHeight),
                            cornerRadius = radius,
                        )
                    }

                    // Buffered region ONLY on the unplayed side (never bleeds white behind the wavy stroke)
                    val bufferedEndX = (currentTime.bufferedFraction * size.width).coerceIn(0f, size.width)
                    val bufferedUnplayedW = (bufferedEndX - unplayedStartX).coerceAtLeast(0f)
                    if (bufferedUnplayedW > 1f) {
                        drawRoundRect(
                            color = bufferedColor,
                            topLeft = Offset(unplayedStartX, topY),
                            size = Size(bufferedUnplayedW, barHeight),
                            cornerRadius = radius,
                        )
                    }

                    // MediaSegments spans (Intro / Outro / Recap) clipped to unplayed track so wave stays clean
                    if (durationSec > 0.0 && segments.isNotEmpty()) {
                        for (seg in segments) {
                            val rawStartX = ((seg.startSeconds / durationSec).toFloat().coerceIn(0f, 1f)) * size.width
                            val rawEndX = ((seg.endSeconds / durationSec).toFloat().coerceIn(0f, 1f)) * size.width
                            val startX = rawStartX.coerceAtLeast(unplayedStartX)
                            val segW = (rawEndX - startX).coerceAtLeast(0f)
                            if (segW > 2f) {
                                val segColor = if (seg.type == JellyfinMediaSegmentType.INTRO) {
                                    introSegmentColor
                                } else {
                                    otherSegmentColor
                                }
                                drawRoundRect(
                                    color = segColor,
                                    topLeft = Offset(startX, topY),
                                    size = Size(segW, barHeight),
                                    cornerRadius = radius,
                                )
                            }
                        }
                    }

                    // Active progress: calm static M3 Expressive wavy track, flattening cleanly while dragging
                    val waveAmpPx = waveAmpState.value.toPx()
                    val waveEndLimit = (playedWidth - thumbGap).coerceAtLeast(0f)
                    if (playedWidth > 1f) {
                        if (waveAmpPx > 0.15f && waveEndLimit > 12.dp.toPx()) {
                            val wavelength = 28.dp.toPx()
                            val stepPx = 4.dp.toPx()
                            wavePath.reset()
                            var x = barHeight / 2f
                            val endX = (waveEndLimit - barHeight / 2f).coerceAtLeast(x)
                            var first = true
                            while (x <= endX) {
                                val angle = (x / wavelength) * (2.0 * PI)
                                val y = centerY + (sin(angle) * waveAmpPx).toFloat()
                                if (first) {
                                    wavePath.moveTo(x, y)
                                    first = false
                                } else {
                                    wavePath.lineTo(x, y)
                                }
                                x += stepPx
                            }
                            if (endX > barHeight / 2f) {
                                val endAngle = (endX / wavelength) * (2.0 * PI)
                                wavePath.lineTo(endX, centerY + (sin(endAngle) * waveAmpPx).toFloat())
                            }
                            drawPath(
                                path = wavePath,
                                color = primaryColor,
                                style = Stroke(
                                    width = barHeight * 0.78f,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        } else if (waveEndLimit > 1f) {
                            drawRoundRect(
                                color = primaryColor,
                                topLeft = Offset(0f, topY),
                                size = Size(waveEndLimit, barHeight),
                                cornerRadius = radius,
                            )
                        }
                    }

                    // Chapter dots
                    if (durationSec > 0.0 && chapters.size > 1) {
                        val dotRadius = (barHeight * 0.24f).coerceAtLeast(1.8f)
                        for (chapter in chapters) {
                            val frac = (chapter.startSeconds / durationSec).toFloat()
                            if (frac in 0.01f..0.99f) {
                                drawCircle(
                                    color = chapterDotColor,
                                    radius = dotRadius,
                                    center = Offset(frac * size.width, centerY),
                                )
                            }
                        }
                    }

                    // M3 Expressive spring-animated vertical pill handle
                    val thumbX = (playedWidth - thumbW / 2f).coerceIn(0f, (size.width - thumbW).coerceAtLeast(0f))
                    drawRoundRect(
                        color = onPrimaryColor,
                        topLeft = Offset(thumbX, centerY - thumbH / 2f),
                        size = Size(thumbW, thumbH),
                        cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f),
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f, fill = false),
            ) {
                Text(
                    text = formatPlaybackTime(displayPosWholeSec.toDouble()),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.94f),
                )
                val currentChapterName = remember(chapters, displayPosWholeSec) {
                    if (chapters.isEmpty()) {
                        null
                    } else {
                        chapters.lastOrNull { it.startSeconds <= displayPosWholeSec.toDouble() }?.name?.takeIf { it.isNotBlank() }
                    }
                }
                if (currentChapterName != null) {
                    Text(
                        text = "· $currentChapterName",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 280.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (onChapterClick != null) {
                                    Modifier
                                        .expressivePointerHand(!isTouch)
                                        .clickable(onClick = onChapterClick)
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                } else {
                                    Modifier
                                },
                            ),
                    )
                }
            }
            val remainingWholeSec = (durationWholeSec - displayPosWholeSec).coerceAtLeast(0L)
            val rightLabel = when {
                durationWholeSec <= 0L -> "--:--"
                showRemaining -> "-${formatPlaybackTime(remainingWholeSec.toDouble())}"
                else -> formatPlaybackTime(durationWholeSec.toDouble())
            }
            val etaLabel = if (durationWholeSec > 0L && remainingWholeSec > 0L) {
                formatEndTimeEta(
                    remainingSeconds = remainingWholeSec.toDouble(),
                    speed = playbackSpeed,
                )
            } else {
                null
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (etaLabel != null) {
                    Text(
                        text = aurefinStrings().player.endsAtFormat.format(etaLabel),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.68f),
                    )
                }
                Box(
                    contentAlignment = Alignment.CenterEnd,
                    modifier = Modifier
                        .then(if (isTouch) Modifier.heightIn(min = 36.dp) else Modifier)
                        .expressivePointerHand(!isTouch)
                        .pointerInput(Unit) {
                            detectTapGestures { showRemaining = !showRemaining }
                        }
                        .padding(horizontal = if (isTouch) 6.dp else 0.dp),
                ) {
                    Text(
                        text = rightLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.86f),
                    )
                }
            }
        }
    }
}

/**
 * Computes bubble left-edge X so that the bubble center aligns with the pointer/thumb position
 * (fraction * barWidthPx) regardless of whether a chapter tag makes the bubble wider, clamped inside
 * [0, barWidthPx - bubbleWidthPx].
 */
internal fun seekBarBubbleTargetX(fraction: Float, barWidthPx: Float, bubbleWidthPx: Float): Float {
    val barW = barWidthPx.coerceAtLeast(0f)
    val bW = bubbleWidthPx.coerceIn(0f, barW)
    return (fraction.coerceIn(0f, 1f) * barW - bW / 2f).coerceIn(0f, (barW - bW).coerceAtLeast(0f))
}

private val ETA_TIME_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/**
 * Formats the estimated local wall-clock finish time ("HH:mm") for [remainingSeconds] at [speed].
 * Returns null when remaining duration is non-positive.
 */
internal fun formatEndTimeEta(
    remainingSeconds: Double,
    speed: Double = 1.0,
    nowMillis: Long = System.currentTimeMillis(),
    zoneId: ZoneId = ZoneId.systemDefault(),
): String? {
    if (remainingSeconds <= 0.0 || !remainingSeconds.isFinite()) return null
    val effectiveSpeed = speed.coerceIn(0.25, 4.0)
    val wallRemainingMillis = ((remainingSeconds / effectiveSpeed) * 1000.0).roundToLong()
    val endInstant = Instant.ofEpochMilli(nowMillis + wallRemainingMillis)
    return ETA_TIME_FORMATTER.format(endInstant.atZone(zoneId))
}

fun formatPlaybackTime(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0L)
    val h = total / 3600L
    val m = (total % 3600L) / 60L
    val s = total % 60L
    return if (h > 0L) {
        "%d:%02d:%02d".format(h, m, s)
    } else {
        "%02d:%02d".format(m, s)
    }
}
