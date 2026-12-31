package dev.aurefin.core.player

import com.sun.jna.Native
import com.sun.jna.Structure
import com.sun.jna.win32.StdCallLibrary

data class WindowsBatterySnapshot(
    val levelPercent: Int,
    val isCharging: Boolean,
)

/**
 * Lightweight Windows battery query via `kernel32!GetSystemPowerStatus`.
 * Returns `null` on desktop PCs without a system battery or on non-Windows platforms.
 */
object WindowsBatteryProbe {
    private val isWindows: Boolean =
        System.getProperty("os.name").orEmpty().contains("Windows", ignoreCase = true)

    private val kernel32: Kernel32Power? by lazy {
        if (!isWindows) {
            null
        } else {
            runCatching { Native.load("kernel32", Kernel32Power::class.java) }.getOrNull()
        }
    }

    fun query(): WindowsBatterySnapshot? {
        val api = kernel32 ?: return null
        return runCatching {
            val status = SystemPowerStatus()
            if (!api.GetSystemPowerStatus(status)) return@runCatching null
            val batteryFlag = status.BatteryFlag.toInt() and 0xFF
            // 128 = No system battery; 255 = Unknown status
            if ((batteryFlag and 128) != 0 || batteryFlag == 255) return@runCatching null
            val percent = status.BatteryLifePercent.toInt() and 0xFF
            if (percent > 100) return@runCatching null
            val acOnline = (status.ACLineStatus.toInt() and 0xFF) == 1
            val chargingFlag = (batteryFlag and 8) != 0
            WindowsBatterySnapshot(
                levelPercent = percent,
                isCharging = acOnline || chargingFlag,
            )
        }.getOrNull()
    }

    private interface Kernel32Power : StdCallLibrary {
        fun GetSystemPowerStatus(result: SystemPowerStatus): Boolean
    }

    @Structure.FieldOrder(
        "ACLineStatus",
        "BatteryFlag",
        "BatteryLifePercent",
        "SystemStatusFlag",
        "BatteryLifeTime",
        "BatteryFullLifeTime",
    )
    class SystemPowerStatus : Structure() {
        @JvmField var ACLineStatus: Byte = 0
        @JvmField var BatteryFlag: Byte = 0
        @JvmField var BatteryLifePercent: Byte = 0
        @JvmField var SystemStatusFlag: Byte = 0
        @JvmField var BatteryLifeTime: Int = 0
        @JvmField var BatteryFullLifeTime: Int = 0
    }
}
