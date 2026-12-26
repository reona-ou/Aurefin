package dev.aurefin.core.player

import com.sun.jna.platform.win32.Advapi32Util
import com.sun.jna.platform.win32.User32
import com.sun.jna.platform.win32.WinReg
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Pure evaluator for Windows 10/11 Tablet / Slate posture signals:
 * - `SM_CONVERTIBLESLATEMODE (0x2003) == 0`: detachable/convertible device is currently in Slate
 *   (tablet) posture (keyboard detached or folded back) — standard Windows 11 tablet mode signal.
 * - `registryTabletMode == 1`: legacy Windows 10 explicit TabletMode toggle fallback.
 */
object WindowsTabletPostureEvaluator {
    fun isTabletPosture(
        convertibleSlateModeMetric: Int,
        registryTabletMode: Int? = null,
    ): Boolean {
        if (convertibleSlateModeMetric == 0) return true
        return registryTabletMode == 1
    }
}

/**
 * Lightweight, zero-hook Windows 11 Tablet Mode observer (pure JNA, x64 & ARM64 compatible).
 * Polls `User32.GetSystemMetrics(SM_CONVERTIBLESLATEMODE)` on a background daemon thread so
 * attaching/detaching the keyboard cover switches Aurefin between Desktop and Tablet mode
 * automatically with zero WndProc subclassing risk and zero EDT overhead.
 */
object WindowsTabletModeObserver {
    private val isWindows: Boolean = System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)

    private const val SM_CONVERTIBLESLATEMODE = 0x2003
    private const val REG_IMMERSIVE_SHELL = "SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\ImmersiveShell"

    private val started = AtomicBoolean(false)
    private val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "Aurefin-TabletMode").apply { isDaemon = true }
    }
    private var pollTask: ScheduledFuture<*>? = null

    private val _isSystemTabletMode = MutableStateFlow(queryNow())
    val isSystemTabletMode: StateFlow<Boolean> = _isSystemTabletMode.asStateFlow()

    fun startMonitoring() {
        if (!isWindows || !started.compareAndSet(false, true)) return
        pollTask = scheduler.scheduleWithFixedDelay(
            {
                val next = queryNow()
                if (_isSystemTabletMode.value != next) {
                    _isSystemTabletMode.value = next
                }
            },
            1_200L,
            1_200L,
            TimeUnit.MILLISECONDS,
        )
    }

    fun queryNow(): Boolean {
        if (!isWindows) return false
        return runCatching {
            val slateMetric = User32.INSTANCE.GetSystemMetrics(SM_CONVERTIBLESLATEMODE)
            val regTablet = runCatching {
                if (Advapi32Util.registryValueExists(WinReg.HKEY_CURRENT_USER, REG_IMMERSIVE_SHELL, "TabletMode")) {
                    Advapi32Util.registryGetIntValue(WinReg.HKEY_CURRENT_USER, REG_IMMERSIVE_SHELL, "TabletMode")
                } else {
                    null
                }
            }.getOrNull()
            WindowsTabletPostureEvaluator.isTabletPosture(
                convertibleSlateModeMetric = slateMetric,
                registryTabletMode = regTablet,
            )
        }.getOrDefault(false)
    }
}
