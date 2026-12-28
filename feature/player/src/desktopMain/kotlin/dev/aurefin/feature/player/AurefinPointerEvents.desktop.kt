package dev.aurefin.feature.player

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerHoverIcon
import java.awt.Cursor
import java.awt.Point
import java.awt.Toolkit
import java.awt.image.BufferedImage

internal val AurefinBlankAwtCursor: Cursor by lazy {
    val img = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
    Toolkit.getDefaultToolkit().createCustomCursor(img, Point(0, 0), "aurefin-blank-cursor")
}

private val AurefinBlankPointerIcon: PointerIcon by lazy {
    PointerIcon(AurefinBlankAwtCursor)
}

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

actual fun Modifier.aurefinHidePointerCursor(hidden: Boolean): Modifier =
    if (hidden) this.pointerHoverIcon(AurefinBlankPointerIcon, overrideDescendants = true) else this
