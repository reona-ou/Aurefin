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

    @Test
    fun composeFocusRedirectionOnlyRunsWhenOwnerWindowIsForegroundFocused() {
        assertTrue(shouldRedirectComposeFocus(ownerVisible = true, ownerFocused = true))
        assertTrue(!shouldRedirectComposeFocus(ownerVisible = true, ownerFocused = false))
        assertTrue(!shouldRedirectComposeFocus(ownerVisible = false, ownerFocused = true))
        assertTrue(!shouldRedirectComposeFocus(ownerVisible = false, ownerFocused = false))
    }

    @Test
    fun pureWindowDragSkipsComposeBoundsRecompositionWhileResizeAndVisibilityEmit() {
        val initial = OverlayHostBounds(x = 100, y = 120, width = 1280, height = 720, isVisible = true)
        val dragged = initial.copy(x = 420, y = 260)
        val resized = dragged.copy(width = 1440, height = 810)
        val hidden = resized.copy(isVisible = false)

        assertTrue(!DesktopOsdBoundsCoordinator.shouldEmitComposeBoundsUpdate(initial, dragged))
        assertTrue(DesktopOsdBoundsCoordinator.shouldEmitComposeBoundsUpdate(dragged, resized))
        assertTrue(DesktopOsdBoundsCoordinator.shouldEmitComposeBoundsUpdate(resized, hidden))
        assertTrue(DesktopOsdBoundsCoordinator.shouldEmitComposeBoundsUpdate(OverlayHostBounds(), initial))
    }
}
