package dev.aurefin.android

import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.util.Rational

/**
 * Pure aspect-ratio clamper enforcing Android's mandatory PiP bounds `[100/239, 239/100]`
 * (prevents `IllegalArgumentException` on 21:9 ultrawide or vertical videos).
 */
fun clampPipAspectRatio(width: Int, height: Int): Pair<Int, Int> {
    if (width <= 0 || height <= 0) return 16 to 9
    val ratio = width.toDouble() / height.toDouble()
    return when {
        ratio > MAX_PIP_RATIO -> 239 to 100
        ratio < MIN_PIP_RATIO -> 100 to 239
        ratio < 1.0 -> {
            val scaledH = kotlin.math.round(100.0 / ratio).toInt().coerceIn(100, 239)
            100 to scaledH
        }
        else -> {
            // Scale into bounded integer pair while preserving aspect.
            val scaledW = kotlin.math.round(ratio * 100.0).toInt().coerceIn(100, 239)
            scaledW to 100
        }
    }
}

private const val MIN_PIP_RATIO = 100.0 / 239.0
private const val MAX_PIP_RATIO = 239.0 / 100.0

fun buildPipParams(
    videoWidth: Int,
    videoHeight: Int,
    isPlaying: Boolean,
    actions: List<RemoteAction>,
): PictureInPictureParams {
    val (w, h) = clampPipAspectRatio(videoWidth, videoHeight)
    return PictureInPictureParams.Builder()
        .setAspectRatio(Rational(w, h))
        .setAutoEnterEnabled(isPlaying)
        .setActions(actions)
        .build()
}
