package dev.aurefin.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Official Material 3 Expressive polygon-morphing loading indicator (RoundedPolygon sequence).
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AurefinMorphingLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
) {
    LoadingIndicator(
        modifier = modifier.size(size),
        color = MaterialTheme.colorScheme.primary,
    )
}

/**
 * M3 Expressive Floating Pill Toolbar (DESIGN_M3E.md #2).
 */
@Composable
fun AurefinFloatingToolbar(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            content = content,
        )
    }
}

/**
 * Subtle vertical group divider for M3 Expressive Floating Toolbars (separating segmented sort
 * radios from toggle filters).
 */
@Composable
fun AurefinToolbarDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .padding(horizontal = 2.dp)
            .width(1.dp)
            .height(20.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    )
}

/**
 * M3 Expressive Filter/Selection Chip (DESIGN_M3E.md #9):
 * Morphs corner radius across unselected (20dp pill) -> selected (10dp) -> pressed (8dp)
 * with fastSpatialSpring bounce, state layer press flash, keyboard focus ring, and hand cursor.
 */
@Composable
fun AurefinExpressiveChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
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
            pressed -> 8.dp
            selected -> 10.dp
            else -> 20.dp
        },
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "chipCorner",
    )
    val bg = animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            hovered -> MaterialTheme.colorScheme.surfaceContainerHighest
            else -> MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "chipBg",
    )
    val fg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onSecondaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "chipFg",
    )
    val border = animateColorAsState(
        targetValue = when {
            focused -> MaterialTheme.colorScheme.primary
            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.50f)
            hovered -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "chipBorder",
    )
    val pressTint = MaterialTheme.colorScheme.onSurface

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = modifier
            .then(mouseHoverModifier)
            .expressivePointerHand()
            .expressiveInteractiveScale(
                hovered = hovered,
                pressed = pressed,
                focused = focused,
                hoverScale = 1.028f,
                pressScale = 0.952f,
            )
            .drawBehind {
                val r = corner.value.toPx().coerceIn(0f, size.minDimension / 2f)
                drawRoundedFill(color = bg.value, cornerRadiusPx = r)
                if (pressed) {
                    val cr = CornerRadius(r, r)
                    drawRoundRect(color = pressTint.copy(alpha = 0.08f), cornerRadius = cr)
                }
                drawInsetRoundedBorder(
                    color = border.value,
                    widthPx = (if (focused) 1.8.dp else 1.dp).toPx(),
                    cornerRadiusPx = r,
                )
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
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
            style = MaterialTheme.typography.labelLarge,
            color = fg,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
