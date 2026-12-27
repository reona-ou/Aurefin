package dev.aurefin.core.designsystem

import java.util.concurrent.atomic.AtomicInteger

/**
 * Tracks how many text inputs currently hold focus so window-level keyboard shortcuts
 * (e.g. desktop `/` jumping to global search) never hijack characters while typing.
 *
 * Focus is wired through [requestTouchKeyboardOnFocus], which every Aurefin text field uses.
 */
object AurefinTextInputFocus {
    private val focusedInputs = AtomicInteger(0)

    fun acquire() {
        focusedInputs.incrementAndGet()
    }

    fun release() {
        focusedInputs.updateAndGet { current -> (current - 1).coerceAtLeast(0) }
    }

    fun isAnyFocused(): Boolean = focusedInputs.get() > 0

    internal fun resetForTest() {
        focusedInputs.set(0)
    }
}
