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
    val pinHash: String? = null,
    val pinLockTimeoutMinutes: Int = 0,
) {
    val hasPinLock: Boolean
        get() = !pinHash.isNullOrBlank()
}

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
)

enum class OfflineDownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
    ;

    companion object {
        fun fromName(raw: String?): OfflineDownloadStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: QUEUED
    }
}

data class OfflineDownloadRecord(
    val serverId: String,
    val userId: String,
    val itemId: String,
    val seriesId: String? = null,
    val seasonId: String? = null,
    val title: String,
    val subtitle: String? = null,
    val status: OfflineDownloadStatus = OfflineDownloadStatus.QUEUED,
    val progress: Float = 0f,
    val fileSizeBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val localMediaPath: String? = null,
    val localSubtitlePathsJson: String = "[]",
    val mediaSourceJson: String? = null,
    val chaptersJson: String? = null,
    val segmentsJson: String? = null,
    val errorMessage: String? = null,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L,
)

enum class PendingSyncActionType {
    PROGRESS,
    PLAYED,
    FAVORITE,
    ;

    companion object {
        fun fromName(raw: String?): PendingSyncActionType =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PROGRESS
    }
}

data class PendingPlaybackSyncRecord(
    val id: Long = 0L,
    val serverId: String,
    val userId: String,
    val itemId: String,
    val actionType: PendingSyncActionType,
    val positionTicks: Long = 0L,
    val played: Boolean? = null,
    val isFavorite: Boolean? = null,
    val recordedAt: Long = 0L,
)
