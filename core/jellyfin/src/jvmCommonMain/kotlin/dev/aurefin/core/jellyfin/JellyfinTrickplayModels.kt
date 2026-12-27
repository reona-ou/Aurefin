package dev.aurefin.core.jellyfin

import org.jellyfin.sdk.model.api.TrickplayInfoDto
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.math.abs

/**
 * Resolved Trickplay sprite-sheet metadata for a specific media source and width tier.
 *
 * Treated as immutable by Compose compiler via `compose-stability.conf` (`dev.aurefin.core.jellyfin.*`).
 */
data class JellyfinTrickplayInfo(
    val width: Int,
    val height: Int,
    val tileWidth: Int,
    val tileHeight: Int,
    val thumbnailCount: Int,
    val intervalMs: Int,
    val bandwidth: Int = 0,
    val mediaSourceId: String? = null,
) {
    val isValid: Boolean
        get() = width > 0 &&
            height > 0 &&
            tileWidth > 0 &&
            tileHeight > 0 &&
            thumbnailCount > 0 &&
            intervalMs > 0

    val thumbnailsPerTile: Int
        get() = (tileWidth * tileHeight).coerceAtLeast(1)

    val tileCount: Int
        get() = if (!isValid) 0 else ((thumbnailCount - 1) / thumbnailsPerTile) + 1

    /**
     * Computes the sprite-sheet tile index and pixel crop rectangle for [positionMs].
     * Clamps out-of-range positions to `[0, thumbnailCount - 1]`.
     */
    fun frameAt(positionMs: Long): JellyfinTrickplayFrame? {
        if (!isValid) return null
        val safePos = positionMs.coerceAtLeast(0L)
        val rawIndex = safePos / intervalMs.toLong()
        val frameIndex = rawIndex.coerceIn(0L, (thumbnailCount - 1).toLong()).toInt()
        val perTile = thumbnailsPerTile
        val tileIndex = frameIndex / perTile
        val inTileIndex = frameIndex % perTile
        val row = inTileIndex / tileWidth
        val col = inTileIndex % tileWidth
        return JellyfinTrickplayFrame(
            frameIndex = frameIndex,
            tileIndex = tileIndex,
            col = col,
            row = row,
            srcX = col * width,
            srcY = row * height,
            width = width,
            height = height,
        )
    }

    /**
     * Builds the Jellyfin Trickplay sprite-sheet JPEG URL:
     * `/Videos/{itemId}/Trickplay/{width}/{tileIndex}.jpg?mediaSourceId={mediaSourceId}`.
     */
    fun buildTileUrl(
        serverUrl: String,
        itemId: String,
        tileIndex: Int,
        mediaSourceId: String? = this.mediaSourceId,
        accessToken: String? = null,
    ): String {
        val base = serverUrl.trimEnd('/')
        val safeTile = tileIndex.coerceAtLeast(0)
        val params = buildList {
            mediaSourceId?.takeIf { it.isNotBlank() }?.let {
                add("mediaSourceId=${encode(it)}")
            }
            accessToken?.takeIf { it.isNotBlank() }?.let {
                add("api_key=${encode(it)}")
            }
        }
        val query = if (params.isEmpty()) "" else "?${params.joinToString("&")}"
        return "$base/Videos/${encode(itemId)}/Trickplay/$width/$safeTile.jpg$query"
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")
}

/**
 * Exact crop rectangle within a Trickplay sprite-sheet tile for a playback position.
 */
data class JellyfinTrickplayFrame(
    val frameIndex: Int,
    val tileIndex: Int,
    val col: Int,
    val row: Int,
    val srcX: Int,
    val srcY: Int,
    val width: Int,
    val height: Int,
)

/**
 * Resolves `BaseItemDto.trickplay` by selecting the requested `mediaSourceId` (falling back to the
 * first entry when absent) and choosing the width tier closest to [PREFERRED_WIDTH] (320px).
 */
object JellyfinTrickplayResolver {
    const val PREFERRED_WIDTH: Int = 320

    fun resolve(
        trickplayMap: Map<String, Map<String, TrickplayInfoDto>?>?,
        preferredMediaSourceId: String?,
        preferredWidth: Int = PREFERRED_WIDTH,
    ): JellyfinTrickplayInfo? {
        if (trickplayMap.isNullOrEmpty()) return null
        val mapped = trickplayMap.mapNotNull { (sourceId, widthMap) ->
            val validWidths = widthMap?.mapValues { (_, dto) ->
                JellyfinTrickplayInfo(
                    width = dto.width,
                    height = dto.height,
                    tileWidth = dto.tileWidth,
                    tileHeight = dto.tileHeight,
                    thumbnailCount = dto.thumbnailCount,
                    intervalMs = dto.interval,
                    bandwidth = dto.bandwidth,
                    mediaSourceId = sourceId,
                )
            }
            if (validWidths.isNullOrEmpty()) null else sourceId to validWidths
        }.toMap()
        return resolveFromMap(mapped, preferredMediaSourceId, preferredWidth)
    }

    /**
     * Pure resolution helper independent of SDK DTO types (used directly in unit tests).
     */
    fun resolveFromMap(
        entries: Map<String, Map<String, JellyfinTrickplayInfo>>?,
        preferredMediaSourceId: String?,
        preferredWidth: Int = PREFERRED_WIDTH,
    ): JellyfinTrickplayInfo? {
        if (entries.isNullOrEmpty()) return null

        val chosenEntry = preferredMediaSourceId?.takeIf { it.isNotBlank() }?.let { target ->
            entries.entries.firstOrNull { (k, v) -> k == target && v.values.any { it.isValid } }
                ?: entries.entries.firstOrNull { (k, v) -> k.equals(target, ignoreCase = true) && v.values.any { it.isValid } }
        } ?: entries.entries.firstOrNull { (_, v) -> v.values.any { it.isValid } }
            ?: return null

        val sourceId = chosenEntry.key
        val best = chosenEntry.value.values
            .filter { it.isValid }
            .minWithOrNull(
                compareBy<JellyfinTrickplayInfo> { abs(it.width - preferredWidth) }
                    .thenByDescending { it.width },
            )
            ?: return null

        return best.copy(mediaSourceId = sourceId)
    }
}
