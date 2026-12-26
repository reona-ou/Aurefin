package dev.aurefin.core.player

import java.awt.EventQueue
import java.awt.Frame
import java.awt.GraphicsEnvironment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WindowsSmtcControllerTest {
    @Test
    fun `maps WinRT button enum values to SmtcCommand`() {
        assertEquals(SmtcCommand.Play, WindowsSmtcController.mapSmtcButtonToCommand(0))
        assertEquals(SmtcCommand.Pause, WindowsSmtcController.mapSmtcButtonToCommand(1))
        assertEquals(SmtcCommand.Stop, WindowsSmtcController.mapSmtcButtonToCommand(2))
        assertEquals(SmtcCommand.FastForward, WindowsSmtcController.mapSmtcButtonToCommand(4))
        assertEquals(SmtcCommand.Rewind, WindowsSmtcController.mapSmtcButtonToCommand(5))
        assertEquals(SmtcCommand.Next, WindowsSmtcController.mapSmtcButtonToCommand(6))
        assertEquals(SmtcCommand.Previous, WindowsSmtcController.mapSmtcButtonToCommand(7))
        assertNull(WindowsSmtcController.mapSmtcButtonToCommand(99))
    }

    @Test
    fun `attaches and updates real Windows SMTC cleanly when running on Windows desktop`() {
        val isWindows = System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)
        if (!isWindows || GraphicsEnvironment.isHeadless()) return

        var frame: Frame? = null
        var hwnd = 0L
        EventQueue.invokeAndWait {
            val f = Frame("Aurefin SMTC Test").apply {
                isUndecorated = true
                setSize(1, 1)
                setLocation(-10000, -10000)
                isVisible = true
            }
            hwnd = WindowsHwndHelper.getComponentHwnd(f)
            frame = f
        }

        val smtc = WindowsSmtcController()
        val isCi = System.getenv("CI").equals("true", ignoreCase = true) ||
            System.getenv("GITHUB_ACTIONS").equals("true", ignoreCase = true)
        try {
            assertTrue(hwnd != 0L, "Expected valid Win32 HWND for test Frame")
            smtc.attach(hwnd) { }
            if (!isCi) {
                assertTrue(smtc.isAttachedForTest(), "Expected WinRT SMTC COM activation to succeed on Windows")
            }
            smtc.updateMetadata(SmtcMetadata(title = "Aurefin Test", subtitle = "S01E01 · Pilot"))
            smtc.updatePlaybackState(
                SmtcPlaybackState(
                    status = SmtcPlaybackStatus.PLAYING,
                    canNext = true,
                    canPrevious = false,
                    playbackRate = 1.0,
                ),
            )
            smtc.updateTimeline(SmtcTimeline(positionSeconds = 42.0, durationSeconds = 1440.0), force = true)
            smtc.clear()
        } finally {
            smtc.close()
            EventQueue.invokeAndWait {
                frame?.dispose()
            }
        }
    }
}
