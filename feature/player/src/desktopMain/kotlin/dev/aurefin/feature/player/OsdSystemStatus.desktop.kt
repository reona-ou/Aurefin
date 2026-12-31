package dev.aurefin.feature.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.aurefin.core.player.WindowsBatteryProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
actual fun rememberOsdBatteryStatus(enabled: Boolean): OsdBatteryStatus? {
    var battery by remember { mutableStateOf<OsdBatteryStatus?>(null) }

    LaunchedEffect(enabled) {
        if (!enabled) return@LaunchedEffect
        while (true) {
            battery = withContext(Dispatchers.IO) {
                WindowsBatteryProbe.query()?.let { snap ->
                    OsdBatteryStatus(
                        levelPercent = snap.levelPercent,
                        isCharging = snap.isCharging,
                    )
                }
            }
            delay(30_000L)
        }
    }

    return battery
}
