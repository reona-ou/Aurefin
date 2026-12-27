package dev.aurefin.core.designsystem

import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

class MotionMathTest {

    @Test
    fun fixedOnePointFourTempoScalesTweensAndSpringsAndReduceMotionCapsFade() {
        try {
            AurefinMotionRuntime.updateReduceMotion(false)
            assertEquals(252, AurefinMotion.slowDurationMillis(180))
            val tween = AurefinMotion.slowedTween<Float>(180) as TweenSpec
            assertEquals(252, tween.durationMillis)

            val spring = AurefinMotion.defaultSpatialSpring<Float>() as SpringSpec
            assertEquals(440f * AurefinMotion.SPRING_STIFFNESS_SCALE, spring.stiffness, 1e-4f)
            assertEquals(0.76f, spring.dampingRatio, 1e-4f)

            AurefinMotionRuntime.updateReduceMotion(true)
            val reduceSpring = AurefinMotion.defaultSpatialSpring<Float>() as SpringSpec
            assertEquals(1f, reduceSpring.dampingRatio, 1e-4f)
            assertEquals(180, AurefinMotion.slowDurationMillis(180), "reduced motion caps fade duration at 180ms")
        } finally {
            AurefinMotionRuntime.updateReduceMotion(false)
        }
    }

    @Test
    fun materialMotionSchemeChannelsMatchCustomSpringsAndCacheInstances() {
        try {
            AurefinMotionRuntime.updateReduceMotion(false)
            val specs = AurefinMotion.channelSpecs()
            assertSame(specs, AurefinMotion.channelSpecs(), "channelSpecs must return cached instances")

            val customFastEffects = AurefinMotion.fastEffectsSpring<Float>() as SpringSpec
            assertEquals(specs.fastEffects.stiffness, customFastEffects.stiffness, 1e-4f)
            assertEquals(450f, specs.fastEffects.stiffness, 1e-4f)
            assertEquals(280f, specs.defaultEffects.stiffness, 1e-4f)
            assertEquals(220f, specs.defaultSpatial.stiffness, 1e-4f)

            AurefinMotionRuntime.updateReduceMotion(true)
            assertEquals(1f, AurefinMotion.channelSpecs().defaultSpatial.dampingRatio, 1e-4f)
        } finally {
            AurefinMotionRuntime.updateReduceMotion(false)
        }
    }

    @Test
    fun railWidthInterpolatesAndClampsCleanly() {
        assertEquals(84f, NavRailMotionMath.interpolateWidthPx(84f, 224f, 0f), 1e-4f)
        assertEquals(154f, NavRailMotionMath.interpolateWidthPx(84f, 224f, 0.5f), 1e-4f)
        assertEquals(224f, NavRailMotionMath.interpolateWidthPx(84f, 224f, 1f), 1e-4f)
        assertEquals(84f, NavRailMotionMath.interpolateWidthPx(84f, 224f, -0.15f), 1e-4f)
        assertEquals(224f, NavRailMotionMath.interpolateWidthPx(84f, 224f, 1.08f), 1e-4f)
    }

    @Test
    fun railContentAlphaDelaysRevealAndStaysMonotonic() {
        assertEquals(0f, NavRailMotionMath.contentAlpha(0f, revealStart = 0.24f), 1e-4f)
        assertEquals(1f, NavRailMotionMath.contentAlpha(1f, revealStart = 0.24f), 1e-4f)

        var prev = 0f
        for (i in 1..100) {
            val a = NavRailMotionMath.contentAlpha(i / 100f, revealStart = 0.24f)
            assertTrue(a >= prev - 1e-6f)
            prev = a
        }
    }

    @Test
    fun tabVerticalSlideMovesInRailDirectionAndSettlesCleanly() {
        // Moving DOWN the rail (dir=+1): scene slides UP (incoming from +slide down to 0, outgoing toward -slide)
        val f0 = PageTransitionMath.tabCrossfadeFrame(0f, direction = 1)
        assertEquals(1f, f0.outgoingAlpha, 1e-4f)
        assertEquals(0f, f0.incomingAlpha, 1e-4f)
        assertEquals(1f, f0.incomingOffsetFraction, 1e-4f)
        assertEquals(0f, f0.outgoingOffsetFraction, 1e-4f)

        val fMid = PageTransitionMath.tabCrossfadeFrame(0.5f, direction = 1)
        assertEquals(0.5f, fMid.incomingAlpha, 1e-4f)
        assertEquals(0.5f, fMid.outgoingAlpha, 1e-4f)
        assertEquals(0.5f, fMid.incomingOffsetFraction, 1e-4f)
        assertTrue(fMid.outgoingOffsetFraction < 0f, "outgoing should slide upward away from 0")

        val f1 = PageTransitionMath.tabCrossfadeFrame(1f, direction = 1)
        assertEquals(0f, f1.outgoingAlpha, 1e-4f)
        assertEquals(1f, f1.incomingAlpha, 1e-4f)
        assertEquals(0f, f1.incomingOffsetFraction, 1e-4f)

        // Moving UP the rail (dir=-1): scene slides DOWN (incoming enters from negative Y above)
        val upStart = PageTransitionMath.tabCrossfadeFrame(0f, direction = -1)
        assertTrue(upStart.incomingOffsetFraction < 0f, "incoming enters from above when moving up rail")

        val reduced = PageTransitionMath.tabCrossfadeFrame(0.3f, direction = 1, reduceMotion = true)
        assertEquals(0f, reduced.incomingOffsetFraction, 1e-4f)
        assertEquals(0f, reduced.outgoingOffsetFraction, 1e-4f)
    }

    @Test
    fun detailScrimAlphaIsContinuousAtFullProgress() {
        assertEquals(0f, PageTransitionMath.detailScrimAlpha(0f), 1e-4f)
        assertEquals(0.30f, PageTransitionMath.detailScrimAlpha(1f, maxAlpha = 0.30f), 1e-4f)
    }

    @Test
    fun detailEnterAndExitShareExactSymmetricTrajectory() {
        try {
            AurefinMotionRuntime.updateReduceMotion(false)
            val enterSpec = AurefinMotion.detailEnterSpec() as TweenSpec
            val exitSpec = AurefinMotion.detailExitSpec() as TweenSpec
            assertEquals(enterSpec.durationMillis, exitSpec.durationMillis, "open and close must use identical duration")
            assertEquals(enterSpec.easing, exitSpec.easing, "open and close must use identical easing")
            assertEquals(294, enterSpec.durationMillis)

            val start = PageTransitionMath.detailTransitionFrame(0f, defaultLiftPx = 22f)
            assertEquals(0f, start.alpha, 1e-4f)
            assertEquals(22f, start.translationYPx, 1e-4f)

            val mid = PageTransitionMath.detailTransitionFrame(0.5f, defaultLiftPx = 22f)
            assertEquals(0.5f, mid.alpha, 1e-4f)
            assertEquals(11f, mid.translationYPx, 1e-4f)

            val end = PageTransitionMath.detailTransitionFrame(1f, defaultLiftPx = 22f)
            assertEquals(1f, end.alpha, 1e-4f)
            assertEquals(0f, end.translationYPx, 1e-4f)

            // Time-reversal symmetry: enter at duration fraction f equals close at fraction (1 - f)
            for (f in listOf(0.15f, 0.25f, 0.4f, 0.5f)) {
                val e = enterSpec.easing.transform(f)
                val closeProgress = 1f - enterSpec.easing.transform(1f - f)
                val closeFrame = PageTransitionMath.detailTransitionFrame(closeProgress, defaultLiftPx = 22f)
                val openFrame = PageTransitionMath.detailTransitionFrame(e, defaultLiftPx = 22f)
                assertEquals(openFrame.alpha, closeFrame.alpha, 2e-3f, "alpha mirror mismatch at f=$f")
                assertEquals(openFrame.translationYPx, closeFrame.translationYPx, 0.02f, "ty mirror mismatch at f=$f")
            }

            val reduced = PageTransitionMath.detailTransitionFrame(0.5f, reduceMotion = true)
            assertEquals(0.5f, reduced.alpha, 1e-4f)
            assertEquals(0f, reduced.translationYPx, 1e-4f)
        } finally {
            AurefinMotionRuntime.updateReduceMotion(false)
        }
    }

    @Test
    fun springSpecSanityCheck() {
        val s = AurefinMotion.slowSpatialSpring<Float>() as SpringSpec
        assertEquals(0.85f, s.dampingRatio, 1e-4f)
        val effects = AurefinMotion.effectsSpring<Float>() as SpringSpec
        assertEquals(1f, effects.dampingRatio, 1e-4f)
    }

    @Test
    fun gridBottomReflowBufferScalesOnlyOnTallNarrowWindowsAndRespectsMaxRows() {
        // Landscape tablet (6 cols, 2 rows): 1 extra row suffices
        assertEquals(
            360.dp,
            computeGridBottomReflowBuffer(
                viewportWidth = 1150.dp,
                viewportHeight = 620.dp,
                cellWidth = 168.dp,
            ),
        )
        // Landscape desktop 1440p (7 cols, 4 rows): still 1 extra row
        assertEquals(
            360.dp,
            computeGridBottomReflowBuffer(
                viewportWidth = 1360.dp,
                viewportHeight = 1100.dp,
                cellWidth = 168.dp,
            ),
        )
        // Tall narrow desktop / portrait monitor (4 cols -> 3 cols, 4 rows): expands to 2 rows
        assertEquals(
            720.dp,
            computeGridBottomReflowBuffer(
                viewportWidth = 760.dp,
                viewportHeight = 1400.dp,
                cellWidth = 168.dp,
            ),
        )
        // Low-memory cap stays at 1 row even on tall narrow viewports
        assertEquals(
            360.dp,
            computeGridBottomReflowBuffer(
                viewportWidth = 760.dp,
                viewportHeight = 1400.dp,
                cellWidth = 168.dp,
                maxExtraRows = 1,
            ),
        )
    }
}
