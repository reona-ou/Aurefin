package dev.aurefin.core.designsystem

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TouchModePreferenceTest {
    @Test
    fun resolveRespectsSystemTabletPostureAndOverrides() {
        assertEquals(InputMode.MOUSE, TouchModePreference.SYSTEM.resolve(systemTabletMode = false))
        assertEquals(InputMode.TOUCH, TouchModePreference.SYSTEM.resolve(systemTabletMode = true))

        assertEquals(InputMode.TOUCH, TouchModePreference.ON.resolve(systemTabletMode = false))
        assertEquals(InputMode.MOUSE, TouchModePreference.OFF.resolve(systemTabletMode = true))
    }

    @Test
    fun storageRoundTripAndLegacyMigration() {
        assertEquals(TouchModePreference.SYSTEM, TouchModePreference.fromStorage(null))
        assertEquals(TouchModePreference.SYSTEM, TouchModePreference.fromStorage("system"))
        assertEquals(TouchModePreference.SYSTEM, TouchModePreference.fromStorage("auto"))
        assertEquals(TouchModePreference.ON, TouchModePreference.fromStorage("on"))
        assertEquals(TouchModePreference.ON, TouchModePreference.fromStorage("always_on"))
        assertEquals(TouchModePreference.OFF, TouchModePreference.fromStorage("off"))
        assertEquals(TouchModePreference.OFF, TouchModePreference.fromStorage("always_off"))

        assertFalse(InputMode.MOUSE.isTouchLike)
        assertTrue(InputMode.TOUCH.isTouchLike)
        assertTrue(InputMode.PEN.isTouchLike)
        assertFalse(InputMode.DPAD.isTouchLike)
        assertTrue(InputMode.DPAD.isTv)
        assertFalse(InputMode.MOUSE.isTv)
        assertFalse(InputMode.TOUCH.isTv)
    }
}
