package dev.aurefin.core.player

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class Win32PointerClassifierTest {
    @Test
    fun evaluatesWindows11SlateAndLegacyTabletSignals() {
        // SM_CONVERTIBLESLATEMODE == 0 means slate/tablet posture (keyboard detached/folded)
        assertTrue(WindowsTabletPostureEvaluator.isTabletPosture(convertibleSlateModeMetric = 0, registryTabletMode = 0))
        // SM_CONVERTIBLESLATEMODE != 0 with registry TabletMode == 0 means desktop/laptop posture
        assertFalse(WindowsTabletPostureEvaluator.isTabletPosture(convertibleSlateModeMetric = 1, registryTabletMode = 0))
        assertFalse(WindowsTabletPostureEvaluator.isTabletPosture(convertibleSlateModeMetric = 1, registryTabletMode = null))
        // Legacy Win10 explicit TabletMode == 1 fallback
        assertTrue(WindowsTabletPostureEvaluator.isTabletPosture(convertibleSlateModeMetric = 1, registryTabletMode = 1))
    }
}
