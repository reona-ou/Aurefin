package dev.aurefin.feature.player

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent

/**
 * Platform pointer-event hook for desktop-class pointer input (mouse hover / wheel).
 *
 * - Desktop (`desktopMain`): dispatches `PointerEventType.Move` / `PointerEventType.Scroll`
 *   through Compose Desktop's `Modifier.onPointerEvent`.
 * - Android (`androidMain`): no-op — touch screens emit neither hover moves nor wheel scrolls.
 */
expect fun Modifier.aurefinDesktopPointerEvents(
    onMove: ((PointerEvent) -> Unit)? = null,
    onScroll: ((PointerEvent) -> Unit)? = null,
    onEnter: ((PointerEvent) -> Unit)? = null,
    onExit: ((PointerEvent) -> Unit)? = null,
): Modifier

/**
 * Hides the desktop mouse cursor over this composable subtree while [hidden] is true
 * (e.g. during active video playback after the OSD auto-hides). No-op on Android.
 */
expect fun Modifier.aurefinHidePointerCursor(hidden: Boolean): Modifier
