package dev.aurefin.feature.player

import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent

/** Android actual: touch devices have no hover/wheel stream; keep the modifier chain unchanged. */
actual fun Modifier.aurefinDesktopPointerEvents(
    onMove: ((PointerEvent) -> Unit)?,
    onScroll: ((PointerEvent) -> Unit)?,
    onEnter: ((PointerEvent) -> Unit)?,
    onExit: ((PointerEvent) -> Unit)?,
): Modifier = this

actual fun Modifier.aurefinHidePointerCursor(hidden: Boolean): Modifier = this
