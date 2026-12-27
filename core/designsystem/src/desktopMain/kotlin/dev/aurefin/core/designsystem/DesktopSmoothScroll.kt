package dev.aurefin.core.designsystem

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.exp

/**
 * Smooth Windows desktop vertical wheel scrolling + automatic touch drag/fling in touch mode:
 * - Distinguishes precision touchpads (high-frequency fractional deltas -> direct responsive scroll)
 *   from discrete mouse wheels (velocity-accelerated frame-locked exponential curve).
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
actual fun Modifier.smoothDesktopVerticalScroll(
    state: ScrollableState,
    pixelsPerNotch: Float,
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
actual fun Modifier.smoothDesktopHorizontalScroll(
    state: ScrollableState,
    pixelsPerNotch: Float,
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
