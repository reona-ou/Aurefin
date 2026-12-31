package dev.aurefin.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Immutable
data class OsdBatteryStatus(
    val levelPercent: Int,
    val isCharging: Boolean,
)

private val OSD_CLOCK_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

internal fun formatOsdClockTime(time: LocalTime = LocalTime.now()): String =
    time.format(OSD_CLOCK_FORMATTER)

/**
 * Tracks the current local wall-clock time (`HH:mm`), waking only on minute boundaries while
 * [enabled] is true so OSD display adds zero per-second recomposition overhead.
 */
@Composable
fun rememberOsdClockText(enabled: Boolean): String {
    var clockText by remember { mutableStateOf(formatOsdClockTime()) }
    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        while (true) {
            clockText = formatOsdClockTime()
            val nowMs = System.currentTimeMillis()
            val delayMs = (60_000L - (nowMs % 60_000L)).coerceIn(1_000L, 60_000L)
            delay(delayMs)
        }
    }
    return clockText
}

/**
 * Observes platform battery level and charging status while [enabled] is true.
 * Returns `null` when the device has no battery (e.g. desktop PC, Android TV) or when disabled.
 */
@Composable
expect fun rememberOsdBatteryStatus(enabled: Boolean): OsdBatteryStatus?
