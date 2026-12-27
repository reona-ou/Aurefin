package dev.aurefin.core.designsystem

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Android actual: `Lazy*` / scrollable containers already run native touch fling + edge effects;
 * desktop wheel-smoothing stays desktop-only so Android keeps platform inertia untouched.
 */
@Composable
actual fun Modifier.smoothDesktopVerticalScroll(
    state: ScrollableState,
    pixelsPerNotch: Float,
): Modifier = this

@Composable
actual fun Modifier.smoothDesktopHorizontalScroll(
    state: ScrollableState,
    pixelsPerNotch: Float,
): Modifier = this
