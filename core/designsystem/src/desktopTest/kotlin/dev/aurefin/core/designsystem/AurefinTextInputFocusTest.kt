package dev.aurefin.core.designsystem

import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AurefinTextInputFocusTest {

    @AfterTest
    fun tearDown() {
        AurefinTextInputFocus.resetForTest()
    }

    @Test
    fun tracksNestedFocusAndNeverGoesNegative() {
        assertFalse(AurefinTextInputFocus.isAnyFocused())
        AurefinTextInputFocus.acquire()
        assertTrue(AurefinTextInputFocus.isAnyFocused())
        AurefinTextInputFocus.acquire()
        AurefinTextInputFocus.release()
        assertTrue(AurefinTextInputFocus.isAnyFocused())
        AurefinTextInputFocus.release()
        assertFalse(AurefinTextInputFocus.isAnyFocused())
        // Defensive: releasing without a matching acquire must not underflow.
        AurefinTextInputFocus.release()
        AurefinTextInputFocus.acquire()
        assertTrue(AurefinTextInputFocus.isAnyFocused())
    }
}
