package dev.aurefin.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.collections.immutable.ImmutableList
import kotlin.math.roundToInt

@Immutable
data class NavRailDestination(
    val id: String,
    val label: String,
    val icon: ImageVector,
)

val NavRailCollapsedWidth = 84.dp
val NavRailExpandedWidth = 224.dp
val NavRailHorizontalPadding = 12.dp
val NavRailExpandedInnerWidth = NavRailExpandedWidth - NavRailHorizontalPadding * 2

/**
 * Measures child content at a constant [expandedWidth] while anchoring it at x = 0 and reporting
 * the incoming available width, so icons remain stationary and labels/logos NEVER re-wrap,
 * squish, or flash ellipsis mid-transition during rail expand/collapse.
 */
fun Modifier.railFixedExpandedContent(
    expandedWidth: Dp = NavRailExpandedInnerWidth,
): Modifier = this.layout { measurable, constraints ->
    val fixedW = expandedWidth.roundToPx().coerceAtLeast(0)
    val placeable = measurable.measure(
        constraints.copy(minWidth = fixedW, maxWidth = fixedW),
    )
    val reportW = if (constraints.hasBoundedWidth) {
        constraints.maxWidth.coerceIn(constraints.minWidth, fixedW.coerceAtLeast(constraints.minWidth))
    } else {
        fixedW
    }
    layout(reportW, placeable.height) {
        placeable.placeRelative(0, 0)
    }
}

/**
 * Measures child content at constant [expandedWidth] (never squishing horizontal items like theme
 * swatches) while smoothly collapsing its vertical height to 0 as [expandProgress] reaches 0.
 */
fun Modifier.railCollapsibleHeight(
    expandProgress: () -> Float,
    expandedWidth: Dp = NavRailExpandedInnerWidth,
): Modifier = this.layout { measurable, constraints ->
    val fixedW = expandedWidth.roundToPx().coerceAtLeast(0)
    val placeable = measurable.measure(
        constraints.copy(minWidth = fixedW, maxWidth = fixedW),
    )
    val p = expandProgress().coerceIn(0f, 1f)
    val h = (placeable.height * p).roundToInt().coerceIn(constraints.minHeight, constraints.maxHeight)
    val reportW = if (constraints.hasBoundedWidth) {
        constraints.maxWidth.coerceIn(constraints.minWidth, fixedW.coerceAtLeast(constraints.minWidth))
    } else {
        fixedW
    }
    layout(reportW, h) {
        if (h > 0) {
            placeable.placeRelative(0, 0)
        }
    }
}

/**
 * Adaptive Material 3 Expressive Navigation Rail:
 * - Animates outer width strictly in the layout phase via [expandProgress] (zero root recomposition)
 * - Keeps icons rock-solid centered in the 60dp collapsed slot while measuring labels at constant
 *   expanded width (zero ellipsis jump / zero per-frame text relayout)
 * - Draws the active pill indicator directly with true corner radii in the draw phase (zero
 *   stretched corners or clipped overshoot edges)
 */
@Composable
fun AurefinNavigationRail(
    destinations: ImmutableList<NavRailDestination>,
    selectedId: String,
    expanded: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    expandProgress: () -> Float = { if (expanded) 1f else 0f },
    onExpandedGesture: ((Boolean) -> Unit)? = null,
    ignoreLeftEdgeGesture: Boolean = false,
    compactVertical: Boolean = false,
    header: @Composable () -> Unit = {},
    footer: @Composable () -> Unit = {},
) {
    val verticalPadding = if (compactVertical) 8.dp else 16.dp
    val headerGap = if (compactVertical) 6.dp else 16.dp
    val itemSpacing = if (compactVertical) 4.dp else 6.dp
    val itemHeight = if (compactVertical) 38.dp else 48.dp
    val itemIconSize = if (compactVertical) 20.dp else 22.dp
    val listBottomPadding = if (compactVertical) 0.dp else 8.dp
    val footerGap = if (compactVertical) 4.dp else 6.dp

    Column(
        modifier = modifier
            .layout { measurable, constraints ->
                val collapsedPx = NavRailCollapsedWidth.toPx()
                val expandedPx = NavRailExpandedWidth.toPx()
                val w = NavRailMotionMath.interpolateWidthPx(collapsedPx, expandedPx, expandProgress())
                    .roundToInt()
                    .coerceIn(constraints.minWidth, constraints.maxWidth)
                val placeable = measurable.measure(Constraints.fixed(w, constraints.maxHeight))
                layout(w, placeable.height) {
                    placeable.placeRelative(0, 0)
                }
            }
            .fillMaxHeight()
            .clipToBounds()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .then(
                if (onExpandedGesture != null) {
                    Modifier.pointerInput(expanded, onExpandedGesture, ignoreLeftEdgeGesture) {
                        var startX = 0f
                        var dragAccum = 0f
                        val edgeGuardPx = if (ignoreLeftEdgeGesture) 28.dp.toPx() else 0f
                        val thresholdPx = 36.dp.toPx()
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                startX = offset.x
                                dragAccum = 0f
                            },
                            onHorizontalDrag = { _, dragAmount ->
                                if (startX >= edgeGuardPx) {
                                    dragAccum += dragAmount
                                }
                            },
                            onDragEnd = {
                                if (startX < edgeGuardPx) return@detectHorizontalDragGestures
                                if (!expanded && dragAccum > thresholdPx) {
                                    onExpandedGesture(true)
                                } else if (expanded && dragAccum < -thresholdPx) {
                                    onExpandedGesture(false)
                                }
                            },
                        )
                    }
                } else {
                    Modifier
                },
            )
            .padding(horizontal = NavRailHorizontalPadding, vertical = verticalPadding),
        horizontalAlignment = Alignment.Start,
    ) {
        header()
        Spacer(Modifier.height(headerGap))

        Column(
            verticalArrangement = Arrangement.spacedBy(itemSpacing),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = listBottomPadding),
        ) {
            destinations.forEach { dest ->
                AurefinNavigationRailItem(
                    icon = dest.icon,
                    label = dest.label,
                    selected = dest.id == selectedId,
                    expandProgress = expandProgress,
                    onClick = { onSelect(dest.id) },
                    itemHeight = itemHeight,
                    iconSize = itemIconSize,
                    key = dest.id,
                )
            }
        }

        Spacer(Modifier.height(footerGap))
        footer()
    }
}

/**
 * Single M3 Expressive Navigation Rail pill item shared by top destinations and compact footer actions.
 * Keeps icons centered on the 60dp collapsed slot axis while smoothly fading/sliding the label in
 * at constant expanded width so labels never wrap or jump mid-transition.
 */
@Composable
fun AurefinNavigationRailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    expandProgress: () -> Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    itemHeight: Dp = 48.dp,
    iconSize: Dp = 22.dp,
    unselectedContentColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
    key: Any = label,
) {
    val interactionSource = remember(key) { MutableInteractionSource() }
    val (hoveredState, mouseHoverModifier) = rememberMouseOnlyHoverState()
    val hovered = hoveredState.value
    val rawPressed by interactionSource.collectIsPressedAsState()
    val pressed = rememberMinDurationPressed(rawPressed)
    val rawFocused by interactionSource.collectIsFocusedAsState()
    var focusedByPointer by remember(key) { mutableStateOf(false) }
    if (rawPressed) focusedByPointer = true
    if (!rawFocused) focusedByPointer = false
    val focused = rawFocused && !focusedByPointer

    val restingCorner = itemHeight / 2
    val pillCornerState = animateDpAsState(
        targetValue = if (pressed) 14.dp else restingCorner,
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "railPillCorner",
    )
    val baseSurfaceColor by animateColorAsState(
        targetValue = when {
            pressed -> MaterialTheme.colorScheme.surfaceContainerHighest
            hovered -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "railBaseBg",
    )
    val indicatorColor = MaterialTheme.colorScheme.secondaryContainer
    val contentColor by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else if (hovered) {
            MaterialTheme.colorScheme.onSurface
        } else {
            unselectedContentColor
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "railContent",
    )
    val iconScale = animateFloatAsState(
        targetValue = when {
            pressed -> 0.90f
            selected -> 1.09f
            hovered -> 1.06f
            else -> 1f
        },
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "railIconScale",
    )
    val indicatorProgress = animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = AurefinMotion.defaultSpatialSpring(),
        label = "railIndicatorProgress",
    )
    val focusBorderColor = MaterialTheme.colorScheme.primary
    val focusStrokePx = with(LocalDensity.current) { 1.8.dp.toPx() }
    val collapsedInnerWidth = NavRailCollapsedWidth - NavRailHorizontalPadding * 2
    val iconStartPadding = ((collapsedInnerWidth - iconSize) / 2).coerceAtLeast(0.dp)
    val labelGap = (53.dp - iconStartPadding - iconSize).coerceAtLeast(8.dp)

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .height(itemHeight)
            .then(mouseHoverModifier)
            .expressivePointerHand()
            .expressiveInteractiveScale(
                hovered = hovered,
                pressed = pressed,
                focused = focused,
                hoverScale = 1.015f,
                pressScale = 0.962f,
            )
            .drawWithContent {
                val cornerPx = pillCornerState.value.toPx().coerceAtMost(size.height / 2f)
                val cr = CornerRadius(cornerPx, cornerPx)
                drawRoundRect(color = baseSurfaceColor, cornerRadius = cr)
                val ind = indicatorProgress.value
                if (ind > 0.005f) {
                    val widthFrac = (0.56f + 0.44f * ind).coerceIn(0.56f, 1f)
                    val indW = size.width * widthFrac
                    val left = (size.width - indW) / 2f
                    drawRoundRect(
                        color = indicatorColor.copy(alpha = ind.coerceIn(0f, 1f)),
                        topLeft = Offset(left, 0f),
                        size = Size(indW, size.height),
                        cornerRadius = cr,
                    )
                }
                drawContent()
                if (focused) {
                    drawInsetRoundedBorder(
                        color = focusBorderColor,
                        widthPx = focusStrokePx,
                        cornerRadiusPx = cornerPx,
                    )
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .railFixedExpandedContent()
                .fillMaxHeight()
                .padding(start = iconStartPadding, end = 12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = contentColor,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        val s = iconScale.value
                        scaleX = s
                        scaleY = s
                    },
            )
            Spacer(Modifier.width(labelGap))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.graphicsLayer {
                    val a = NavRailMotionMath.contentAlpha(expandProgress(), revealStart = 0.22f)
                    alpha = a
                    translationX = NavRailMotionMath.contentTranslationXPx(a, 6.dp.toPx())
                },
            )
        }
    }
}

val BottomNavBarHeight = 76.dp

/**
 * Compact M3 Expressive Bottom Navigation Bar for portrait layouts (maxHeight > maxWidth).
 * Renders up to 5 thumb-reachable destinations with spring pill indicators and zero blur.
 */
@Composable
fun AurefinBottomNavigationBar(
    destinations: ImmutableList<NavRailDestination>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    barHeight: Dp = BottomNavBarHeight,
) {
    val isCompactHeight = barHeight < 68.dp
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceEvenly,
        modifier = modifier
            .fillMaxWidth()
            .height(barHeight)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 8.dp, vertical = if (isCompactHeight) 4.dp else 8.dp),
    ) {
        destinations.forEach { dest ->
            val selected = dest.id == selectedId
            val interactionSource = remember(dest.id) { MutableInteractionSource() }
            val (hoveredState, mouseHoverModifier) = rememberMouseOnlyHoverState()
            val hovered = hoveredState.value
            val rawPressed by interactionSource.collectIsPressedAsState()
            val pressed = rememberMinDurationPressed(rawPressed)

            val indicatorProgress = animateFloatAsState(
                targetValue = if (selected) 1f else 0f,
                animationSpec = AurefinMotion.fastSpatialSpring(),
                label = "bottomNavIndicator",
            )
            val contentColor by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                animationSpec = AurefinMotion.fastEffectsSpring(),
                label = "bottomNavContent",
            )
            val indicatorColor = MaterialTheme.colorScheme.secondaryContainer

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .then(mouseHoverModifier)
                    .expressivePointerHand()
                    .expressiveInteractiveScale(
                        hovered = hovered,
                        pressed = pressed,
                        hoverScale = 1.03f,
                        pressScale = 0.94f,
                    )
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = { onSelect(dest.id) },
                    ),
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .widthIn(max = 64.dp)
                        .fillMaxWidth(0.88f)
                        .height(if (isCompactHeight) 28.dp else 32.dp)
                        .drawWithContent {
                            val ind = indicatorProgress.value
                            if (ind > 0.01f) {
                                val w = size.width * (0.45f + 0.55f * ind)
                                val left = (size.width - w) / 2f
                                val r = size.height / 2f
                                drawRoundRect(
                                    color = indicatorColor.copy(alpha = ind.coerceIn(0f, 1f)),
                                    topLeft = Offset(left, 0f),
                                    size = Size(w, size.height),
                                    cornerRadius = CornerRadius(r, r),
                                )
                            }
                            drawContent()
                        },
                ) {
                    Icon(
                        imageVector = dest.icon,
                        contentDescription = dest.label,
                        tint = contentColor,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = dest.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
