package dev.aurefin.core.database

enum class HomeSectionKey(val value: String) {
    HERO("hero"),
    CONTINUE_WATCHING("continue_watching"),
    NEXT_UP("next_up"),
    LATEST("latest"),
}

enum class LibrarySortOrder {
    NAME_ASC,
    NAME_DESC,
    YEAR_DESC,
    YEAR_ASC,
    RATING_DESC,
    DATE_ADDED_DESC,
    RECENTLY_PLAYED_DESC,
    RANDOM,
}

data class CachedSession(
    val serverId: String,
    val serverName: String,
    val serverUrl: String,
    val userId: String,
    val username: String,
    val accessToken: String,
    val deviceId: String,
    val isActive: Boolean,
    val updatedAt: Long,
)

data class CachedLibraryView(
    val id: String,
    val serverId: String,
    val name: String,
    val collectionType: String,
    val imageTag: String?,
    val sortOrder: Int,
)

data class CachedMediaItem(
    val id: String,
    val serverId: String,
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
    val videoResolution: String?,
    val videoRange: String?,
    val audioChannels: String?,
) {
    val progressFraction: Float
        get() = if (runtimeTicks > 0L && playbackPositionTicks > 0L) {
            (playbackPositionTicks.toDouble() / runtimeTicks.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
}

data class PlayerPreferences(
    val autoSkipIntro: Boolean = false,
    val autoSkipOutro: Boolean = false,
    val autoPlayNextEpisode: Boolean = true,
    val subtitleDelaySeconds: Double = 0.0,
    val subtitleScale: Float = 1.0f,
    val subtitleVerticalPosition: Int = 95,
    val subtitleBackgroundAlpha: Float = 0.0f,
    val aspectRatioModeCode: String = "fit",
    val hdrComputePeak: Boolean = false,
    val renderQualityModeCode: String = "fast",
    val transcodeCodecModeCode: String = "auto",
    val transcodeBitrateCode: String = "auto",
)
