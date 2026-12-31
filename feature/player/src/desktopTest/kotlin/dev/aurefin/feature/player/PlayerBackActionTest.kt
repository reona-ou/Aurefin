package dev.aurefin.feature.player

import kotlin.test.Test
import kotlin.test.assertEquals

class PlayerBackActionTest {

    @Test
    fun screenLockTakesHighestPriorityOverAllBackActions() {
        assertEquals(
            PlayerBackAction.POKE_UNLOCK,
            resolvePlayerBackAction(
                showShortcutsHelp = true,
                hasActiveDrawer = true,
                hasCountdown = true,
                isOsdVisible = true,
                isFullscreen = true,
                isScreenLocked = true,
            ),
        )
        assertEquals(
            PlayerBackAction.POKE_UNLOCK,
            resolvePlayerBackAction(
                showShortcutsHelp = false,
                hasActiveDrawer = false,
                hasCountdown = false,
                isOsdVisible = false,
                isFullscreen = false,
                isScreenLocked = true,
            ),
        )
    }

    @Test
    fun backActionFollowsExpectedPriorityOrder() {
        assertEquals(
            PlayerBackAction.CLOSE_HELP,
            resolvePlayerBackAction(true, true, true, true, true),
        )
        assertEquals(
            PlayerBackAction.CLOSE_DRAWER,
            resolvePlayerBackAction(false, true, true, true, true),
        )
        assertEquals(
            PlayerBackAction.CANCEL_COUNTDOWN,
            resolvePlayerBackAction(false, false, true, true, true),
        )
        assertEquals(
            PlayerBackAction.HIDE_OSD,
            resolvePlayerBackAction(false, false, false, true, true),
        )
        assertEquals(
            PlayerBackAction.EXIT_FULLSCREEN,
            resolvePlayerBackAction(false, false, false, false, true),
        )
        assertEquals(
            PlayerBackAction.EXIT_PLAYER,
            resolvePlayerBackAction(false, false, false, false, false),
        )
    }
}
