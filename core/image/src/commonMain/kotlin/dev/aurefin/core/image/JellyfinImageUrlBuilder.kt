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

    data class ResolvedImageRef(
        val itemId: String,
        val imageType: String,
        val tag: String,
    )

    private val KNOWN_IMAGE_TYPES = setOf("Primary", "Backdrop", "Thumb", "Banner", "Logo")

    /**
     * Encodes an image reference that differs from the caller's default [itemId] or [imageType]
     * (e.g., a poster falling back to `Thumb`, `Backdrop`, or a parent series' `Primary` image)
     * into a compact string that stays compatible with plain Jellyfin image tags in SQLite cache.
     */
    fun encodeImageRef(
        imageType: String,
        tag: String,
        itemId: String? = null,
    ): String = if (itemId.isNullOrBlank()) {
        "$imageType:$tag"
    } else {
        "$imageType@$itemId:$tag"
    }

    /**
     * Resolves either a plain Jellyfin image tag (using [defaultItemId] + [defaultImageType])
     * or an encoded fallback ref (`"<Type>:<tag>"` or `"<Type>@<itemId>:<tag>"`).
     */
    fun resolveImageRef(
        defaultItemId: String,
        defaultImageType: String,
        rawTag: String?,
    ): ResolvedImageRef? {
        val trimmed = rawTag?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val colonIdx = trimmed.indexOf(':')
        if (colonIdx > 0 && colonIdx < trimmed.lastIndex) {
            val head = trimmed.substring(0, colonIdx)
            val tail = trimmed.substring(colonIdx + 1).trim()
            if (tail.isNotEmpty()) {
                val atIdx = head.indexOf('@')
                val typePart = if (atIdx > 0) head.substring(0, atIdx) else head
                if (typePart in KNOWN_IMAGE_TYPES) {
                    val overrideItemId = if (atIdx > 0 && atIdx < head.lastIndex) {
                        head.substring(atIdx + 1).trim().takeIf { it.isNotEmpty() }
                    } else {
                        null
                    }
                    val targetId = overrideItemId ?: defaultItemId
                    if (targetId.isBlank()) return null
                    return ResolvedImageRef(
                        itemId = targetId,
                        imageType = typePart,
                        tag = tail,
                    )
                }
            }
        }
        if (defaultItemId.isBlank()) return null
        return ResolvedImageRef(
            itemId = defaultItemId,
            imageType = defaultImageType,
            tag = trimmed,
        )
    }

    fun posterUrl(
        serverUrl: String,
        itemId: String,
        imageTag: String?,
        widthDp: Float,
        density: Float,
    ): String? {
        val resolved = resolveImageRef(itemId, "Primary", imageTag) ?: return null
        val fillWidth = computeFillWidth(widthDp, density, MAX_POSTER_WIDTH)
        return buildUrl(
            serverUrl = serverUrl,
            itemId = resolved.itemId,
            imageType = resolved.imageType,
            fillWidth = fillWidth,
            quality = DEFAULT_QUALITY,
            tag = resolved.tag,
        )
    }

    fun backdropUrl(
        serverUrl: String,
        itemId: String,
        imageTag: String?,
        widthDp: Float,
        density: Float,
        maxWidthPx: Int = MAX_BACKDROP_WIDTH,
    ): String? {
        val resolved = resolveImageRef(itemId, "Backdrop", imageTag) ?: return null
        val fillWidth = computeFillWidth(widthDp, density, maxWidthPx)
        return buildUrl(
            serverUrl = serverUrl,
            itemId = resolved.itemId,
            imageType = resolved.imageType,
            fillWidth = fillWidth,
            quality = DEFAULT_QUALITY,
            tag = resolved.tag,
        )
    }

    /**
     * Resolves a backdrop image URL, falling back to [fallbackPrimaryTag] with `Primary` imageType
     * (never misrouting a Primary tag to `/Images/Backdrop`) when [backdropTag] is absent.
     */
    fun backdropOrFallbackUrl(
        serverUrl: String,
        itemId: String,
        backdropTag: String?,
        fallbackPrimaryItemId: String? = null,
        fallbackPrimaryTag: String? = null,
        widthDp: Float,
        density: Float,
        maxWidthPx: Int = MAX_BACKDROP_WIDTH,
    ): String? {
        val resolved = resolveImageRef(itemId, "Backdrop", backdropTag)
            ?: resolveImageRef(fallbackPrimaryItemId ?: itemId, "Primary", fallbackPrimaryTag)
            ?: return null
        val fillWidth = computeFillWidth(widthDp, density, maxWidthPx)
        return buildUrl(
            serverUrl = serverUrl,
            itemId = resolved.itemId,
            imageType = resolved.imageType,
            fillWidth = fillWidth,
            quality = DEFAULT_QUALITY,
            tag = resolved.tag,
        )
    }

    fun colorSampleUrl(
        serverUrl: String,
        itemId: String,
        imageTag: String?,
    ): String? {
        val resolved = resolveImageRef(itemId, "Primary", imageTag) ?: return null
        return buildUrl(
            serverUrl = serverUrl,
            itemId = resolved.itemId,
            imageType = resolved.imageType,
            fillWidth = COLOR_SAMPLE_WIDTH,
            quality = 80,
            tag = resolved.tag,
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
        val resolved = resolveImageRef(itemId, "Primary", imageTag) ?: return null
        val base = serverUrl.trimEnd('/')
        return "$base/Items/${resolved.itemId}/Images/${resolved.imageType}?fillWidth=360&quality=85&format=jpg&tag=${resolved.tag}"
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
