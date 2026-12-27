package dev.aurefin.core.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot

/**
 * Active UI interaction modality (Desktop mouse/keyboard vs Tablet touch).
 */
enum class InputMode {
    MOUSE,
    TOUCH,
    PEN,
    DPAD,
    ;

    val isTouchLike: Boolean
        get() = this == TOUCH || this == PEN

    val isTv: Boolean
        get() = this == DPAD
}

/**
 * Persistent user preference for Tablet Mode (aligned with AppearanceMode):
 * - SYSTEM: automatically follows Windows 11 Tablet / Slate posture (keyboard detached/folded)
 * - ON: always enable Tablet Mode
 * - OFF: always use Desktop mouse/keyboard mode
 */
enum class TouchModePreference(
    val storageValue: String,
    val label: String,
) {
    SYSTEM("system", "跟随系统"),
    ON("on", "开启"),
    OFF("off", "关闭"),
    ;

    fun resolve(systemTabletMode: Boolean): InputMode = when (this) {
        SYSTEM -> if (systemTabletMode) InputMode.TOUCH else InputMode.MOUSE
        ON -> InputMode.TOUCH
        OFF -> InputMode.MOUSE
    }

    companion object {
        fun fromStorage(raw: String?): TouchModePreference = when (raw) {
            "system", "auto" -> SYSTEM
            "on", "always_on" -> ON
            "off", "always_off" -> OFF
            else -> SYSTEM
        }
    }
}

/**
 * Current effective [InputMode] for the active Composition tree.
 * Provided at both the main [AurefinApp] window and the independent [TransparentOsdOverlayWindow].
 */
val LocalInputMode: ProvidableCompositionLocal<InputMode> = compositionLocalOf { InputMode.MOUSE }

/**
 * Platform callback to invoke the OS touch keyboard (Windows TabTip) when an editable field gains
 * focus in tablet mode. No-op by default in unit tests or non-Windows platforms.
 */
val LocalTouchKeyboardRequester: ProvidableCompositionLocal<() -> Unit> = compositionLocalOf { {} }

/**
 * Requests the Windows touch keyboard when this text field receives focus while in tablet mode.
 */
fun Modifier.requestTouchKeyboardOnFocus(): Modifier = composed {
    val inputMode = LocalInputMode.current
    val requestKeyboard = LocalTouchKeyboardRequester.current
    val wasFocused = remember { booleanArrayOf(false) }
    DisposableEffect(Unit) {
        onDispose {
            if (wasFocused[0]) {
                wasFocused[0] = false
                AurefinTextInputFocus.release()
            }
        }
    }
    this.onFocusChanged { focusState ->
        if (focusState.isFocused != wasFocused[0]) {
            wasFocused[0] = focusState.isFocused
            if (focusState.isFocused) {
                AurefinTextInputFocus.acquire()
            } else {
                AurefinTextInputFocus.release()
            }
        }
        if (focusState.isFocused && inputMode.isTouchLike) {
            requestKeyboard()
        }
    }
}

@Composable
fun isTouchInputMode(): Boolean = LocalInputMode.current.isTouchLike

/**
 * Tracks hover state strictly for genuine mouse/trackpad movement while ignoring synthetic
 * `Enter -> Press -> Release` cursor teleports emitted by Windows touchscreens:
 * - If an unpressed `Move` travels >= 2px after `Enter`, activates hover immediately (0ms).
 * - Otherwise waits 45ms after `Enter`: if a `Press` arrives within 45ms (Windows touch tap
 *   emits Enter+Press within 0-15ms), cancels hover so touch taps never trigger or stick hover.
 * - If no `Press` arrives within 45ms (stationary mouse hover / scroll-under-cursor), activates hover.
 */
fun Modifier.mouseOnlyHover(
    onHoverChanged: (Boolean) -> Unit,
): Modifier = this.pointerInput(onHoverChanged) {
    coroutineScope {
        awaitPointerEventScope {
            var entered = false
            var hovered = false
            var entryPos = Offset.Zero
            var pendingHoverJob: Job? = null

            fun activateHover() {
                pendingHoverJob?.cancel()
                pendingHoverJob = null
                if (!hovered) {
                    hovered = true
                    onHoverChanged(true)
                }
            }

            fun cancelPendingAndClear(clearActive: Boolean) {
                pendingHoverJob?.cancel()
                pendingHoverJob = null
                if (clearActive && hovered) {
                    hovered = false
                    onHoverChanged(false)
                }
            }

            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Main)
                val change = event.changes.firstOrNull()
                when (event.type) {
                    PointerEventType.Enter -> {
                        entered = true
                        entryPos = change?.position ?: Offset.Zero
                        if (!hovered) {
                            pendingHoverJob?.cancel()
                            pendingHoverJob = launch {
                                delay(45L)
                                if (entered && !hovered) {
                                    activateHover()
                                }
                            }
                        }
                    }
                    PointerEventType.Move -> {
                        val pos = change?.position ?: continue
                        val anyPressed = event.changes.any { it.pressed }
                        if (!anyPressed && entered && !hovered) {
                            if (hypot((pos.x - entryPos.x).toDouble(), (pos.y - entryPos.y).toDouble()) >= 2.0) {
                                activateHover()
                            }
                        }
                    }
                    PointerEventType.Press -> {
                        if (!hovered) {
                            entered = false
                            cancelPendingAndClear(clearActive = false)
                        }
                    }
                    PointerEventType.Release -> {
                        if (!hovered) {
                            entered = false
                            cancelPendingAndClear(clearActive = false)
                        }
                    }
                    PointerEventType.Exit -> {
                        entered = false
                        cancelPendingAndClear(clearActive = true)
                    }
                }
            }
        }
    }
}

@Composable
fun rememberMouseOnlyHoverState(): Pair<State<Boolean>, Modifier> {
    val state = remember { mutableStateOf(false) }
    val mod = remember {
        Modifier.mouseOnlyHover { state.value = it }
    }
    return state to mod
}
