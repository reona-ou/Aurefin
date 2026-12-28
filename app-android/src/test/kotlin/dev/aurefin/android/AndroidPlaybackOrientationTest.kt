package dev.aurefin.android

import android.content.pm.ActivityInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidPlaybackOrientationTest {

    @Test
    fun landscapeAndUnknownVideosUseSensorLandscape() {
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            resolveAndroidPlaybackOrientation(1920, 1080),
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            resolveAndroidPlaybackOrientation(1080, 1080),
        )
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE,
            resolveAndroidPlaybackOrientation(0, 0),
        )
    }

    @Test
    fun verticalVideosUseSensorPortrait() {
        assertEquals(
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT,
            resolveAndroidPlaybackOrientation(1080, 1920),
        )
    }
}
