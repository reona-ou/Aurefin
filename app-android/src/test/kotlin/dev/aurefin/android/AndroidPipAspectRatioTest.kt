package dev.aurefin.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AndroidPipAspectRatioTest {

    @Test
    fun clampPipAspectRatioEnforcesAndroidBounds() {
        // Standard 16:9 stays inside bounds.
        val (w16, h16) = clampPipAspectRatio(1920, 1080)
        val r16 = w16.toDouble() / h16.toDouble()
        assertTrue(r16 in (100.0 / 239.0)..(239.0 / 100.0))

        // 21:9 ultrawide (2.33) and 32:9 super-ultrawide (3.56) clamp safely.
        assertEquals(239 to 100, clampPipAspectRatio(3840, 1080))

        // Standard 9:16 portrait video preserves vertical aspect ratio (not clamped to 1:1).
        val (w916, h916) = clampPipAspectRatio(1080, 1920)
        val r916 = w916.toDouble() / h916.toDouble()
        assertTrue(r916 in 0.55..0.58, "Expected ~9:16 ratio but got $w916:$h916 ($r916)")

        // Ultra-tall vertical video clamps to 100:239.
        assertEquals(100 to 239, clampPipAspectRatio(400, 2000))

        // Invalid dimensions fall back safely to 16:9.
        assertEquals(16 to 9, clampPipAspectRatio(0, 0))
        assertEquals(16 to 9, clampPipAspectRatio(-100, 1080))
    }
}
