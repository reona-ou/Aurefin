package dev.aurefin.core.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/**
 * High-contrast 10-foot TV focus treatment active only in [InputMode.DPAD]:
 * - Draws a crisp `3.dp` `primary` border in the draw phase (zero blur, zero heavy shadow).
 * - Scales smoothly to `1.04f` in `graphicsLayer` (60fps-safe on low-end Android TV boxes).
 */
fun Modifier.aurefinTvFocusable(
    shape: Shape = RoundedCornerShape(16.dp),
    focusedScale: Float = 1.04f,
): Modifier = composed {
    val inputMode = LocalInputMode.current
    if (!inputMode.isTv) {
        return@composed this
    }
    val primary = MaterialTheme.colorScheme.primary
    var focused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (focused) focusedScale else 1f,
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "tvFocusScale",
    )
    this
        .onFocusChanged { focused = it.isFocused || it.hasFocus }
        .focusable()
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .drawWithContent {
            drawContent()
            if (focused) {
                val strokePx = 3.dp.toPx()
                val outline = shape.createOutline(size, layoutDirection, this)
                drawOutline(
                    outline = outline,
                    color = primary,
                    style = Stroke(width = strokePx),
                )
            }
        }
}

/**
 * Resolves the effective [InputMode]: Android TV always forces [InputMode.DPAD].
 */
fun resolveEffectiveInputMode(
    isTvDevice: Boolean,
    preference: TouchModePreference,
    systemTabletMode: Boolean,
): InputMode = if (isTvDevice) InputMode.DPAD else preference.resolve(systemTabletMode)
