package dev.aurefin.core.designsystem

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Aurefin finalized brand emblem (AB-1 Soft Prism Moon Jellyfish):
 * Minimalist monoline stroke in Aurelia Blue-Aqua gradient (#38BDF8 -> #5B7CFA -> #9B6BFF),
 * matching assets/aurefin-logo.svg with zero heavy fills or blur overhead.
 */
@Composable
fun AurefinJellyfishLogo(
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    showBackdrop: Boolean = false,
    animatePulse: Boolean = false,
    strokeWidthRatio: Float = 2.6f,
) {
    val shouldAnimatePulse = animatePulse && !AurefinMotionRuntime.reduceMotion && !LocalInputMode.current.isTouchLike
    val pulseModifier = if (shouldAnimatePulse) {
        val transition = rememberInfiniteTransition(label = "jellyfishPulse")
        val breath by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = AurefinMotion.slowDurationMillis(2800),
                    easing = FastOutSlowInEasing,
                ),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "jellyfishBreath",
        )
        Modifier.graphicsLayer {
            val scale = 0.985f + breath * 0.03f
            scaleX = scale
            scaleY = scale
            translationY = -breath * 2.5f
        }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .size(size)
            .then(pulseModifier),
    ) {
        drawAurefinMonolineJellyfish(
            showBackdrop = showBackdrop,
            strokeWidthUnits = strokeWidthRatio,
        )
    }
}

/**
 * Painter adapter for Desktop Window taskbar/titlebar icon rendering using transparent-background
 * SVG monoline vector paths matching assets/aurefin-logo.svg.
 */
fun createAurefinWindowIconPainter(): Painter = object : Painter() {
    override val intrinsicSize: Size = Size(256f, 256f)

    override fun DrawScope.onDraw() {
        drawAurefinMonolineJellyfish(
            showBackdrop = false,
            strokeWidthUnits = 3.2f,
        )
    }
}

private fun DrawScope.drawAurefinMonolineJellyfish(
    showBackdrop: Boolean,
    strokeWidthUnits: Float,
) {
    val w = size.width
    val h = size.height
    val base = minOf(w, h)
    val pad = if (showBackdrop) base * 0.10f else 0f
    val drawSize = base - pad * 2f
    val s = drawSize / 64f
    val ox = (w - drawSize) / 2f
    val oy = (h - drawSize) / 2f

    if (showBackdrop) {
        val tilePad = base * 0.04f
        val tileSize = base - tilePad * 2f
        val corner = tileSize * 0.24f
        drawRoundRect(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF141933), Color(0xFF0C1022)),
                start = Offset(tilePad, tilePad),
                end = Offset(tilePad + tileSize, tilePad + tileSize),
            ),
            topLeft = Offset(tilePad, tilePad),
            size = Size(tileSize, tileSize),
            cornerRadius = CornerRadius(corner, corner),
        )
        drawRoundRect(
            color = Color(0xFF5B7CFA).copy(alpha = 0.28f),
            topLeft = Offset(tilePad, tilePad),
            size = Size(tileSize, tileSize),
            cornerRadius = CornerRadius(corner, corner),
            style = Stroke(width = (base * 0.018f).coerceAtLeast(1f)),
        )
    }

    val strokeBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFF38BDF8), // Aurelia Aqua
            Color(0xFF5B7CFA), // Aurelia Blue
            Color(0xFF9B6BFF), // Aura Violet
        ),
        start = Offset(ox + 10f * s, oy + 8f * s),
        end = Offset(ox + 54f * s, oy + 56f * s),
    )
    val stroke = Stroke(
        width = (strokeWidthUnits * s).coerceAtLeast(1.6f),
        cap = StrokeCap.Round,
        join = StrokeJoin.Round,
    )

    // Soft Jellyfin Prism Bell + Moon Jellyfish Scalloped Skirt (AB-1)
    val bellPath = Path().apply {
        moveTo(ox + 32f * s, oy + 8.5f * s)
        cubicTo(ox + 23f * s, oy + 8.5f * s, ox + 12.2f * s, oy + 21f * s, ox + 11.8f * s, oy + 31.2f * s)
        cubicTo(ox + 11.6f * s, oy + 35f * s, ox + 15.5f * s, oy + 36.8f * s, ox + 19.8f * s, oy + 35.4f * s)
        cubicTo(ox + 23.8f * s, oy + 34.1f * s, ox + 28f * s, oy + 36.4f * s, ox + 32f * s, oy + 36.4f * s)
        cubicTo(ox + 36f * s, oy + 36.4f * s, ox + 40.2f * s, oy + 34.1f * s, ox + 44.2f * s, oy + 35.4f * s)
        cubicTo(ox + 48.5f * s, oy + 36.8f * s, ox + 52.4f * s, oy + 35f * s, ox + 52.2f * s, oy + 31.2f * s)
        cubicTo(ox + 51.8f * s, oy + 21f * s, ox + 41f * s, oy + 8.5f * s, ox + 32f * s, oy + 8.5f * s)
        close()
    }
    drawPath(bellPath, brush = strokeBrush, style = stroke)

    // Rounded Play Triangle Core
    val playPath = Path().apply {
        moveTo(ox + 28.6f * s, oy + 20.6f * s)
        cubicTo(ox + 28.6f * s, oy + 19.4f * s, ox + 29.9f * s, oy + 18.7f * s, ox + 31f * s, oy + 19.3f * s)
        lineTo(ox + 37.6f * s, oy + 23.1f * s)
        cubicTo(ox + 38.7f * s, oy + 23.7f * s, ox + 38.7f * s, oy + 25.3f * s, ox + 37.6f * s, oy + 25.9f * s)
        lineTo(ox + 31f * s, oy + 29.7f * s)
        cubicTo(ox + 29.9f * s, oy + 30.3f * s, ox + 28.6f * s, oy + 29.6f * s, ox + 28.6f * s, oy + 28.4f * s)
        close()
    }
    drawPath(playPath, brush = strokeBrush, style = stroke)

    // Three Flowing Tentacles
    val leftTentacle = Path().apply {
        moveTo(ox + 22.2f * s, oy + 37.2f * s)
        cubicTo(ox + 20.6f * s, oy + 42.6f * s, ox + 24f * s, oy + 47.4f * s, ox + 21.6f * s, oy + 53.2f * s)
    }
    val centerTentacle = Path().apply {
        moveTo(ox + 32f * s, oy + 37.2f * s)
        cubicTo(ox + 30.6f * s, oy + 43.4f * s, ox + 33.4f * s, oy + 48.6f * s, ox + 32f * s, oy + 55.4f * s)
    }
    val rightTentacle = Path().apply {
        moveTo(ox + 41.8f * s, oy + 37.2f * s)
        cubicTo(ox + 43.4f * s, oy + 42.6f * s, ox + 40f * s, oy + 47.4f * s, ox + 42.4f * s, oy + 53.2f * s)
    }
    drawPath(leftTentacle, brush = strokeBrush, style = stroke)
    drawPath(centerTentacle, brush = strokeBrush, style = stroke)
    drawPath(rightTentacle, brush = strokeBrush, style = stroke)
}
