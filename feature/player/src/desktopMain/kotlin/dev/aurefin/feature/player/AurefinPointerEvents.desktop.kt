package dev.aurefin.feature.player

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent

@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.aurefinDesktopPointerEvents(
    onMove: ((PointerEvent) -> Unit)?,
    onScroll: ((PointerEvent) -> Unit)?,
): Modifier {
    var modifier = this
    if (onMove != null) {
        modifier = modifier.onPointerEvent(PointerEventType.Move) { event -> onMove(event) }
    }
    if (onScroll != null) {
        modifier = modifier.onPointerEvent(PointerEventType.Scroll) { event -> onScroll(event) }
    }
    return modifier
}
