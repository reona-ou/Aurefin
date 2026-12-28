package dev.aurefin.feature.detail

import androidx.compose.runtime.Immutable
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.jellyfin.JellyfinChapterMarker
import dev.aurefin.core.jellyfin.JellyfinEpisodeSummary
import dev.aurefin.core.jellyfin.JellyfinItemDetail
import dev.aurefin.core.jellyfin.JellyfinMediaSourceOption
import dev.aurefin.core.jellyfin.JellyfinSeasonSummary
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
data class PlaybackQueueEntry(
    val itemId: String,
    val title: String,
    val subtitle: String? = null,
    val startPositionTicks: Long = 0L,
    val posterUrl: String? = null,
)

@Immutable
data class PlaybackLaunchRequest(
    val itemId: String,
    val title: String,
    val subtitle: String? = null,
    val mediaSourceId: String? = null,
    val audioStreamIndex: Int? = null,
    val subtitleStreamIndex: Int? = null,
    val startPositionTicks: Long = 0L,
    val chapters: ImmutableList<JellyfinChapterMarker> = persistentListOf(),
    val posterUrl: String? = null,
    val episodeQueue: ImmutableList<PlaybackQueueEntry> = persistentListOf(),
    val queueIndex: Int = -1,
)

@Immutable
data class DetailUiState(
    val serverUrl: String = "",
    val seedItem: CachedMediaItem,
    val detail: JellyfinItemDetail? = null,
    val seedColorArgb: Long? = null,
    val selectedSourceIndex: Int = 0,
    val selectedAudioIndex: Int? = null,
    val selectedSubtitleIndex: Int? = null,
    val seasons: ImmutableList<JellyfinSeasonSummary> = persistentListOf(),
    val selectedSeasonId: String? = null,
    val episodes: ImmutableList<JellyfinEpisodeSummary> = persistentListOf(),
    val isLoadingEpisodes: Boolean = false,
    val similarItems: ImmutableList<CachedMediaItem> = persistentListOf(),
    /** Children of a BoxSet or Playlist detail (movies / episodes / series). */
    val childItems: ImmutableList<CachedMediaItem> = persistentListOf(),
    val isLoadingChildren: Boolean = false,
    val isLoading: Boolean = true,
    val isUpdatingUserData: Boolean = false,
    val errorMessage: String? = null,
) {
    val activeSource: JellyfinMediaSourceOption?
        get() = detail?.mediaSources?.getOrNull(selectedSourceIndex)

    val isSeries: Boolean
        get() = (detail?.itemType ?: seedItem.itemType).equals("Series", ignoreCase = true)

    val isEpisode: Boolean
        get() = (detail?.itemType ?: seedItem.itemType).equals("Episode", ignoreCase = true)

    val isBoxSet: Boolean
        get() = (detail?.itemType ?: seedItem.itemType).equals("BoxSet", ignoreCase = true)

    val isPlaylist: Boolean
        get() = (detail?.itemType ?: seedItem.itemType).equals("Playlist", ignoreCase = true)

    /** Collections (`BoxSet`) and playlists render a children strip and support queue playback. */
    val isContainer: Boolean
        get() = isBoxSet || isPlaylist

    /** Series, collections and playlists expose the "Shuffle play" action. */
    val canShuffle: Boolean
        get() = isSeries || isBoxSet || isPlaylist

    val played: Boolean
        get() = detail?.played ?: seedItem.played

    val isFavorite: Boolean
        get() = detail?.isFavorite ?: false

    val progressFraction: Float
        get() = detail?.progressFraction ?: seedItem.progressFraction
}
