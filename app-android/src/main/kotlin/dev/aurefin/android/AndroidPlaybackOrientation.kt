package dev.aurefin.android

import android.content.pm.ActivityInfo

/**
 * Resolves the desired Android Activity orientation for active video playback:
 * - Portrait videos (`videoHeight > videoWidth`) use [ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT].
 * - Landscape, square, or not-yet-probed videos (`videoWidth >= videoHeight` or `<= 0`) default to
 *   [ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE] so playback rotates automatically to landscape.
 */
internal fun resolveAndroidPlaybackOrientation(
    videoWidth: Int,
    videoHeight: Int,
): Int {
    return if (videoWidth > 0 && videoHeight > 0 && videoHeight > videoWidth) {
        ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    } else {
        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }
}
