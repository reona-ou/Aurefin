package dev.aurefin.core.player

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Windows touch-device helper designed to run strictly off the AWT EDT so touch interactions
 * never stall UI frames.
 */
object WindowsTouchSupport {
    private val isWindows: Boolean = System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)

    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "Aurefin-Touch-Platform").apply { isDaemon = true }
    }

    private val lastKeyboardLaunchMs = AtomicLong(0L)

    /**
     * Invokes the Windows Touch Keyboard (`TabTip.exe`) on demand when an editable field gains focus
     * in tablet mode, compensating for OpenJDK AWT/Skiko not exposing native Win32 UIA TextPattern.
     */
    fun requestTouchKeyboard() {
        if (!isWindows) return
        val now = System.currentTimeMillis()
        val prev = lastKeyboardLaunchMs.get()
        if (now - prev < 600L || !lastKeyboardLaunchMs.compareAndSet(prev, now)) return

        worker.execute {
            runCatching {
                val commonFiles = System.getenv("CommonProgramFiles")
                    ?: "C:\\Program Files\\Common Files"
                val tabTip = File(commonFiles, "microsoft shared\\ink\\TabTip.exe")
                if (tabTip.isFile) {
                    ProcessBuilder("cmd.exe", "/c", "start", "", "\"${tabTip.absolutePath}\"")
                        .redirectErrorStream(true)
                        .start()
                }
            }
        }
    }
}
