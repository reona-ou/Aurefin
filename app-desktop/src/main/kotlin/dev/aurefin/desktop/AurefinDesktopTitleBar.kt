package dev.aurefin.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.designsystem.rememberMouseOnlyHoverState

internal const val DESKTOP_TITLE_BAR_HEIGHT_DP: Int = 34
internal const val DESKTOP_CAPTION_BUTTONS_WIDTH_DP: Int = 138 // 3 * 46dp

private val CloseHoverColor = Color(0xFFC42B1C)

/**
 * Sleek 34dp Fladder-style custom Windows caption bar paired with
 * [dev.aurefin.core.player.WindowsHwndHelper.applyFladderCustomFrame].
 * Matches the active Material theme surface on browsing screens and smoothly transitions to
 * pure black during video playback.
 */
@Composable
internal fun AurefinDesktopTitleBar(
    title: String,
    iconPainter: Painter,
    isMaximized: Boolean,
    isPlayerActive: Boolean,
    onMinimize: () -> Unit,
    onToggleMaximize: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val targetBg = if (isPlayerActive) Color.Black else MaterialTheme.colorScheme.surface
    val targetContent = if (isPlayerActive) {
        Color.White.copy(alpha = 0.86f)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.82f)
    }
    val targetContentHover = if (isPlayerActive) Color.White else MaterialTheme.colorScheme.onSurface
    val targetHoverBg = if (isPlayerActive) {
        Color.White.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    }
    val targetDivider = if (isPlayerActive) {
        Color.White.copy(alpha = 0.08f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
    }

    val backgroundColor by animateColorAsState(
        targetValue = targetBg,
        animationSpec = AurefinMotion.effectsSpring(),
        label = "titleBarBg",
    )
    val contentColor by animateColorAsState(
        targetValue = targetContent,
        animationSpec = AurefinMotion.effectsSpring(),
        label = "titleBarContent",
    )
    val dividerColor by animateColorAsState(
        targetValue = targetDivider,
        animationSpec = AurefinMotion.effectsSpring(),
        label = "titleBarDivider",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(DESKTOP_TITLE_BAR_HEIGHT_DP.dp)
            .background(backgroundColor),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(start = 12.dp),
            ) {
                Image(
                    painter = iconPainter,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = title,
                    color = contentColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .width(DESKTOP_CAPTION_BUTTONS_WIDTH_DP.dp)
                    .fillMaxHeight(),
            ) {
                val titleBarStrings = aurefinStrings()
                val minimizeLabel = when (titleBarStrings.close) {
                    "Close" -> "Minimize"
                    "閉じる" -> "最小化"
                    else -> "最小化"
                }
                val maximizeLabel = when (titleBarStrings.close) {
                    "Close" -> if (isMaximized) "Restore" else "Maximize"
                    "閉じる" -> if (isMaximized) "元に戻す" else "最大化"
                    else -> if (isMaximized) "还原" else "最大化"
                }
                DesktopCaptionButton(
                    contentDesc = minimizeLabel,
                    normalContentColor = contentColor,
                    hoverContentColor = targetContentHover,
                    hoverBgColor = targetHoverBg,
                    onClick = onMinimize,
                ) { tint ->
                    Canvas(modifier = Modifier.size(10.dp)) {
                        val y = size.height / 2f
                        drawLine(
                            color = tint,
                            start = Offset(0f, y),
                            end = Offset(size.width, y),
                            strokeWidth = 1.15.dp.toPx(),
                            cap = StrokeCap.Round,
                        )
                    }
                }

                DesktopCaptionButton(
                    contentDesc = maximizeLabel,
                    normalContentColor = contentColor,
                    hoverContentColor = targetContentHover,
                    hoverBgColor = targetHoverBg,
                    onClick = onToggleMaximize,
                ) { tint ->
                    AnimatedContent(
                        targetState = isMaximized,
                        transitionSpec = {
                            (fadeIn(AurefinMotion.slowedTween(120)) + scaleIn(initialScale = 0.80f, animationSpec = AurefinMotion.fastSpatialSpring()))
                                .togetherWith(fadeOut(AurefinMotion.slowedTween(90)) + scaleOut(targetScale = 0.80f, animationSpec = AurefinMotion.slowedTween(90)))
                        },
                        label = "maximizeRestoreIcon",
                    ) { maximized ->
                        Canvas(modifier = Modifier.size(10.dp)) {
                            val stroke = Stroke(width = 1.1.dp.toPx())
                            if (maximized) {
                                val boxSize = size.width * 0.78f
                                val offset = size.width - boxSize
                                drawLine(
                                    color = tint,
                                    start = Offset(offset, 0f),
                                    end = Offset(size.width, 0f),
                                    strokeWidth = 1.1.dp.toPx(),
                                )
                                drawLine(
                                    color = tint,
                                    start = Offset(size.width, 0f),
                                    end = Offset(size.width, boxSize),
                                    strokeWidth = 1.1.dp.toPx(),
                                )
                                drawRect(
                                    color = tint,
                                    topLeft = Offset(0f, offset),
                                    size = Size(boxSize, boxSize),
                                    style = stroke,
                                )
                            } else {
                                drawRect(
                                    color = tint,
                                    topLeft = Offset(0.5f, 0.5f),
                                    size = Size(size.width - 1f, size.height - 1f),
                                    style = stroke,
                                )
                            }
                        }
                    }
                }

                DesktopCaptionButton(
                    contentDesc = titleBarStrings.close,
                    normalContentColor = contentColor,
                    hoverContentColor = Color.White,
                    hoverBgColor = CloseHoverColor,
                    onClick = onClose,
                ) { tint ->
                    Canvas(modifier = Modifier.size(10.dp)) {
                        val sw = 1.2.dp.toPx()
                        drawLine(
                            color = tint,
                            start = Offset(0.5f, 0.5f),
                            end = Offset(size.width - 0.5f, size.height - 0.5f),
                            strokeWidth = sw,
                            cap = StrokeCap.Round,
                        )
                        drawLine(
                            color = tint,
                            start = Offset(size.width - 0.5f, 0.5f),
                            end = Offset(0.5f, size.height - 0.5f),
                            strokeWidth = sw,
                            cap = StrokeCap.Round,
                        )
                    }
                }
            }
        }

        Spacer(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(1.dp)
                .background(dividerColor),
        )
    }
}

@Composable
private fun DesktopCaptionButton(
    contentDesc: String,
    normalContentColor: Color,
    hoverContentColor: Color,
    hoverBgColor: Color,
    onClick: () -> Unit,
    icon: @Composable (tint: Color) -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val (hoveredState, hoverMod) = rememberMouseOnlyHoverState()
    val hovered = hoveredState.value
    val bg by animateColorAsState(
        targetValue = if (hovered) hoverBgColor else Color.Transparent,
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "captionBtnBg",
    )
    val tint by animateColorAsState(
        targetValue = if (hovered) hoverContentColor else normalContentColor,
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "captionBtnTint",
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .width(46.dp)
            .fillMaxHeight()
            .then(hoverMod)
            .background(bg)
            .semantics { contentDescription = contentDesc }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        icon(tint)
    }
}
