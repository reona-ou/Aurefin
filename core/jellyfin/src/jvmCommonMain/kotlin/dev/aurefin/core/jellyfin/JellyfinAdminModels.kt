package dev.aurefin.core.jellyfin

import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MetadataRefreshMode

/**
 * Supported Jellyfin metadata refresh levels exposed to administrator accounts.
 */
enum class JellyfinMetadataRefreshMode(
    val displayLabel: String,
    val description: String,
    val sdkMode: MetadataRefreshMode,
    val replaceAllMetadata: Boolean,
    val replaceAllImages: Boolean,
) {
    SCAN_MISSING(
        displayLabel = "扫描缺失",
        description = "仅补充服务器中缺失的元数据字段与图片",
        sdkMode = MetadataRefreshMode.DEFAULT,
        replaceAllMetadata = false,
        replaceAllImages = false,
    ),
    REPLACE_ALL(
        displayLabel = "替换全部元数据",
        description = "重新从刮削器拉取并覆盖标题、简介、演职员等字段",
        sdkMode = MetadataRefreshMode.FULL_REFRESH,
        replaceAllMetadata = true,
        replaceAllImages = false,
    ),
    REPLACE_WITH_IMAGES(
        displayLabel = "替换元数据与图片",
        description = "重新拉取全部元数据并替换海报、背景图等媒体图片",
        sdkMode = MetadataRefreshMode.FULL_REFRESH,
        replaceAllMetadata = true,
        replaceAllImages = true,
    ),
}

/**
 * Editable subset of metadata fields for an item.
 * Any `null` property means "leave the existing server value untouched".
 */
data class JellyfinMetadataPatch(
    val name: String? = null,
    val originalTitle: String? = null,
    val overview: String? = null,
    val productionYear: Int? = null,
    val officialRating: String? = null,
    val tags: List<String>? = null,
) {
    /**
     * Merges only non-null patch fields onto a full server [BaseItemDto] so untouched server fields
     * (genres, people, studios, providerIds, chapters, etc.) are never accidentally wiped.
     */
    fun applyTo(dto: BaseItemDto): BaseItemDto = dto.copy(
        name = name ?: dto.name,
        originalTitle = originalTitle ?: dto.originalTitle,
        overview = overview ?: dto.overview,
        productionYear = productionYear ?: dto.productionYear,
        officialRating = officialRating ?: dto.officialRating,
        tags = tags ?: dto.tags,
    )
}

/**
 * Lightweight snapshot of editable metadata fields (also enables pure unit testing of
 * [mergeMetadataPatch] without instantiating a full SDK [BaseItemDto]).
 */
data class JellyfinMetadataSnapshot(
    val name: String = "",
    val originalTitle: String = "",
    val overview: String = "",
    val productionYear: Int? = null,
    val officialRating: String = "",
    val tags: List<String> = emptyList(),
    val genres: List<String> = emptyList(),
)

/**
 * Applies [patch] to [existing] while strictly preserving every untouched field (including
 * non-editable fields such as [JellyfinMetadataSnapshot.genres]).
 */
fun mergeMetadataPatch(
    existing: JellyfinMetadataSnapshot,
    patch: JellyfinMetadataPatch,
): JellyfinMetadataSnapshot = existing.copy(
    name = patch.name ?: existing.name,
    originalTitle = patch.originalTitle ?: existing.originalTitle,
    overview = patch.overview ?: existing.overview,
    productionYear = patch.productionYear ?: existing.productionYear,
    officialRating = patch.officialRating ?: existing.officialRating,
    tags = patch.tags ?: existing.tags,
)

/**
 * Per-session cache for `Policy.isAdministrator` checks keyed by `(serverId, userId)`.
 */
class JellyfinAdminGateCache {
    private val lock = Any()
    private val cache = mutableMapOf<String, Boolean>()

    fun get(serverId: String, userId: String): Boolean? = synchronized(lock) {
        cache["$serverId:$userId"]
    }

    fun put(serverId: String, userId: String, isAdmin: Boolean) {
        synchronized(lock) {
            cache["$serverId:$userId"] = isAdmin
        }
    }

    fun clear() {
        synchronized(lock) {
            cache.clear()
        }
    }
}
