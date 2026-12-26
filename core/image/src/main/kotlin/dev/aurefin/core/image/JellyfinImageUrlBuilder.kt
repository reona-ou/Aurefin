package dev.aurefin.core.image

import kotlin.math.ceil

/**
 * Enforces Aurefin Performance Red Line #2:
 * Every list/card image MUST request WebP downscaled to a 120px bucket matching cardDp * density.
 */
object JellyfinImageUrlBuilder {
    private const val BUCKET_PX = 120
    private const val MIN_FILL_WIDTH = 120
    private const val MAX_POSTER_WIDTH = 1200
    private const val MAX_BACKDROP_WIDTH = 1280
    private const val COLOR_SAMPLE_WIDTH = 64
    private const val DEFAULT_QUALITY = 85

    fun computeFillWidth(widthDp: Float, density: Float, maxWidthPx: Int = MAX_POSTER_WIDTH): Int {
        val rawPx = (widthDp * density).coerceAtLeast(1f)
        val bucketed = ceil(rawPx / BUCKET_PX.toDouble()).toInt() * BUCKET_PX
        return bucketed.coerceIn(MIN_FILL_WIDTH, maxWidthPx)
    }

    fun posterUrl(
        serverUrl: String,
        itemId: String,
        imageTag: String?,
        widthDp: Float,
        density: Float,
    ): String? {
        if (imageTag.isNullOrBlank()) return null
        val fillWidth = computeFillWidth(widthDp, density, MAX_POSTER_WIDTH)
        return buildUrl(
            serverUrl = serverUrl,
            itemId = itemId,
            imageType = "Primary",
            fillWidth = fillWidth,
            quality = DEFAULT_QUALITY,
            tag = imageTag,
        )
    }

    fun backdropUrl(
        serverUrl: String,
        itemId: String,
        imageTag: String?,
        widthDp: Float,
        density: Float,
    ): String? {
        if (imageTag.isNullOrBlank()) return null
        val fillWidth = computeFillWidth(widthDp, density, MAX_BACKDROP_WIDTH)
        return buildUrl(
            serverUrl = serverUrl,
            itemId = itemId,
            imageType = "Backdrop",
            fillWidth = fillWidth,
            quality = DEFAULT_QUALITY,
            tag = imageTag,
        )
    }

    fun colorSampleUrl(
        serverUrl: String,
        itemId: String,
        imageTag: String?,
    ): String? {
        if (imageTag.isNullOrBlank()) return null
        return buildUrl(
            serverUrl = serverUrl,
            itemId = itemId,
            imageType = "Primary",
            fillWidth = COLOR_SAMPLE_WIDTH,
            quality = 80,
            tag = imageTag,
        )
    }

    /**
     * Compact JPEG thumbnail URL for OS-level media transport controls (Windows SMTC flyout),
     * using JPEG for universal Windows Imaging Component (WIC) compatibility.
     */
    fun smtcThumbnailUrl(
        serverUrl: String,
        itemId: String,
        imageTag: String?,
    ): String? {
        if (imageTag.isNullOrBlank()) return null
        val base = serverUrl.trimEnd('/')
        return "$base/Items/$itemId/Images/Primary?fillWidth=360&quality=85&format=jpg&tag=$imageTag"
    }

    private fun buildUrl(
        serverUrl: String,
        itemId: String,
        imageType: String,
        fillWidth: Int,
        quality: Int,
        tag: String,
    ): String {
        val base = serverUrl.trimEnd('/')
        return "$base/Items/$itemId/Images/$imageType?fillWidth=$fillWidth&quality=$quality&format=webp&tag=$tag"
    }
}
