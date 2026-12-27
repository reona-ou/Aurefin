package dev.aurefin.core.designsystem

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TvInputModeTest {

    @Test
    fun tvDeviceAlwaysResolvesToDpadMode() {
        assertEquals(
            InputMode.DPAD,
            resolveEffectiveInputMode(isTvDevice = true, preference = TouchModePreference.SYSTEM, systemTabletMode = true),
        )
        assertEquals(
            InputMode.DPAD,
            resolveEffectiveInputMode(isTvDevice = true, preference = TouchModePreference.OFF, systemTabletMode = false),
        )
        assertTrue(InputMode.DPAD.isTv)
    }

    @Test
    fun nonTvDeviceFollowsTouchModePreference() {
        assertEquals(
            InputMode.TOUCH,
            resolveEffectiveInputMode(isTvDevice = false, preference = TouchModePreference.SYSTEM, systemTabletMode = true),
        )
        assertEquals(
            InputMode.MOUSE,
            resolveEffectiveInputMode(isTvDevice = false, preference = TouchModePreference.SYSTEM, systemTabletMode = false),
        )
        assertEquals(
            InputMode.TOUCH,
            resolveEffectiveInputMode(isTvDevice = false, preference = TouchModePreference.ON, systemTabletMode = false),
        )
    }
}
