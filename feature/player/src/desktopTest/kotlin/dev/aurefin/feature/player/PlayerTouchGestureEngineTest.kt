package dev.aurefin.feature.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerTouchGestureEngineTest {

    private class FakeActions : PlayerTouchGestureActions {
        var tabletMode = true
        var locked = false
        var position = 120.0
        var duration = 600.0
        var volume = 80
        var brightness = 50
        var brightnessSupported = false
        var speed = 1.0
        var singleTapCount = 0
        var desktopSingleClickCount = 0
        var desktopDoubleClickCount = 0
        var centerDoubleTapCount = 0
        var lockedTapCount = 0
        var lastCommittedSeek: Double? = null
        val sideSeeks = mutableListOf<Pair<Double, Int>>()
        var lastHud: PlayerGestureHud? = null

        override fun isTabletMode(): Boolean = tabletMode
        override fun isLocked(): Boolean = locked
        override fun currentPositionSeconds(): Double = position
        override fun currentDurationSeconds(): Double = duration
        override fun currentVolumePercent(): Int = volume
        override fun currentSpeed(): Double = speed
        override fun supportsBrightnessGesture(): Boolean = brightnessSupported
        override fun currentBrightnessPercent(): Int = brightness

        override fun onLockedScreenTap() { lockedTapCount++ }
        override fun onSingleTap() { singleTapCount++ }
        override fun onDesktopSingleClick() { desktopSingleClickCount++ }
        override fun onDesktopDoubleClick() { desktopDoubleClickCount++ }
        override fun onCenterDoubleTap() { centerDoubleTapCount++ }
        override fun onSideDoubleTapSeek(deltaSeconds: Double, accumulatedSeconds: Int) {
            sideSeeks += deltaSeconds to accumulatedSeconds
        }
        override fun onCommitSeek(targetSeconds: Double) { lastCommittedSeek = targetSeconds }
        override fun onGestureVolumeChange(percent: Int) { volume = percent }
        override fun onGestureBrightnessChange(percent: Int) { brightness = percent }
        override fun onTempSpeedStart(boostSpeed: Double) { speed = boostSpeed }
        override fun onTempSpeedEnd(restoreSpeed: Double) { speed = restoreSpeed }
        override fun onHudUpdate(hud: PlayerGestureHud?) { lastHud = hud }
    }

    @Test
    fun singleTapDoubleTapAndComboSeekWorkAsDesigned() = runTest {
        val actions = FakeActions()
        val engine = PlayerTouchGestureEngine(scope = this, actions = actions)

        // Single tap toggles OSD after double-tap window
        engine.onPointerDown(500f, 300f, 1000f, 600f, nowMs = 100L)
        engine.onPointerUp(500f, 300f, 1000f, 600f, nowMs = 120L)
        advanceTimeBy(280L)
        runCurrent()
        assertEquals(1, actions.singleTapCount)

        // Center double tap toggles play/pause without firing single tap
        engine.onPointerDown(500f, 300f, 1000f, 600f, nowMs = 1000L)
        engine.onPointerUp(500f, 300f, 1000f, 600f, nowMs = 1020L)
        engine.onPointerDown(500f, 300f, 1000f, 600f, nowMs = 1120L)
        engine.onPointerUp(500f, 300f, 1000f, 600f, nowMs = 1140L)
        advanceTimeBy(300L)
        runCurrent()
        assertEquals(1, actions.singleTapCount)
        assertEquals(1, actions.centerDoubleTapCount)

        // Right-side double tap + 3rd tap combo accumulates +10s -> +20s
        engine.onPointerDown(850f, 300f, 1000f, 600f, nowMs = 2000L)
        engine.onPointerUp(850f, 300f, 1000f, 600f, nowMs = 2020L)
        engine.onPointerDown(850f, 300f, 1000f, 600f, nowMs = 2120L)
        engine.onPointerUp(850f, 300f, 1000f, 600f, nowMs = 2140L)
        engine.onPointerDown(850f, 300f, 1000f, 600f, nowMs = 2300L)
        engine.onPointerUp(850f, 300f, 1000f, 600f, nowMs = 2320L)
        assertEquals(listOf(10.0 to 10, 10.0 to 20), actions.sideSeeks)
        val hud = assertIs<PlayerGestureHud.DoubleTapSeek>(actions.lastHud)
        assertEquals(20, hud.accumulatedSeconds)
    }

    @Test
    fun horizontalSeekVerticalVolumeBrightnessAndLongPressSpeed() = runTest {
        val actions = FakeActions()
        val engine = PlayerTouchGestureEngine(scope = this, actions = actions)

        // Horizontal swipe right by 20% of 1000px -> +20s seek
        engine.onPointerDown(300f, 300f, 1000f, 600f, nowMs = 100L)
        engine.onPointerMove(500f, 302f, 1000f, 600f, nowMs = 200L)
        assertIs<PlayerGestureHud.SeekPreview>(actions.lastHud)
        engine.onPointerUp(500f, 302f, 1000f, 600f, nowMs = 240L)
        assertEquals(140.0, actions.lastCommittedSeek!!, 0.01)

        // Full-screen vertical drag upward increases volume even from left zone and in desktop mode
        actions.tabletMode = false
        engine.onPointerDown(150f, 400f, 1000f, 600f, nowMs = 1000L)
        engine.onPointerMove(150f, 205f, 1000f, 600f, nowMs = 1100L)
        assertEquals(130, actions.volume)
        engine.onPointerUp(150f, 205f, 1000f, 600f, nowMs = 1140L)

        // Desktop mode single click & double click route to desktop callbacks
        engine.onPointerDown(500f, 300f, 1000f, 600f, nowMs = 1500L)
        engine.onPointerUp(500f, 300f, 1000f, 600f, nowMs = 1520L)
        advanceTimeBy(280L)
        runCurrent()
        assertEquals(1, actions.desktopSingleClickCount)

        engine.onPointerDown(500f, 300f, 1000f, 600f, nowMs = 2000L)
        engine.onPointerUp(500f, 300f, 1000f, 600f, nowMs = 2020L)
        engine.onPointerDown(500f, 300f, 1000f, 600f, nowMs = 2120L)
        engine.onPointerUp(500f, 300f, 1000f, 600f, nowMs = 2140L)
        assertEquals(1, actions.desktopDoubleClickCount)

        // Long press activates 2.0x speed in desktop mode too and restores on release
        actions.speed = 1.25
        engine.onPointerDown(500f, 300f, 1000f, 600f, nowMs = 3000L)
        advanceTimeBy(360L)
        runCurrent()
        assertEquals(2.0, actions.speed)
        assertIs<PlayerGestureHud.SpeedBoost>(actions.lastHud)
        engine.onPointerUp(500f, 300f, 1000f, 600f, nowMs = 3400L)
        assertEquals(1.25, actions.speed)
        assertNull(actions.lastHud)
    }

    @Test
    fun tabletModeSplitsLeftBrightnessAndRightVolumeWhenSupported() = runTest {
        val actions = FakeActions().apply {
            tabletMode = true
            brightnessSupported = true
            brightness = 40
            volume = 60
        }
        val engine = PlayerTouchGestureEngine(scope = this, actions = actions)

        // Left-side vertical swipe upward increases brightness without changing volume
        engine.onPointerDown(200f, 400f, 1000f, 600f, nowMs = 100L)
        engine.onPointerMove(200f, 205f, 1000f, 600f, nowMs = 200L)
        assertEquals(90, actions.brightness)
        assertEquals(60, actions.volume)
        assertIs<PlayerGestureHud.Brightness>(actions.lastHud)
        engine.onPointerUp(200f, 205f, 1000f, 600f, nowMs = 240L)

        // Right-side vertical swipe upward increases volume without changing brightness
        engine.onPointerDown(800f, 400f, 1000f, 600f, nowMs = 1000L)
        engine.onPointerMove(800f, 205f, 1000f, 600f, nowMs = 1100L)
        assertEquals(110, actions.volume)
        assertEquals(90, actions.brightness)
        assertIs<PlayerGestureHud.Volume>(actions.lastHud)
        engine.onPointerUp(800f, 205f, 1000f, 600f, nowMs = 1140L)
    }

    @Test
    fun screenLockBlocksAllGesturesExceptUnlockTap() = runTest {
        val actions = FakeActions().apply { locked = true }
        val engine = PlayerTouchGestureEngine(scope = this, actions = actions)

        // Long press & drag do nothing when locked
        engine.onPointerDown(500f, 300f, 1000f, 600f, nowMs = 100L)
        advanceTimeBy(400L)
        runCurrent()
        assertEquals(1.0, actions.speed)
        engine.onPointerMove(800f, 300f, 1000f, 600f, nowMs = 550L)
        engine.onPointerUp(800f, 300f, 1000f, 600f, nowMs = 600L)
        assertNull(actions.lastCommittedSeek)

        // Clean tap triggers unlock button reveal
        engine.onPointerDown(500f, 300f, 1000f, 600f, nowMs = 1000L)
        engine.onPointerUp(500f, 300f, 1000f, 600f, nowMs = 1030L)
        assertEquals(1, actions.lockedTapCount)
    }

    @Test
    fun doubleTapWithFingerJitterDoesNotTriggerSeekOrVolume() = runTest {
        val actions = FakeActions()
        val engine = PlayerTouchGestureEngine(scope = this, actions = actions)

        // First tap with 22px finger roll
        engine.onPointerDown(500f, 300f, 1000f, 600f, nowMs = 1000L)
        engine.onPointerMove(522f, 306f, 1000f, 600f, nowMs = 1020L)
        engine.onPointerUp(522f, 306f, 1000f, 600f, nowMs = 1035L)

        // Second tap within double-tap window with 28px finger roll
        engine.onPointerDown(510f, 300f, 1000f, 600f, nowMs = 1150L)
        engine.onPointerMove(538f, 312f, 1000f, 600f, nowMs = 1170L)
        engine.onPointerUp(538f, 312f, 1000f, 600f, nowMs = 1185L)

        advanceTimeBy(300L)
        runCurrent()
        assertEquals(1, actions.centerDoubleTapCount)
        assertNull(actions.lastCommittedSeek)
        assertEquals(80, actions.volume)
    }

    @Test
    fun systemGestureEdgeZonesBlockSwipesLongPressAndTaps() = runTest {
        val actions = FakeActions().apply {
            tabletMode = true
            brightnessSupported = true
            brightness = 50
            volume = 60
        }
        val engine = PlayerTouchGestureEngine(
            scope = this,
            actions = actions,
            edgeInsetsProvider = {
                PlayerGestureEdgeInsets(leftPx = 64f, topPx = 64f, rightPx = 64f, bottomPx = 80f)
            },
        )

        // Left-edge inward swipe (Android back gesture) must not trigger seek
        engine.onPointerDown(20f, 300f, 1000f, 600f, nowMs = 100L)
        engine.onPointerMove(260f, 300f, 1000f, 600f, nowMs = 200L)
        engine.onPointerUp(260f, 300f, 1000f, 600f, nowMs = 240L)
        assertNull(actions.lastCommittedSeek)
        assertNull(actions.lastHud)

        // Right-edge inward swipe (Android back gesture) must not trigger seek
        engine.onPointerDown(980f, 300f, 1000f, 600f, nowMs = 400L)
        engine.onPointerMove(740f, 300f, 1000f, 600f, nowMs = 500L)
        engine.onPointerUp(740f, 300f, 1000f, 600f, nowMs = 540L)
        assertNull(actions.lastCommittedSeek)

        // Top-edge downward swipe (notification shade / status bar) must not trigger brightness or volume
        engine.onPointerDown(200f, 20f, 1000f, 600f, nowMs = 700L)
        engine.onPointerMove(200f, 280f, 1000f, 600f, nowMs = 800L)
        engine.onPointerUp(200f, 280f, 1000f, 600f, nowMs = 840L)
        assertEquals(50, actions.brightness)
        assertEquals(60, actions.volume)

        // Bottom-edge upward swipe (home bar / nav bar) must not trigger volume or brightness
        engine.onPointerDown(800f, 560f, 1000f, 600f, nowMs = 1000L)
        engine.onPointerMove(800f, 300f, 1000f, 600f, nowMs = 1100L)
        engine.onPointerUp(800f, 300f, 1000f, 600f, nowMs = 1140L)
        assertEquals(60, actions.volume)
        assertEquals(50, actions.brightness)

        // Long press inside edge zone must not activate 2.0x speed
        engine.onPointerDown(20f, 300f, 1000f, 600f, nowMs = 1300L)
        advanceTimeBy(400L)
        runCurrent()
        assertEquals(1.0, actions.speed)
        engine.onPointerCancel()

        // Tap inside edge zone must not fire single tap
        engine.onPointerDown(20f, 300f, 1000f, 600f, nowMs = 1900L)
        engine.onPointerUp(20f, 300f, 1000f, 600f, nowMs = 1920L)
        advanceTimeBy(300L)
        runCurrent()
        assertEquals(0, actions.singleTapCount)

        // Gesture starting inside safe region immediately works after edge cancel
        engine.onPointerDown(300f, 300f, 1000f, 600f, nowMs = 2400L)
        engine.onPointerMove(500f, 300f, 1000f, 600f, nowMs = 2500L)
        engine.onPointerUp(500f, 300f, 1000f, 600f, nowMs = 2540L)
        assertEquals(140.0, actions.lastCommittedSeek!!, 0.01)
    }
}
