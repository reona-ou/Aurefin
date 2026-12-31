package dev.aurefin.android

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AndroidSubtitlePositionTest {

    @Test
    fun raisesDefaultSubtitleMarginOnLandscapePhoneAndTablet() {
        // 16:9 landscape phone without system bar inset
        val phoneNoInset = computeSubtitleBottomPaddingDp(
            containerHeightDp = 360f,
            renderedHeightDp = 360f,
            letterboxBottomDp = 0f,
            verticalPosition = 95,
            controlsVisible = false,
            safeBottomInsetDp = 0f,
        )
        assertEquals(28.8f, phoneNoInset, 0.05f)

        // Same phone with gesture navigation bar floor (24dp + 12dp = 36dp)
        val phoneWithInset = computeSubtitleBottomPaddingDp(
            containerHeightDp = 360f,
            renderedHeightDp = 360f,
            letterboxBottomDp = 0f,
            verticalPosition = 95,
            controlsVisible = false,
            safeBottomInsetDp = 36f,
        )
        assertEquals(36f, phoneWithInset, 0.05f)

        // 16:9 tablet / TV (720dp tall) gets 56dp cap instead of 36dp
        val tablet = computeSubtitleBottomPaddingDp(
            containerHeightDp = 720f,
            renderedHeightDp = 720f,
            letterboxBottomDp = 0f,
            verticalPosition = 95,
            controlsVisible = false,
            safeBottomInsetDp = 0f,
        )
        assertEquals(56f, tablet, 0.05f)
    }

    @Test
    fun preservesLetterboxAnchorUserPositionAndControlsAvoidance() {
        // 16:10 tablet (1280x800) with 16:9 video (rendered 720dp, bottom bar 40dp)
        val letterboxed = computeSubtitleBottomPaddingDp(
            containerHeightDp = 800f,
            renderedHeightDp = 720f,
            letterboxBottomDp = 40f,
            verticalPosition = 95,
            controlsVisible = false,
            safeBottomInsetDp = 36f,
        )
        assertEquals(96f, letterboxed, 0.05f)

        // Portrait phone (360x640) with 16:9 video (rendered 202.5dp, bottom bar 218.75dp)
        val portrait = computeSubtitleBottomPaddingDp(
            containerHeightDp = 640f,
            renderedHeightDp = 202.5f,
            letterboxBottomDp = 218.75f,
            verticalPosition = 95,
            controlsVisible = false,
            safeBottomInsetDp = 36f,
        )
        assertEquals(236.75f, portrait, 0.05f)

        // User moving subtitles higher (verticalPosition = 80 -> 20% above bottom)
        val userRaised = computeSubtitleBottomPaddingDp(
            containerHeightDp = 720f,
            renderedHeightDp = 720f,
            letterboxBottomDp = 0f,
            verticalPosition = 80,
            controlsVisible = false,
            safeBottomInsetDp = 0f,
        )
        assertEquals(144f, userRaised, 0.05f)

        // Controls visible lift subtitles above OSD dock + seekbar
        val withControls = computeSubtitleBottomPaddingDp(
            containerHeightDp = 720f,
            renderedHeightDp = 720f,
            letterboxBottomDp = 0f,
            verticalPosition = 95,
            controlsVisible = true,
            safeBottomInsetDp = 0f,
        )
        assertTrue(withControls >= 188f)

        // 617dp tablet landscape (1920x1080 @280dpi) clears ~150dp OSD dock + seekbar
        val tabletWithControls = computeSubtitleBottomPaddingDp(
            containerHeightDp = 617f,
            renderedHeightDp = 617f,
            letterboxBottomDp = 0f,
            verticalPosition = 95,
            controlsVisible = true,
            safeBottomInsetDp = 0f,
        )
        assertTrue(tabletWithControls >= 180f)

        // Short phone landscape (360dp / 393dp / 411dp): clears wavy seekbar (~128-133dp)
        // while staying below the upward-shifted center transport buttons (~172-197dp)
        val short360 = computeSubtitleBottomPaddingDp(
            containerHeightDp = 360f,
            renderedHeightDp = 360f,
            letterboxBottomDp = 0f,
            verticalPosition = 95,
            controlsVisible = true,
            safeBottomInsetDp = 0f,
        )
        assertTrue(short360 in 135f..142f, "Expected 360dp avoid in 135..142dp, got $short360")

        val short393 = computeSubtitleBottomPaddingDp(
            containerHeightDp = 393f,
            renderedHeightDp = 393f,
            letterboxBottomDp = 0f,
            verticalPosition = 95,
            controlsVisible = true,
            safeBottomInsetDp = 0f,
        )
        assertTrue(short393 in 138f..148f, "Expected 393dp avoid in 138..148dp, got $short393")

        val short411 = computeSubtitleBottomPaddingDp(
            containerHeightDp = 411f,
            renderedHeightDp = 411f,
            letterboxBottomDp = 0f,
            verticalPosition = 95,
            controlsVisible = true,
            safeBottomInsetDp = 0f,
        )
        assertTrue(short411 in 144f..152f, "Expected 411dp avoid in 144..152dp, got $short411")
    }
}
