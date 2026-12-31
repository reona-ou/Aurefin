package dev.aurefin.feature.player

import android.app.UiModeManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlin.math.roundToInt

@Composable
actual fun rememberOsdBatteryStatus(enabled: Boolean): OsdBatteryStatus? {
    val context = LocalContext.current
    val isTv = remember(context) {
        val uiModeManager = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        val mode = uiModeManager?.currentModeType
            ?: (context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK)
        mode == Configuration.UI_MODE_TYPE_TELEVISION
    }
    if (isTv) return null

    var battery by remember { mutableStateOf<OsdBatteryStatus?>(null) }

    DisposableEffect(context, enabled) {
        if (!enabled) {
            return@DisposableEffect onDispose {}
        }
        val appContext = context.applicationContext
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                parseAndroidBatteryIntent(intent)?.let { battery = it }
            }
        }
        val sticky = runCatching {
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        }.getOrNull()
        parseAndroidBatteryIntent(sticky)?.let { battery = it }

        onDispose {
            runCatching { appContext.unregisterReceiver(receiver) }
        }
    }

    return battery
}

private fun parseAndroidBatteryIntent(intent: Intent?): OsdBatteryStatus? {
    if (intent == null) return null
    val present = intent.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)
    if (!present) return null
    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
    if (level < 0 || scale <= 0) return null
    val percent = ((level * 100f) / scale.toFloat()).roundToInt().coerceIn(0, 100)
    val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
    val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
    val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
        status == BatteryManager.BATTERY_STATUS_FULL ||
        plugged != 0
    return OsdBatteryStatus(levelPercent = percent, isCharging = isCharging)
}
