package dev.aurefin.core.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sign


/**
 * Zero-recomposition pure-Canvas vertical scrollbar for [LazyListState].
 * Reads layoutInfo strictly inside the draw phase (0 recompositions & 0 TweenSpec allocations
 * during scrolling), while supporting click-to-jump and relative-offset thumb dragging.
 */
@Composable
fun AurefinVerticalScrollbar(
    listState: LazyListState,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    AurefinDrawOnlyScrollbar(
        computeThumb = {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            val visible = info.visibleItemsInfo
            if (total <= 0 || visible.isEmpty()) return@AurefinDrawOnlyScrollbar null
            val visibleCount = visible.size
            if (visibleCount >= total &&
                visible.first().index == 0 &&
                visible.first().offset >= 0 &&
                visible.last().offset + visible.last().size <= info.viewportEndOffset
            ) {
                return@AurefinDrawOnlyScrollbar null
            }
            val first = visible.first()
            val itemFraction = if (first.size > 0) {
                (-first.offset).coerceAtLeast(0).toFloat() / first.size.toFloat()
            } else {
                0f
            }
            val exactFirst = first.index + itemFraction
            val visibleSpan = visibleCount.toFloat().coerceAtLeast(1f)
            val thumbFrac = (visibleSpan / total.toFloat()).coerceIn(0.06f, 1f)
            val maxStart = (total - visibleSpan).coerceAtLeast(1f)
            val posFrac = (exactFirst / maxStart).coerceIn(0f, 1f)
            ScrollbarMetrics(thumbFraction = thumbFrac, positionFraction = posFrac)
        },
        onScrubFraction = { fraction ->
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            if (total > 0) {
                val visibleSpan = info.visibleItemsInfo.size.toFloat().coerceAtLeast(1f)
                val maxStart = (total - visibleSpan).coerceAtLeast(0f)
                val exactIndex = (fraction * maxStart).coerceIn(0f, (total - 1).toFloat())
                val targetIndex = exactIndex.toInt().coerceIn(0, total - 1)
                val avgItemPx = info.visibleItemsInfo.firstOrNull()?.size ?: 0
                val offsetPx = ((exactIndex - targetIndex) * avgItemPx).roundToInt().coerceAtLeast(0)
                scope.launch { listState.scrollToItem(targetIndex, offsetPx) }
            }
        },
        modifier = modifier,
    )
}

/**
 * Zero-recomposition pure-Canvas vertical scrollbar for [LazyGridState].
 */
@Composable
fun AurefinVerticalScrollbar(
    gridState: LazyGridState,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    AurefinDrawOnlyScrollbar(
        computeThumb = {
            val info = gridState.layoutInfo
            val total = info.totalItemsCount
            val visible = info.visibleItemsInfo
            if (total <= 0 || visible.isEmpty()) return@AurefinDrawOnlyScrollbar null
            val visibleCount = visible.size
            if (visibleCount >= total &&
                visible.first().index == 0 &&
                visible.first().offset.y >= 0 &&
                visible.last().offset.y + visible.last().size.height <= info.viewportEndOffset
            ) {
                return@AurefinDrawOnlyScrollbar null
            }
            val first = visible.first()
            val rowHeight = first.size.height.coerceAtLeast(1)
            val firstRow = first.row.coerceAtLeast(0)
            var cols = 0
            for (item in visible) {
                if (item.row == firstRow) cols++ else break
            }
            val safeCols = cols.coerceAtLeast(1)
            val totalRows = ((total + safeCols - 1) / safeCols).coerceAtLeast(1)
            val visibleRows = (info.viewportSize.height.toFloat() / rowHeight.toFloat()).coerceAtLeast(1f)
            val partialRow = (-first.offset.y).coerceAtLeast(0).toFloat() / rowHeight.toFloat()
            val exactRow = firstRow + partialRow
            val thumbFrac = (visibleRows / totalRows.toFloat()).coerceIn(0.06f, 1f)
            val maxStartRow = (totalRows - visibleRows).coerceAtLeast(1f)
            val posFrac = (exactRow / maxStartRow).coerceIn(0f, 1f)
            ScrollbarMetrics(thumbFraction = thumbFrac, positionFraction = posFrac)
        },
        onScrubFraction = { fraction ->
            val info = gridState.layoutInfo
            val total = info.totalItemsCount
            val visible = info.visibleItemsInfo
            if (total > 0 && visible.isNotEmpty()) {
                val first = visible.first()
                val firstRow = first.row.coerceAtLeast(0)
                var cols = 0
                for (item in visible) {
                    if (item.row == firstRow) cols++ else break
                }
                val safeCols = cols.coerceAtLeast(1)
                val totalRows = ((total + safeCols - 1) / safeCols).coerceAtLeast(1)
                val rowHeight = first.size.height.coerceAtLeast(1)
                val visibleRows = (info.viewportSize.height.toFloat() / rowHeight.toFloat()).coerceAtLeast(1f)
                val maxStartRow = (totalRows - visibleRows).coerceAtLeast(0f)
                val exactRow = (fraction * maxStartRow).coerceIn(0f, (totalRows - 1).toFloat())
                val targetRow = exactRow.toInt()
                val targetIndex = (targetRow * safeCols).coerceIn(0, total - 1)
                val offsetPx = ((exactRow - targetRow) * rowHeight).roundToInt().coerceAtLeast(0)
                scope.launch { gridState.scrollToItem(targetIndex, offsetPx) }
            }
        },
        modifier = modifier,
    )
}

private data class ScrollbarMetrics(
    val thumbFraction: Float,
    val positionFraction: Float,
)

private class ScrollbarDragState {
    var hovered: Boolean = false
    var dragging: Boolean = false
    var grabOffsetInThumbPx: Float = 0f
    var lastThumbTopPx: Float = 0f
    var lastThumbHeightPx: Float = 40f
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun AurefinDrawOnlyScrollbar(
    computeThumb: () -> ScrollbarMetrics?,
    onScrubFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val hoverAnim = remember { Animatable(0f) }
    val dragState = remember { ScrollbarDragState() }
    val unhoverColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.28f)
    val hoverColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.84f)

    fun syncHighlight() {
        val target = if (dragState.hovered || dragState.dragging) 1f else 0f
        scope.launch {
            hoverAnim.animateTo(target, AurefinMotion.fastEffectsSpring())
        }
    }

    Canvas(
        modifier = modifier
            .width(18.dp)
            .fillMaxHeight()
            .expressivePointerHand()
            .mouseOnlyHover { isHover ->
                dragState.hovered = isHover
                syncHighlight()
            }
            .pointerInput(onScrubFraction) {
                detectTapGestures { offset ->
                    val h = size.height.toFloat().coerceAtLeast(1f)
                    val thumbH = dragState.lastThumbHeightPx.coerceIn(1f, h)
                    val travel = (h - thumbH).coerceAtLeast(1f)
                    val desiredTop = (offset.y - thumbH / 2f).coerceIn(0f, travel)
                    onScrubFraction((desiredTop / travel).coerceIn(0f, 1f))
                }
            }
            .pointerInput(onScrubFraction) {
                detectVerticalDragGestures(
                    onDragStart = { startOffset ->
                        dragState.dragging = true
                        syncHighlight()
                        val top = dragState.lastThumbTopPx
                        val thumbH = dragState.lastThumbHeightPx
                        dragState.grabOffsetInThumbPx = if (startOffset.y in top..(top + thumbH)) {
                            startOffset.y - top
                        } else {
                            thumbH / 2f
                        }
                    },
                    onDragEnd = {
                        dragState.dragging = false
                        syncHighlight()
                    },
                    onDragCancel = {
                        dragState.dragging = false
                        syncHighlight()
                    },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        val h = size.height.toFloat().coerceAtLeast(1f)
                        val thumbH = dragState.lastThumbHeightPx.coerceIn(1f, h)
                        val travel = (h - thumbH).coerceAtLeast(1f)
                        val desiredTop = (change.position.y - dragState.grabOffsetInThumbPx).coerceIn(0f, travel)
                        onScrubFraction((desiredTop / travel).coerceIn(0f, 1f))
                    },
                )
            },
    ) {
        val metrics = computeThumb() ?: return@Canvas
        val minThumbPx = 42.dp.toPx().coerceAtMost(size.height * 0.5f)
        val thumbH = (metrics.thumbFraction * size.height).coerceIn(minThumbPx, size.height)
        val travel = (size.height - thumbH).coerceAtLeast(0f)
        val thumbTop = metrics.positionFraction * travel

        dragState.lastThumbTopPx = thumbTop
        dragState.lastThumbHeightPx = thumbH

        val t = hoverAnim.value
        val thickness = (5.5f + 3.0f * t).dp.toPx()
        val left = (size.width - thickness) - 2.dp.toPx()
        val radius = thickness / 2f

        drawRoundRect(
            color = lerp(unhoverColor, hoverColor, t),
            topLeft = Offset(left, thumbTop),
            size = Size(thickness, thumbH),
            cornerRadius = CornerRadius(radius, radius),
        )
    }
}

/**
 * Touch drag-scroll + frame-locked exponential inertia fling for Windows AWT/Skiko where
 * touch input is downgraded to `PointerType.Mouse` left-button drag:
 * - Intercepts in [PointerEventPass.Initial] once drag exceeds `touchSlop` on the target axis
 *   (with 1.15x directional lock for nested LazyColumn/LazyRow cooperation) so child cards
 *   cancel pressed state and never fire accidental clicks on lift.
 * - Supports tap-to-stop braking: tapping while an inertial fling is still gliding stops the
 *   list cleanly and consumes the tap so it never opens a card underneath.
 */
@Composable
fun Modifier.aurefinTouchScroll(
    state: ScrollableState,
    orientation: Orientation,
    enabled: Boolean = true,
): Modifier {
    val scope = rememberCoroutineScope()
    val flingController = remember(state, orientation) { TouchFlingController(state) }

    DisposableEffect(flingController) {
        onDispose { flingController.cancel() }
    }

    if (!enabled) return this

    return this.pointerInput(state, orientation, flingController) {
        val touchSlop = viewConfiguration.touchSlop.coerceAtLeast(8f)
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            val wasFlinging = flingController.isFlinging
            if (wasFlinging) {
                flingController.cancel()
                down.consume()
            }

            val velocityTracker = VelocityTracker()
            velocityTracker.addPosition(down.uptimeMillis, down.position)

            var totalDx = 0f
            var totalDy = 0f
            var lockedOnThisAxis = false
            var yieldedToOtherAxis = false

            while (true) {
                val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (!change.pressed) {
                    if (lockedOnThisAxis) {
                        change.consume()
                        val vel = velocityTracker.calculateVelocity()
                        val axisVel = if (orientation == Orientation.Vertical) vel.y else vel.x
                        // Natural touch scroll: dragging finger down (positive vel) scrolls content backward (negative scrollBy)
                        if (abs(axisVel) > 120f) {
                            flingController.launchFling(-axisVel, scope)
                        }
                    } else if (wasFlinging) {
                        change.consume()
                    }
                    break
                }

                if (change.isConsumed && !lockedOnThisAxis) {
                    yieldedToOtherAxis = true
                    break
                }

                val delta = change.positionChange()
                if (delta != Offset.Zero) {
                    velocityTracker.addPosition(change.uptimeMillis, change.position)
                    totalDx += delta.x
                    totalDy += delta.y

                    if (!lockedOnThisAxis && !yieldedToOtherAxis) {
                        val primaryTotal = if (orientation == Orientation.Vertical) abs(totalDy) else abs(totalDx)
                        val crossTotal = if (orientation == Orientation.Vertical) abs(totalDx) else abs(totalDy)
                        if (primaryTotal > touchSlop && primaryTotal >= crossTotal * 1.15f) {
                            lockedOnThisAxis = true
                        } else if (crossTotal > touchSlop && crossTotal > primaryTotal * 1.15f) {
                            yieldedToOtherAxis = true
                        }
                    }

                    if (lockedOnThisAxis) {
                        change.consume()
                        val axisDelta = if (orientation == Orientation.Vertical) delta.y else delta.x
                        if (abs(axisDelta) > 0.01f) {
                            scope.launch { state.scrollBy(-axisDelta) }
                        }
                    }
                }
            }
        }
    }
}

private class TouchFlingController(
    private val state: ScrollableState,
) {
    private var flingJob: Job? = null

    val isFlinging: Boolean
        get() = flingJob?.isActive == true

    fun cancel() {
        flingJob?.cancel()
        flingJob = null
    }

    fun launchFling(initialVelocityPxPerSec: Float, scope: CoroutineScope) {
        cancel()
        var velocity = initialVelocityPxPerSec.coerceIn(-9500f, 9500f)
        val frictionLambda = 4.6
        flingJob = scope.launch {
            var lastNanos = withFrameNanos { it }
            while (isActive && abs(velocity) > 35f) {
                val now = withFrameNanos { it }
                val dtSec = ((now - lastNanos) / 1_000_000_000.0).coerceIn(0.004, 0.04)
                lastNanos = now
                val step = (velocity * dtSec).toFloat()
                val consumed = state.scrollBy(step)
                if (abs(consumed) < 0.05f && abs(step) > 0.8f) {
                    break
                }
                velocity *= exp(-frictionLambda * dtSec).toFloat()
            }
        }
    }
}

/**
 * Smooth Windows desktop vertical wheel scrolling + automatic touch drag/fling in touch mode:
 * - Distinguishes precision touchpads (high-frequency fractional deltas -> direct responsive scroll)
 *   from discrete mouse wheels (velocity-accelerated frame-locked exponential curve).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.smoothDesktopVerticalScroll(
    state: ScrollableState,
    pixelsPerNotch: Float = 96f,
): Modifier {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val scaledNotchPx = pixelsPerNotch * density.coerceIn(1f, 3f)
    val controller = remember(state) { SmoothWheelController(state, scaledNotchPx) }
    controller.pixelsPerNotch = scaledNotchPx

    DisposableEffect(controller) {
        onDispose { controller.cancel() }
    }

    return this
        .aurefinTouchScroll(state = state, orientation = Orientation.Vertical)
        .onPointerEvent(PointerEventType.Scroll) { event ->
            val change = event.changes.firstOrNull() ?: return@onPointerEvent
            // Let Shift+Wheel pass through to horizontal shelves when hovered
            if (event.keyboardModifiers.isShiftPressed) return@onPointerEvent
            val deltaY = change.scrollDelta.y
            if (deltaY == 0f) return@onPointerEvent
            change.consume()
            controller.addDelta(deltaY, scope)
        }
}

/**
 * Smooth Windows desktop horizontal wheel scrolling + automatic touch drag/fling for [LazyRow] shelves:
 * Supports native horizontal scroll wheels/touchpad 2-finger swipes, Shift + vertical wheel, and touch swipe.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Modifier.smoothDesktopHorizontalScroll(
    state: ScrollableState,
    pixelsPerNotch: Float = 104f,
): Modifier {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val scaledNotchPx = pixelsPerNotch * density.coerceIn(1f, 3f)
    val controller = remember(state) { SmoothWheelController(state, scaledNotchPx) }
    controller.pixelsPerNotch = scaledNotchPx

    DisposableEffect(controller) {
        onDispose { controller.cancel() }
    }

    return this
        .aurefinTouchScroll(state = state, orientation = Orientation.Horizontal)
        .onPointerEvent(PointerEventType.Scroll) { event ->
            val change = event.changes.firstOrNull() ?: return@onPointerEvent
            val rawDelta = when {
                abs(change.scrollDelta.x) > 0.001f -> change.scrollDelta.x
                event.keyboardModifiers.isShiftPressed && abs(change.scrollDelta.y) > 0.001f -> change.scrollDelta.y
                else -> 0f
            }
            if (rawDelta == 0f) return@onPointerEvent
            change.consume()
            controller.addDelta(rawDelta, scope)
        }
}

/**
 * M3 Expressive desktop horizontal shelf wrapper for [LazyRow]:
 * Adds Shift+Wheel / touchpad smooth horizontal scroll plus hover-revealed floating pill
 * left/right scroll buttons (zero recomposition during scroll; visibility flips only at edges).
 */
/**
 * Gives a LazyRow/LazyVerticalGrid extra vertical/horizontal breathing room INSIDE its own clipToBounds
 * viewport without changing the outer layout size or the visual item positions (pair with matching
 * contentPadding on the list). Prevents hover scale (1.028x) on the first row/column from being sliced
 * by the scroll container's top edge clip.
 */
fun Modifier.hoverBleed(
    verticalBleed: Dp = 12.dp,
    horizontalBleed: Dp = 8.dp,
): Modifier = this.layout { measurable, constraints ->
    val vPad = verticalBleed.roundToPx()
    val hPad = horizontalBleed.roundToPx()
    val childMaxW = (constraints.maxWidth + 2 * hPad).coerceAtLeast(constraints.minWidth)
    val childMaxH = if (constraints.maxHeight != Constraints.Infinity) {
        (constraints.maxHeight + 2 * vPad).coerceAtLeast(constraints.minHeight)
    } else {
        Constraints.Infinity
    }
    val placeable = measurable.measure(
        constraints.copy(
            minWidth = (constraints.minWidth + 2 * hPad).coerceAtLeast(0),
            maxWidth = childMaxW,
            minHeight = (constraints.minHeight + 2 * vPad).coerceAtLeast(0),
            maxHeight = childMaxH,
        ),
    )
    val outerW = (placeable.width - 2 * hPad).coerceIn(constraints.minWidth, constraints.maxWidth)
    val outerH = if (constraints.maxHeight != Constraints.Infinity) {
        (placeable.height - 2 * vPad).coerceIn(constraints.minHeight, constraints.maxHeight)
    } else {
        (placeable.height - 2 * vPad).coerceAtLeast(constraints.minHeight)
    }
    layout(outerW, outerH) {
        placeable.placeRelative(-hPad, -vPad)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun AurefinHorizontalShelf(
    listState: LazyListState,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(Modifier) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var shelfHovered by remember { mutableStateOf(false) }
    val canScrollBackward by remember(listState) {
        derivedStateOf { listState.canScrollBackward }
    }
    val canScrollForward by remember(listState) {
        derivedStateOf { listState.canScrollForward }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .mouseOnlyHover { shelfHovered = it },
    ) {
        content(Modifier.smoothDesktopHorizontalScroll(listState))

        if (shelfHovered && canScrollBackward) {
            ShelfArrowPill(
                icon = Icons.Rounded.ChevronLeft,
                contentDescription = "向左滚动",
                onClick = {
                    val step = (listState.layoutInfo.viewportSize.width * 0.78f).coerceAtLeast(320f)
                    scope.launch {
                        listState.animateScrollBy(-step, AurefinMotion.defaultSpatialSpring())
                    }
                },
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 6.dp),
            )
        }

        if (shelfHovered && canScrollForward) {
            ShelfArrowPill(
                icon = Icons.Rounded.ChevronRight,
                contentDescription = "向右滚动",
                onClick = {
                    val step = (listState.layoutInfo.viewportSize.width * 0.78f).coerceAtLeast(320f)
                    scope.launch {
                        listState.animateScrollBy(step, AurefinMotion.defaultSpatialSpring())
                    }
                },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 6.dp),
            )
        }
    }
}

@Composable
private fun ShelfArrowPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        shadowElevation = 6.dp,
        modifier = modifier,
    ) {
        AurefinExpressiveIconButton(
            icon = icon,
            contentDescription = contentDescription,
            onClick = onClick,
            size = 38.dp,
            iconSize = 22.dp,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f),
        )
    }
}

private class SmoothWheelController(
    private val state: ScrollableState,
    var pixelsPerNotch: Float,
) {
    private var remainingPx: Float = 0f
    private var animJob: Job? = null
    private var lastWheelNanos: Long = 0L
    private var wheelBurstCount: Int = 0
    private var activeLambda: Double = 18.5

    fun cancel() {
        animJob?.cancel()
        animJob = null
        remainingPx = 0f
    }

    fun addDelta(scrollDelta: Float, scope: CoroutineScope) {
        val nowNs = System.nanoTime()
        val dtMs = if (lastWheelNanos == 0L) 999L else (nowNs - lastWheelNanos) / 1_000_000L
        lastWheelNanos = nowNs

        // High-precision touchpad input emits small fractional deltas (<0.45):
        // avoid double-inertia lag by using tight direct tracking.
        val isPrecisionTrackpad = abs(scrollDelta) < 0.45f
        val addedPx = if (isPrecisionTrackpad) {
            wheelBurstCount = 0
            activeLambda = 42.0
            scrollDelta * (pixelsPerNotch * 0.85f)
        } else {
            // Discrete mouse wheel: single ticks are crisp and precise; rapid consecutive ticks
            // smoothly accelerate up to 2.15x so long media grids glide effortlessly.
            wheelBurstCount = if (dtMs < 150L) (wheelBurstCount + 1).coerceAtMost(8) else 0
            val accel = 1.0f + (wheelBurstCount * 0.145f).coerceAtMost(1.15f)
            activeLambda = if (wheelBurstCount >= 3) 15.5 else 18.5
            scrollDelta * pixelsPerNotch * accel
        }

        // Instant direction reversal feels crisp and responsive
        if (remainingPx != 0f && (remainingPx > 0f) != (addedPx > 0f)) {
            remainingPx = 0f
            wheelBurstCount = 0
        }
        remainingPx = (remainingPx + addedPx).coerceIn(-3400f, 3400f)

        if (animJob?.isActive != true) {
            animJob = scope.launch {
                // 9ms seed matches both 60Hz and 120Hz displays without a 2x first-frame jump
                var lastNanos = System.nanoTime() - 9_000_000L
                while (isActive && abs(remainingPx) > 0.25f) {
                    val now = withFrameNanos { it }
                    val dtSec = ((now - lastNanos) / 1_000_000_000.0).coerceIn(0.004, 0.04)
                    lastNanos = now

                    val fraction = (1.0 - exp(-activeLambda * dtSec)).toFloat()
                    val step = remainingPx * fraction
                    remainingPx -= step

                    val consumed = state.scrollBy(step)
                    // Hit top/bottom boundary: stop cleanly with zero twitch or bounce lag
                    if (abs(consumed) < 0.05f && abs(step) > 0.8f) {
                        remainingPx = 0f
                        break
                    }
                }
                remainingPx = 0f
            }
        }
    }
}
