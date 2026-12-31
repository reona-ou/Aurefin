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
 * - `registryTabletMode == 1`: explicit Tablet Mode (Win10 manual toggle / Win11 forced tablet).
 * - `registryTabletMode == 0`: explicit Desktop Mode — must NOT be overridden by posture metrics.
 * - `registryTabletMode == 2` or absent: Windows auto / undecided mode; fall back to
 *   `SM_CONVERTIBLESLATEMODE (0x2003) == 0` (slate posture) ONLY for touch-capable devices.
 *
 * Note: Windows documents that systems without a hardware convertible-slate implementation
 * (e.g. ordinary desktops / non-touch PCs) always return 0 from `SM_CONVERTIBLESLATEMODE`.
 * Treating that 0 as "tablet posture" is therefore a false positive, so a real touch digitizer
 * (`SM_DIGITIZER` integrated/external touch bit) is required for the posture fallback.
 */
object WindowsTabletPostureEvaluator {
    fun isTabletPosture(
        convertibleSlateModeMetric: Int,
        registryTabletMode: Int? = null,
        hasTouchDigitizer: Boolean = false,
    ): Boolean {
        if (registryTabletMode == 1) return true
        if (registryTabletMode == 0) return false
        return hasTouchDigitizer && convertibleSlateModeMetric == 0
    }
}

/**
 * Lightweight, zero-hook Windows 11 Tablet Mode observer (pure JNA, x64 & ARM64 compatible).
 * Polls the Windows TabletMode registry state, touch digitizer capability and
 * `SM_CONVERTIBLESLATEMODE` on a background daemon thread so attaching/detaching the keyboard
 * cover switches Aurefin between Desktop and Tablet mode automatically with zero WndProc
 * subclassing risk and zero EDT overhead.
 */
object WindowsTabletModeObserver {
    private val isWindows: Boolean = System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)

    private const val SM_CONVERTIBLESLATEMODE = 0x2003
    private const val SM_DIGITIZER = 0x5E
    private const val NID_INTEGRATED_TOUCH = 0x01
    private const val NID_EXTERNAL_TOUCH = 0x02
    private const val REG_IMMERSIVE_SHELL = "SOFTWARE\\Microsoft\\Windows\\CurrentVersion\\ImmersiveShell"

    private val started = AtomicBoolean(false)
    private val scheduler = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "Aurefin-TabletMode").apply { isDaemon = true }
    }
    private var pollTask: ScheduledFuture<*>? = null

    // Start with false so accessing `isSystemTabletMode` during Frame 0 composition never blocks
    // EDT on JNA (`jnidispatch.dll`) extraction, Win32 User32 binding, or registry reads.
    // `startMonitoring()` performs the first query immediately on the background daemon thread.
    private val _isSystemTabletMode = MutableStateFlow(false)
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
            0L,
            1_200L,
            TimeUnit.MILLISECONDS,
        )
    }

    fun stopMonitoring() {
        if (!started.compareAndSet(true, false)) return
        runCatching { pollTask?.cancel(false) }
        pollTask = null
    }

    fun queryNow(): Boolean {
        if (!isWindows) return false
        return runCatching {
            val slateMetric = User32.INSTANCE.GetSystemMetrics(SM_CONVERTIBLESLATEMODE)
            val digitizer = User32.INSTANCE.GetSystemMetrics(SM_DIGITIZER)
            val hasTouchDigitizer = (digitizer and (NID_INTEGRATED_TOUCH or NID_EXTERNAL_TOUCH)) != 0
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
                hasTouchDigitizer = hasTouchDigitizer,
            )
        }.getOrDefault(false)
    }
}
