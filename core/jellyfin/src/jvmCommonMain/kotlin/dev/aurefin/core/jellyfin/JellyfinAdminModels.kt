package dev.aurefin.core.jellyfin

import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MetadataRefreshMode

/**
 * Supported Jellyfin metadata refresh levels exposed to administrator accounts.
 */
enum class JellyfinMetadataRefreshMode(
    private val labelZh: String,
    private val labelEn: String,
    private val labelJa: String,
    private val descZh: String,
    private val descEn: String,
    private val descJa: String,
    val sdkMode: MetadataRefreshMode,
    val replaceAllMetadata: Boolean,
    val replaceAllImages: Boolean,
) {
    SCAN_MISSING(
        labelZh = "扫描缺失",
        labelEn = "Scan Missing",
        labelJa = "不足分をスキャン",
        descZh = "仅补充服务器中缺失的元数据字段与图片",
        descEn = "Only fill in missing metadata fields and images on the server",
        descJa = "不足しているメタデータと画像のみを補完します",
        sdkMode = MetadataRefreshMode.DEFAULT,
        replaceAllMetadata = false,
        replaceAllImages = false,
    ),
    REPLACE_ALL(
        labelZh = "替换全部元数据",
        labelEn = "Replace All Metadata",
        labelJa = "すべてのメタデータを置換",
        descZh = "重新从刮削器拉取并覆盖标题、简介、演职员等字段",
        descEn = "Re-fetch and overwrite titles, overviews, cast, and metadata fields",
        descJa = "タイトル・あらすじ・キャストなどのメタデータを再取得して上書きします",
        sdkMode = MetadataRefreshMode.FULL_REFRESH,
        replaceAllMetadata = true,
        replaceAllImages = false,
    ),
    REPLACE_WITH_IMAGES(
        labelZh = "替换元数据与图片",
        labelEn = "Replace Metadata & Images",
        labelJa = "メタデータと画像を置換",
        descZh = "重新拉取全部元数据并替换海报、背景图等媒体图片",
        descEn = "Re-fetch all metadata and replace posters, backdrops, and artwork",
        descJa = "すべてのメタデータを再取得し、ポスターや背景画像も置き換えます",
        sdkMode = MetadataRefreshMode.FULL_REFRESH,
        replaceAllMetadata = true,
        replaceAllImages = true,
    );

    val displayLabel: String
        get() = JellyfinI18n.pick(labelZh, labelEn, labelJa)

    val description: String
        get() = JellyfinI18n.pick(descZh, descEn, descJa)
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
