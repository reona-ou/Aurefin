package dev.aurefin.core.designsystem

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

/**
 * Snapshot-observable motion preferences. Only the accessibility "reduce motion" toggle is mutable;
 * tempo is fixed globally to Aurefin's 1.4x relaxed curve.
 */
/**
 * True while a parent container is undergoing a size/position transition (Navigation Rail resize or
 * base-tab crossfade). Suspends child grid item placement/fade animations and card hover-scale feedback
 * so cards stay glued to layout without rubber-banding springs or hover-churn flicker.
 */
val LocalItemTransitionSuspended: ProvidableCompositionLocal<Boolean> = compositionLocalOf { false }

object AurefinMotionRuntime {
    var reduceMotion by mutableStateOf(false)
        private set

    /** Bumped on preference changes so coroutine-based LaunchedEffect animateTo calls adopt new specs. */
    var revision by mutableIntStateOf(0)
        private set

    fun updateReduceMotion(value: Boolean) {
        if (reduceMotion == value) return
        reduceMotion = value
        revision++
    }
}

/**
 * M3 Expressive dual-channel motion system (Spatial + Effects) with a single fixed tempo
 * (1.4x duration, 0.5x stiffness — ~1.41x physical spring period with original damping character).
 */
object AurefinMotion {
    const val TWEEN_DURATION_SCALE = 1.4f
    const val SPRING_STIFFNESS_SCALE = 0.5f
    const val DEFAULT_DURATION_SCALE = TWEEN_DURATION_SCALE
    const val REDUCED_MOTION_FADE_CAP_MS = 180

    /** Centralized M3 Expressive emphasized easing curves. */
    object Curves {
        val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
        val EmphasizedAccelerate = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)
        val TabSwitch = CubicBezierEasing(0.22f, 0.92f, 0.36f, 1.0f)
        val DetailExit = CubicBezierEasing(0.4f, 0.0f, 1.0f, 1.0f)
        val DetailEnter = EmphasizedDecelerate
        /** Exact time-symmetric ease-in-out (satisfies E(1-x) == 1 - E(x)). */
        val SymmetricEaseInOut = CubicBezierEasing(0.42f, 0.0f, 0.58f, 1.0f)
    }

    fun slowDurationMillis(durationMillis: Int): Int =
        durationMillisFor(durationMillis, scale = TWEEN_DURATION_SCALE, reducedMotion = AurefinMotionRuntime.reduceMotion)

    /** Pure helper for deterministic tests and non-composable callers. */
    fun durationMillisFor(durationMillis: Int, scale: Float, reducedMotion: Boolean): Int {
        val raw = (durationMillis * scale).roundToInt().coerceAtLeast(1)
        return if (reducedMotion) raw.coerceAtMost(REDUCED_MOTION_FADE_CAP_MS) else raw
    }

    /** Creates a [tween] spec whose duration uses the fixed 1.4x tempo (capped under reduced motion). */
    fun <T> slowedTween(
        durationMillis: Int,
        easing: Easing = FastOutSlowInEasing,
    ): FiniteAnimationSpec<T> = tween(
        durationMillis = slowDurationMillis(durationMillis),
        easing = easing,
    )

    @Suppress("UNCHECKED_CAST")
    fun <T> slowedSpec(spec: FiniteAnimationSpec<T>): FiniteAnimationSpec<T> = when (spec) {
        is SpringSpec<*> -> spring(
            dampingRatio = if (AurefinMotionRuntime.reduceMotion) 1f else spec.dampingRatio,
            stiffness = spec.stiffness * SPRING_STIFFNESS_SCALE,
            visibilityThreshold = spec.visibilityThreshold as T?,
        )
        is TweenSpec<*> -> tween(
            durationMillis = slowDurationMillis(spec.durationMillis),
            delayMillis = spec.delay,
            easing = spec.easing,
        )
        else -> spec
    }

    private fun spatialSpec(baseStiffness: Float, dampingRatio: Float): SpringSpec<Any?> = spring<Any?>(
        dampingRatio = if (AurefinMotionRuntime.reduceMotion) 1f else dampingRatio,
        stiffness = if (AurefinMotionRuntime.reduceMotion) 700f else baseStiffness * SPRING_STIFFNESS_SCALE,
    )

    private fun effectsSpec(baseStiffness: Float): SpringSpec<Any?> = spring<Any?>(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = baseStiffness * SPRING_STIFFNESS_SCALE,
    )

    @Suppress("UNCHECKED_CAST")
    fun <T> fastSpatialSpring(): FiniteAnimationSpec<T> = spatialSpec(820f, 0.62f) as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    fun <T> defaultSpatialSpring(): FiniteAnimationSpec<T> = spatialSpec(440f, 0.76f) as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    fun <T> slowSpatialSpring(): FiniteAnimationSpec<T> = spatialSpec(240f, 0.85f) as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    fun <T> spatialSpring(): FiniteAnimationSpec<T> = defaultSpatialSpring()

    /** Critically-damped smooth layout placement spring (glides to new grid positions with zero overshoot). */
    fun spatialPlacementSpring(): FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = 1f,
        stiffness = 560f * SPRING_STIFFNESS_SCALE,
    )

    /** Critically-damped pointer-tracking spring (zero horizontal overshoot behind fast mouse moves). */
    @Suppress("UNCHECKED_CAST")
    fun <T> pointerTrackingSpring(): FiniteAnimationSpec<T> = spring<Any?>(
        dampingRatio = 1f,
        stiffness = 1200f * SPRING_STIFFNESS_SCALE,
    ) as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    fun <T> fastEffectsSpring(): FiniteAnimationSpec<T> = effectsSpec(900f) as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    fun <T> effectsSpring(): FiniteAnimationSpec<T> = effectsSpec(560f) as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    fun <T> slowEffectsSpring(): FiniteAnimationSpec<T> = effectsSpec(420f) as FiniteAnimationSpec<T>

    @Suppress("UNCHECKED_CAST")
    fun <T> railExpandSpring(): FiniteAnimationSpec<T> = spatialSpec(240f, 0.90f) as FiniteAnimationSpec<T>

    /**
     * Single shared spec for Detail enter AND exit: SymmetricEaseInOut satisfies E(1-x) = 1 - E(x),
     * so animating progress 0->1 on enter and 1->0 on close produces an exact time-reversed trajectory.
     */
    fun detailSharedSpec(): FiniteAnimationSpec<Float> = slowedTween(
        durationMillis = 210,
        easing = Curves.SymmetricEaseInOut,
    )

    fun detailEnterSpec(): FiniteAnimationSpec<Float> = detailSharedSpec()

    fun detailExitSpec(): FiniteAnimationSpec<Float> = detailSharedSpec()

    /** Horizontal step flow (Login steps / Hero Banner carousel / Player drawer tabs). */
    fun horizontalStepTransition(forward: Boolean): ContentTransform {
        if (AurefinMotionRuntime.reduceMotion) return immersiveFadeTransition()
        val enterSign = if (forward) 1 else -1
        return (fadeIn(slowedTween(180, easing = FastOutSlowInEasing)) +
            slideInHorizontally(
                initialOffsetX = { enterSign * (it / 16) },
                animationSpec = defaultSpatialSpring(),
            ))
            .togetherWith(
                fadeOut(slowedTween(110)) +
                    slideOutHorizontally(
                        targetOffsetX = { -enterSign * (it / 24) },
                        animationSpec = slowedTween(120),
                    ),
            )
    }

    /** Pure fade crossfade for root shell switches and reduced-motion step transitions. */
    fun immersiveFadeTransition(): ContentTransform =
        fadeIn(slowedTween(180, easing = FastOutSlowInEasing))
            .togetherWith(fadeOut(slowedTween(130)))

    @Volatile
    private var channelCache: Pair<Boolean, MotionChannelSpecs>? = null

    internal fun channelSpecs(): MotionChannelSpecs {
        val reduce = AurefinMotionRuntime.reduceMotion // snapshot read so callers recompose when toggled
        channelCache?.let { if (it.first == reduce) return it.second }
        val fresh = MotionChannelSpecs(
            fastSpatial = spatialSpec(820f, 0.62f),
            defaultSpatial = spatialSpec(440f, 0.76f),
            slowSpatial = spatialSpec(240f, 0.85f),
            fastEffects = effectsSpec(900f),
            defaultEffects = effectsSpec(560f),
            slowEffects = effectsSpec(420f),
        )
        channelCache = Pair(reduce, fresh)
        return fresh
    }
}

internal data class MotionChannelSpecs(
    val fastSpatial: SpringSpec<Any?>,
    val defaultSpatial: SpringSpec<Any?>,
    val slowSpatial: SpringSpec<Any?>,
    val fastEffects: SpringSpec<Any?>,
    val defaultEffects: SpringSpec<Any?>,
    val slowEffects: SpringSpec<Any?>,
)

/** Desktop pointer hand affordance for interactive surfaces. */
fun Modifier.expressivePointerHand(enabled: Boolean = true): Modifier =
    if (enabled) this.pointerHoverIcon(PointerIcon.Hand) else this

/**
 * Deferred graphicsLayer-only scale modifier: reads the animated State<Float> inside the
 * graphicsLayer lambda so hovering/pressing NEVER triggers recomposition of the card subtree.
 */
@Composable
fun Modifier.expressiveInteractiveScale(
    hovered: Boolean,
    pressed: Boolean,
    focused: Boolean = false,
    hoverScale: Float = 1.032f,
    pressScale: Float = 0.964f,
): Modifier {
    val reduceMotion = AurefinMotionRuntime.reduceMotion
    val suspendEffects = LocalItemTransitionSuspended.current
    val targetScale = if (reduceMotion || suspendEffects) {
        1f
    } else {
        when {
            pressed -> pressScale
            hovered || focused -> hoverScale
            else -> 1f
        }
    }
    val scaleState = animateFloatAsState(
        targetValue = targetScale,
        animationSpec = if (pressed) AurefinMotion.fastSpatialSpring() else AurefinMotion.defaultSpatialSpring(),
        label = "expressiveScale",
    )
    return this.graphicsLayer {
        val s = scaleState.value
        if (s != 1f) {
            scaleX = s
            scaleY = s
        }
    }
}

/**
 * Draws a rounded tonal fill from a corner State read strictly inside the draw phase.
 * Callers must NOT wrap this in a fixed-radius clipping Surface: dynamic spring overshoot would be squared off.
 */
fun DrawScope.drawRoundedFill(color: Color, cornerRadiusPx: Float) {
    val r = cornerRadiusPx.coerceIn(0f, size.minDimension / 2f)
    drawRoundRect(color = color, cornerRadius = CornerRadius(r, r))
}

/**
 * Draws a rounded border completely INSIDE the layout bounds (inset by half stroke width) with matching
 * inner corner geometry. Never bleeds half a stroke outside the layer bounds, so parent/layer clipping
 * or press scale-down can never cut off the ring's edges or corners.
 */
fun DrawScope.drawInsetRoundedBorder(
    color: Color,
    widthPx: Float,
    cornerRadiusPx: Float,
) {
    val half = widthPx / 2f
    if (widthPx <= 0f || size.minDimension <= widthPx) return
    val innerR = (cornerRadiusPx - half).coerceIn(0f, (size.minDimension - widthPx) / 2f)
    drawRoundRect(
        color = color,
        topLeft = Offset(half, half),
        size = Size(size.width - widthPx, size.height - widthPx),
        cornerRadius = CornerRadius(innerR, innerR),
        style = Stroke(width = widthPx),
    )
}

object NavRailMotionMath {
    fun interpolateWidthPx(collapsedPx: Float, expandedPx: Float, progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return collapsedPx + (expandedPx - collapsedPx) * p
    }

    fun contentAlpha(progress: Float, revealStart: Float = 0.24f): Float {
        val p = progress.coerceIn(0f, 1f)
        val span = (1f - revealStart).coerceAtLeast(0.01f)
        return ((p - revealStart) / span).coerceIn(0f, 1f)
    }

    fun contentTranslationXPx(alpha: Float, maxShiftPx: Float): Float =
        (1f - alpha.coerceIn(0f, 1f)) * (-maxShiftPx)
}

/** Staggered crossfade frame for zero-veil M3 Expressive Fade-Through tab transitions. */
@Immutable
data class TabCrossfadeFrame(
    val outgoingAlpha: Float,
    val incomingAlpha: Float,
    val outgoingOffsetFraction: Float,
    val incomingOffsetFraction: Float,
)

object PageTransitionMath {
    private fun smoothstep(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }

    /**
     * M3 Expressive vertical slide transition for right-hand content on sidebar tab switches:
     * - direction >= 1 (moving DOWN the rail, e.g. Home -> Library): whole scene slides UP
     *   (new page slides up from +slidePx below to 0, outgoing slides up toward -0.7*slidePx).
     * - direction < 0 (moving UP the rail, e.g. Library -> Home): whole scene slides DOWN
     *   (new page slides down from -slidePx above to 0, outgoing slides down toward +0.7*slidePx).
     * Alpha uses complementary curves (inAlpha = p, outAlpha = 1 - p) so alpha sums stay balanced and
     * outgoing reaches exact 0 while incoming reaches exact 1 at p = 1 (zero end-of-transition pop).
     * [progress] is already eased by the caller's tween. Offset values are fractions of tabSlidePx.
     */
    fun tabCrossfadeFrame(progress: Float, direction: Int = 1, reduceMotion: Boolean = false): TabCrossfadeFrame {
        val p = progress.coerceIn(0f, 1f)
        val dir = if (direction >= 0) 1f else -1f
        val inAlpha = p
        val outAlpha = 1f - p
        val outOffset = if (reduceMotion) 0f else -dir * 0.7f * p
        val inOffset = if (reduceMotion) 0f else dir * (1f - p)
        return TabCrossfadeFrame(
            outgoingAlpha = outAlpha,
            incomingAlpha = inAlpha,
            outgoingOffsetFraction = outOffset,
            incomingOffsetFraction = inOffset,
        )
    }

    fun detailScrimAlpha(progress: Float, maxAlpha: Float = 0.30f): Float {
        val p = progress.coerceIn(0f, 1f)
        return if (p <= 0.002f) 0f else p * maxAlpha
    }

    /**
     * Unified Detail enter/exit mapping (exact time-reversal pair):
     * Both directions share alpha = progress and translationY = lift * (1 - progress); paired with
     * [AurefinMotion.detailSharedSpec] (FastOutSlowInEasing), close is the exact reverse of open.
     * Scale is never applied so text stays razor-sharp.
     */
    fun detailTransitionFrame(
        progress: Float,
        defaultLiftPx: Float = 22f,
        reduceMotion: Boolean = false,
    ): DetailTransitionFrame {
        val p = progress.coerceIn(0f, 1f)
        return DetailTransitionFrame(
            alpha = p,
            translationYPx = if (reduceMotion) 0f else defaultLiftPx * (1f - p),
        )
    }
}

@Immutable
data class DetailTransitionFrame(
    val alpha: Float,
    val translationYPx: Float,
)
