package dev.aurefin.feature.player

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Lightweight, animation-free HUD pill state for touch gestures so the transparent OSD overlay
 * only repaints on discrete value steps (~20-25Hz max) without 60fps AnimatedContent churn.
 */
@Immutable
sealed interface PlayerGestureHud {
    data class SeekPreview(
        val targetSeconds: Double,
        val deltaSeconds: Int,
        val durationSeconds: Double,
    ) : PlayerGestureHud

    data class DoubleTapSeek(
        val accumulatedSeconds: Int,
    ) : PlayerGestureHud

    data class Volume(
        val percent: Int,
    ) : PlayerGestureHud

    data class Brightness(
        val percent: Int,
    ) : PlayerGestureHud

    data class SpeedBoost(
        val speed: Double,
    ) : PlayerGestureHud

    data class PlayPausePulse(
        val isNowPlaying: Boolean,
    ) : PlayerGestureHud
}

enum class TouchTapZone {
    LEFT,
    CENTER,
    RIGHT,
}

interface PlayerTouchGestureActions {
    fun isTabletMode(): Boolean
    fun isLocked(): Boolean
    fun currentPositionSeconds(): Double
    fun currentDurationSeconds(): Double
    fun currentVolumePercent(): Int
    fun currentSpeed(): Double
    fun supportsBrightnessGesture(): Boolean = false
    fun currentBrightnessPercent(): Int = 100

    fun onLockedScreenTap()
    fun onSingleTap()
    fun onDesktopSingleClick()
    fun onDesktopDoubleClick()
    fun onCenterDoubleTap()
    fun onSideDoubleTapSeek(deltaSeconds: Double, accumulatedSeconds: Int)
    fun onCommitSeek(targetSeconds: Double)
    fun onGestureVolumeChange(percent: Int)
    fun onGestureBrightnessChange(percent: Int) = Unit
    fun onTempSpeedStart(boostSpeed: Double)
    fun onTempSpeedEnd(restoreSpeed: Double)
    fun onHudUpdate(hud: PlayerGestureHud?)
}

/**
 * Edge exclusion zone (in pixels) where pointers are owned by OS navigation/system bar gestures
 * (e.g. Android back edge swipes, top notification shade pull, bottom home indicator swipe).
 */
@Immutable
data class PlayerGestureEdgeInsets(
    val leftPx: Float = 0f,
    val topPx: Float = 0f,
    val rightPx: Float = 0f,
    val bottomPx: Float = 0f,
) {
    fun contains(x: Float, y: Float, width: Float, height: Float): Boolean {
        val w = width.coerceAtLeast(1f)
        val h = height.coerceAtLeast(1f)
        return (leftPx > 0f && x < leftPx) ||
            (rightPx > 0f && x > w - rightPx) ||
            (topPx > 0f && y < topPx) ||
            (bottomPx > 0f && y > h - bottomPx)
    }

    companion object {
        val Zero = PlayerGestureEdgeInsets()
    }
}

/**
 * Unified touch gesture state machine shared identically by:
 * 1. Hidden-OSD state (`MpvRenderCanvas` AWT pointer events, while overlay is click-through), and
 * 2. Visible-OSD state (`TransparentOsdOverlayWindow` Compose pointer events).
 */
class PlayerTouchGestureEngine(
    private val scope: CoroutineScope,
    private val actions: PlayerTouchGestureActions,
    private val touchSlopPx: Float = 36f,
    private val longPressDelayMs: Long = 350L,
    private val doubleTapWindowMs: Long = 260L,
    private val seekComboWindowMs: Long = 750L,
    private val hudThrottleMs: Long = 40L,
    private val edgeInsetsProvider: () -> PlayerGestureEdgeInsets = { PlayerGestureEdgeInsets.Zero },
) {
    private enum class ActiveMode {
        NONE,
        SEEK,
        VOLUME,
        BRIGHTNESS,
        LONG_PRESS_SPEED,
    }

    private var pointerDown = false
    private var startedInEdgeZone = false
    private var startX = 0f
    private var startY = 0f
    private var viewportW = 1f
    private var viewportH = 1f
    private var activeMode = ActiveMode.NONE

    private var seekStartSeconds = 0.0
    private var seekTargetSeconds = 0.0
    private var lastSeekDeltaWhole = Int.MIN_VALUE

    private var startVolumePercent = 100
    private var lastReportedVolume = Int.MIN_VALUE

    private var startBrightnessPercent = 100
    private var lastReportedBrightness = Int.MIN_VALUE

    private var savedSpeedBeforeBoost = 1.0
    private var lastHudEmitMs = 0L

    private var lastTapMs = 0L
    private var lastTapZone: TouchTapZone? = null
    private var pendingSingleTapJob: Job? = null
    private var longPressJob: Job? = null
    private var hudAutoClearJob: Job? = null

    private var comboSeekAccumulated = 0
    private var lastComboSeekMs = 0L

    fun onPointerDown(x: Float, y: Float, width: Float, height: Float, nowMs: Long = System.currentTimeMillis()) {
        pointerDown = true
        startX = x
        startY = y
        viewportW = width.coerceAtLeast(1f)
        viewportH = height.coerceAtLeast(1f)
        activeMode = ActiveMode.NONE
        lastSeekDeltaWhole = Int.MIN_VALUE
        lastReportedVolume = Int.MIN_VALUE
        lastReportedBrightness = Int.MIN_VALUE
        startedInEdgeZone = edgeInsetsProvider().contains(x, y, viewportW, viewportH)

        longPressJob?.cancel()
        if (startedInEdgeZone) {
            return
        }
        if (!actions.isLocked()) {
            longPressJob = scope.launch {
                delay(longPressDelayMs)
                if (pointerDown && activeMode == ActiveMode.NONE && !actions.isLocked()) {
                    pendingSingleTapJob?.cancel()
                    activeMode = ActiveMode.LONG_PRESS_SPEED
                    savedSpeedBeforeBoost = actions.currentSpeed()
                    actions.onTempSpeedStart(2.0)
                    hudAutoClearJob?.cancel()
                    actions.onHudUpdate(PlayerGestureHud.SpeedBoost(2.0))
                }
            }
        }
    }

    fun onPointerMove(x: Float, y: Float, width: Float, height: Float, nowMs: Long = System.currentTimeMillis()) {
        if (!pointerDown || startedInEdgeZone) return
        if (actions.isLocked()) return

        viewportW = width.coerceAtLeast(1f)
        viewportH = height.coerceAtLeast(1f)
        val dx = x - startX
        val dy = y - startY

        if (activeMode == ActiveMode.NONE) {
            val absDx = abs(dx)
            val absDy = abs(dy)
            // During an active double-tap / combo-seek window, require a wider drag threshold so
            // rapid finger taps with slight pad roll never misfire as seek or volume swipes.
            val inMultiTapWindow = (nowMs - lastTapMs) <= seekComboWindowMs
            val effectiveSlop = if (inMultiTapWindow) touchSlopPx * 1.6f else touchSlopPx
            if (absDx < effectiveSlop && absDy < effectiveSlop) return

            longPressJob?.cancel()
            pendingSingleTapJob?.cancel()

            if (absDx > absDy * 1.15f) {
                val dur = actions.currentDurationSeconds()
                if (dur > 0.0) {
                    activeMode = ActiveMode.SEEK
                    seekStartSeconds = actions.currentPositionSeconds()
                    seekTargetSeconds = seekStartSeconds
                }
            } else if (absDy > absDx * 1.15f) {
                if (actions.isTabletMode() && actions.supportsBrightnessGesture() && startX < viewportW * 0.5f) {
                    activeMode = ActiveMode.BRIGHTNESS
                    startBrightnessPercent = actions.currentBrightnessPercent().coerceIn(5, 100)
                } else {
                    activeMode = ActiveMode.VOLUME
                    startVolumePercent = actions.currentVolumePercent()
                }
            }
        }

        when (activeMode) {
            ActiveMode.SEEK -> {
                val dur = actions.currentDurationSeconds().coerceAtLeast(1.0)
                val fullWidthSpanSec = 100.0.coerceAtMost(dur.coerceAtLeast(30.0))
                val rawDeltaSec = (dx / viewportW) * fullWidthSpanSec
                val target = (seekStartSeconds + rawDeltaSec).coerceIn(0.0, dur)
                seekTargetSeconds = target
                val wholeDelta = (target - seekStartSeconds).roundToInt()
                if (wholeDelta != lastSeekDeltaWhole && nowMs - lastHudEmitMs >= hudThrottleMs) {
                    lastSeekDeltaWhole = wholeDelta
                    lastHudEmitMs = nowMs
                    hudAutoClearJob?.cancel()
                    actions.onHudUpdate(
                        PlayerGestureHud.SeekPreview(
                            targetSeconds = target,
                            deltaSeconds = wholeDelta,
                            durationSeconds = dur,
                        ),
                    )
                }
            }

            ActiveMode.VOLUME -> {
                // Dragging upward (negative dy) increases volume; 65% of viewport height = 100% span
                val deltaPct = ((-dy) / (viewportH * 0.65f) * 100f).roundToInt()
                val nextVol = (startVolumePercent + deltaPct).coerceIn(0, 150)
                if (nextVol != lastReportedVolume) {
                    lastReportedVolume = nextVol
                    actions.onGestureVolumeChange(nextVol)
                    if (nowMs - lastHudEmitMs >= hudThrottleMs) {
                        lastHudEmitMs = nowMs
                        hudAutoClearJob?.cancel()
                        actions.onHudUpdate(PlayerGestureHud.Volume(nextVol))
                    }
                }
            }

            ActiveMode.BRIGHTNESS -> {
                // Dragging upward (negative dy) increases screen brightness; 65% of viewport height = 100% span
                val deltaPct = ((-dy) / (viewportH * 0.65f) * 100f).roundToInt()
                val nextBrightness = (startBrightnessPercent + deltaPct).coerceIn(5, 100)
                if (nextBrightness != lastReportedBrightness) {
                    lastReportedBrightness = nextBrightness
                    actions.onGestureBrightnessChange(nextBrightness)
                    if (nowMs - lastHudEmitMs >= hudThrottleMs) {
                        lastHudEmitMs = nowMs
                        hudAutoClearJob?.cancel()
                        actions.onHudUpdate(PlayerGestureHud.Brightness(nextBrightness))
                    }
                }
            }

            ActiveMode.LONG_PRESS_SPEED, ActiveMode.NONE -> Unit
        }
    }

    fun onPointerUp(x: Float, y: Float, width: Float, height: Float, nowMs: Long = System.currentTimeMillis()) {
        if (!pointerDown) return
        pointerDown = false
        longPressJob?.cancel()
        if (startedInEdgeZone) {
            startedInEdgeZone = false
            activeMode = ActiveMode.NONE
            return
        }

        when (activeMode) {
            ActiveMode.SEEK -> {
                actions.onCommitSeek(seekTargetSeconds)
                scheduleHudClear(360L)
                activeMode = ActiveMode.NONE
                return
            }

            ActiveMode.VOLUME, ActiveMode.BRIGHTNESS -> {
                scheduleHudClear(550L)
                activeMode = ActiveMode.NONE
                return
            }

            ActiveMode.LONG_PRESS_SPEED -> {
                actions.onTempSpeedEnd(savedSpeedBeforeBoost)
                actions.onHudUpdate(null)
                activeMode = ActiveMode.NONE
                return
            }

            ActiveMode.NONE -> Unit
        }

        // Ignore lift if finger drifted far past tap slop without locking a gesture
        val tapTolerance = touchSlopPx * 1.25f
        if (abs(x - startX) > tapTolerance || abs(y - startY) > tapTolerance) {
            return
        }

        if (actions.isLocked()) {
            actions.onLockedScreenTap()
            return
        }

        val tabletMode = actions.isTabletMode()
        val zone = zoneOf(x, width.coerceAtLeast(1f))

        // Continuing an active side double-tap seek combo (tablet mode only)
        if (tabletMode &&
            zone != TouchTapZone.CENTER &&
            lastTapZone == zone &&
            comboSeekAccumulated != 0 &&
            nowMs - lastComboSeekMs <= seekComboWindowMs
        ) {
            val step = if (zone == TouchTapZone.RIGHT) 10 else -10
            comboSeekAccumulated += step
            lastComboSeekMs = nowMs
            lastTapMs = nowMs
            pendingSingleTapJob?.cancel()
            actions.onSideDoubleTapSeek(step.toDouble(), comboSeekAccumulated)
            actions.onHudUpdate(PlayerGestureHud.DoubleTapSeek(comboSeekAccumulated))
            scheduleHudClear(seekComboWindowMs)
            return
        }

        val isDoubleTap = (if (tabletMode) lastTapZone == zone else lastTapZone != null) &&
            (nowMs - lastTapMs) <= doubleTapWindowMs
        if (isDoubleTap) {
            pendingSingleTapJob?.cancel()
            lastTapMs = 0L
            if (!tabletMode) {
                lastTapZone = null
                comboSeekAccumulated = 0
                actions.onDesktopDoubleClick()
            } else {
                when (zone) {
                    TouchTapZone.CENTER -> {
                        lastTapZone = null
                        comboSeekAccumulated = 0
                        actions.onCenterDoubleTap()
                        scheduleHudClear(550L)
                    }
                    TouchTapZone.LEFT -> {
                        lastTapZone = zone
                        comboSeekAccumulated = -10
                        lastComboSeekMs = nowMs
                        actions.onSideDoubleTapSeek(-10.0, comboSeekAccumulated)
                        actions.onHudUpdate(PlayerGestureHud.DoubleTapSeek(comboSeekAccumulated))
                        scheduleHudClear(seekComboWindowMs)
                    }
                    TouchTapZone.RIGHT -> {
                        lastTapZone = zone
                        comboSeekAccumulated = 10
                        lastComboSeekMs = nowMs
                        actions.onSideDoubleTapSeek(10.0, comboSeekAccumulated)
                        actions.onHudUpdate(PlayerGestureHud.DoubleTapSeek(comboSeekAccumulated))
                        scheduleHudClear(seekComboWindowMs)
                    }
                }
            }
        } else {
            comboSeekAccumulated = 0
            lastTapZone = zone
            lastTapMs = nowMs
            pendingSingleTapJob?.cancel()
            pendingSingleTapJob = scope.launch {
                delay(doubleTapWindowMs)
                if (actions.isTabletMode()) {
                    actions.onSingleTap()
                } else {
                    actions.onDesktopSingleClick()
                }
            }
        }
    }

    fun onPointerCancel() {
        pointerDown = false
        startedInEdgeZone = false
        longPressJob?.cancel()
        pendingSingleTapJob?.cancel()
        if (activeMode == ActiveMode.LONG_PRESS_SPEED) {
            actions.onTempSpeedEnd(savedSpeedBeforeBoost)
        }
        if (activeMode != ActiveMode.NONE) {
            actions.onHudUpdate(null)
        }
        activeMode = ActiveMode.NONE
    }

    private fun scheduleHudClear(delayMs: Long) {
        hudAutoClearJob?.cancel()
        hudAutoClearJob = scope.launch {
            delay(delayMs)
            if (activeMode == ActiveMode.NONE) {
                comboSeekAccumulated = 0
                actions.onHudUpdate(null)
            }
        }
    }

    companion object {
        fun zoneOf(x: Float, width: Float): TouchTapZone {
            val frac = (x / width.coerceAtLeast(1f)).coerceIn(0f, 1f)
            return when {
                frac < 0.33f -> TouchTapZone.LEFT
                frac > 0.67f -> TouchTapZone.RIGHT
                else -> TouchTapZone.CENTER
            }
        }
    }
}
