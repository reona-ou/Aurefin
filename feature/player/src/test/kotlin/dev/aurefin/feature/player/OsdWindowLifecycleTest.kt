package dev.aurefin.feature.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class OsdWindowLifecycleTest {
    @Test
    fun exitGraceCoversSlowedDrawerAndBarExitTransitions() {
        // Slowed drawer exit: 175ms * 1.8x (immersive tempo) = 315ms; grace budget must cover it
        val slowestDrawerExitMs = (175 * 1.8f)
        assertTrue(OsdWindowLifecycle.EXIT_GRACE_MILLIS >= slowestDrawerExitMs + 80f)
    }

    @Test
    fun aliveWindowKeepsContentDuringExitGraceButDropsWhenBoundsGone() {
        assertTrue(OsdWindowLifecycle.shouldKeepAlive(contentVisible = true, boundsVisible = true))
        assertTrue(!OsdWindowLifecycle.shouldKeepAlive(contentVisible = false, boundsVisible = true))
        assertTrue(!OsdWindowLifecycle.shouldKeepAlive(contentVisible = true, boundsVisible = false))
        assertEquals(420L, OsdWindowLifecycle.EXIT_GRACE_MILLIS)
    }
}
