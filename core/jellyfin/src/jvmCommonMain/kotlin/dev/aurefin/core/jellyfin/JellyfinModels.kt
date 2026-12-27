package dev.aurefin.core.jellyfin

import kotlinx.collections.immutable.ImmutableList

data class DiscoveredServer(
    val id: String,
    val name: String,
    val url: String,
    val version: String? = null,
    val quickConnectEnabled: Boolean = false,
)

data class JellyfinAuthSession(
    val serverId: String,
    val serverName: String,
    val serverUrl: String,
    val userId: String,
    val username: String,
    val accessToken: String,
    val deviceId: String,
)

data class QuickConnectChallenge(
    val secret: String,
    val code: String,
    val authenticated: Boolean,
)

data class JellyfinLibrarySummary(
    val id: String,
    val name: String,
    val collectionType: String,
    val imageTag: String?,
)

data class JellyfinMediaSummary(
    val id: String,
    val parentId: String?,
    val itemType: String,
    val name: String,
    val seriesName: String?,
    val seriesId: String?,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val productionYear: Int?,
    val communityRating: Double?,
    val officialRating: String?,
    val runtimeTicks: Long,
    val playbackPositionTicks: Long,
    val played: Boolean,
    val primaryImageTag: String?,
    val backdropImageTag: String?,
    val backdropItemId: String?,
)

data class JellyfinPageResult(
    val items: ImmutableList<JellyfinMediaSummary>,
    val totalRecordCount: Int,
)

enum class JellyfinSortMode {
    NAME_ASC,
    DATE_ADDED_DESC,
    PREMIERE_YEAR_DESC,
    COMMUNITY_RATING_DESC,
}

/** Item families aggregated by the Favorites page (each maps to a Jellyfin `BaseItemKind`). */
enum class JellyfinFavoriteItemType {
    MOVIE,
    SERIES,
    EPISODE,
}
