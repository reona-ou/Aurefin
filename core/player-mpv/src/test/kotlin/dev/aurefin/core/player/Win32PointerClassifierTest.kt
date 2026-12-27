package dev.aurefin.core.player

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class Win32PointerClassifierTest {
    @Test
    fun evaluatesWindows11SlateAndLegacyTabletSignals() {
        // Explicit system TabletMode == 1 (Win10 manual toggle / Win11 forced tablet) wins.
        assertTrue(WindowsTabletPostureEvaluator.isTabletPosture(convertibleSlateModeMetric = 1, registryTabletMode = 1))
        assertTrue(
            WindowsTabletPostureEvaluator.isTabletPosture(
                convertibleSlateModeMetric = 0,
                registryTabletMode = 1,
                hasTouchDigitizer = false,
            ),
        )
        // Explicit desktop mode (TabletMode == 0) must never be overridden by slate metric.
        assertFalse(WindowsTabletPostureEvaluator.isTabletPosture(convertibleSlateModeMetric = 0, registryTabletMode = 0))
        assertFalse(
            WindowsTabletPostureEvaluator.isTabletPosture(
                convertibleSlateModeMetric = 0,
                registryTabletMode = 0,
                hasTouchDigitizer = true,
            ),
        )
        // Non-touch PCs (desktop / laptop without touchscreen) report SM_CONVERTIBLESLATEMODE == 0
        // as "unsupported" — must NOT be treated as tablet posture when Windows is auto/undecided.
        assertFalse(
            WindowsTabletPostureEvaluator.isTabletPosture(
                convertibleSlateModeMetric = 0,
                registryTabletMode = null,
                hasTouchDigitizer = false,
            ),
        )
        assertFalse(
            WindowsTabletPostureEvaluator.isTabletPosture(
                convertibleSlateModeMetric = 0,
                registryTabletMode = 2,
                hasTouchDigitizer = false,
            ),
        )
        // Touch-capable convertibles in auto mode (TabletMode == 2 / absent) fall back to posture.
        assertTrue(
            WindowsTabletPostureEvaluator.isTabletPosture(
                convertibleSlateModeMetric = 0,
                registryTabletMode = 2,
                hasTouchDigitizer = true,
            ),
        )
        assertTrue(
            WindowsTabletPostureEvaluator.isTabletPosture(
                convertibleSlateModeMetric = 0,
                registryTabletMode = null,
                hasTouchDigitizer = true,
            ),
        )
        assertFalse(
            WindowsTabletPostureEvaluator.isTabletPosture(
                convertibleSlateModeMetric = 1,
                registryTabletMode = null,
                hasTouchDigitizer = true,
            ),
        )
    }
}
