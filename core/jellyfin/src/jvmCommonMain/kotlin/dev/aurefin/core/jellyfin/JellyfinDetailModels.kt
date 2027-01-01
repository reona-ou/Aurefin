package dev.aurefin.core.jellyfin

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

data class JellyfinStreamTrack(
    val index: Int,
    val title: String,
    val language: String?,
    val codec: String?,
    val channels: String?,
    val isDefault: Boolean,
    val isForced: Boolean,
    val isExternal: Boolean,
    val bitRateBps: Long? = null,
)

data class JellyfinMediaSourceOption(
    val id: String,
    val name: String,
    val container: String?,
    val bitrateMbps: Double?,
    val videoResolution: String?,
    val videoRange: String?,
    val videoCodec: String?,
    val audioSummary: String?,
    val hasAssSubtitle: Boolean,
    val audioTracks: ImmutableList<JellyfinStreamTrack> = persistentListOf(),
    val subtitleTracks: ImmutableList<JellyfinStreamTrack> = persistentListOf(),
    val defaultAudioIndex: Int? = null,
    val defaultSubtitleIndex: Int? = null,
)

data class JellyfinPersonSummary(
    val id: String,
    val name: String,
    val role: String?,
    val type: String,
    val primaryImageTag: String?,
)

data class JellyfinSeasonSummary(
    val id: String,
    val name: String,
    val seasonNumber: Int?,
    val episodeCount: Int?,
    val primaryImageTag: String?,
)

data class JellyfinEpisodeSummary(
    val id: String,
    val seriesId: String?,
    val seasonId: String?,
    val seasonNumber: Int?,
    val episodeNumber: Int?,
    val name: String,
    val overview: String?,
    val runtimeTicks: Long,
    val playbackPositionTicks: Long,
    val played: Boolean,
    val primaryImageTag: String?,
) {
    val progressFraction: Float
        get() = if (runtimeTicks > 0L && playbackPositionTicks > 0L) {
            (playbackPositionTicks.toDouble() / runtimeTicks.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
}

data class JellyfinItemDetail(
    val id: String,
    val itemType: String,
    val name: String,
    val originalTitle: String?,
    val seriesId: String?,
    val seriesName: String?,
    val seasonId: String? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val tagline: String?,
    val overview: String?,
    val productionYear: Int?,
    val communityRating: Double?,
    val criticRating: Int?,
    val officialRating: String?,
    val runtimeTicks: Long,
    val playbackPositionTicks: Long,
    val played: Boolean,
    val isFavorite: Boolean,
    val primaryImageTag: String?,
    val backdropImageTag: String?,
    val backdropItemId: String?,
    val genres: ImmutableList<String> = persistentListOf(),
    val people: ImmutableList<JellyfinPersonSummary> = persistentListOf(),
    val mediaSources: ImmutableList<JellyfinMediaSourceOption> = persistentListOf(),
    val chapters: ImmutableList<JellyfinChapterMarker> = persistentListOf(),
) {
    val progressFraction: Float
        get() = if (runtimeTicks > 0L && playbackPositionTicks > 0L) {
            (playbackPositionTicks.toDouble() / runtimeTicks.toDouble()).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
}
