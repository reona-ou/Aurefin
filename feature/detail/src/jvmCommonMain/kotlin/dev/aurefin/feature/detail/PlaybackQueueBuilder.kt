package dev.aurefin.feature.detail

import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.image.JellyfinImageUrlBuilder
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import kotlinx.collections.immutable.toImmutableList

const val SHUFFLE_QUEUE_LIMIT: Int = 50
const val CONTAINER_ITEMS_LIMIT: Int = 200

/** Formats a queue entry title: episodes become `Series · SxxEyy Name`, others just the name. */
fun queueEntryTitle(item: JellyfinMediaSummary): String {
    if (!item.itemType.equals("Episode", ignoreCase = true)) return item.name
    val code = formatEpisodeCode(item.seasonNumber, item.episodeNumber)
    val series = item.seriesName?.takeIf { it.isNotBlank() }
    val tail = listOfNotNull(code.takeIf { it.isNotBlank() }, item.name).joinToString(" ")
    return if (series != null) "$series · $tail".trim() else tail
}

private fun isPlayableQueueItem(type: String): Boolean =
    type.equals("Movie", ignoreCase = true) ||
        type.equals("Episode", ignoreCase = true) ||
        type.equals("Video", ignoreCase = true)

/**
 * Builds a [PlaybackLaunchRequest] carrying the full playable queue (movies / episodes / videos)
 * from ordered [items]. When [shuffle] is true the list is shuffled locally first.
 * Returns null when there is nothing playable.
 */
fun buildQueueLaunchRequest(
    serverUrl: String,
    items: List<JellyfinMediaSummary>,
    shuffle: Boolean = false,
): PlaybackLaunchRequest? {
    val playable = items.filter { isPlayableQueueItem(it.itemType) }.let { if (shuffle) it.shuffled() else it }
    if (playable.isEmpty()) return null
    val entries = playable.map { item ->
        PlaybackQueueEntry(
            itemId = item.id,
            title = queueEntryTitle(item),
            subtitle = item.seriesName?.takeIf { it.isNotBlank() && !item.itemType.equals("Episode", ignoreCase = true) },
            startPositionTicks = item.playbackPositionTicks,
            posterUrl = JellyfinImageUrlBuilder.smtcThumbnailUrl(serverUrl, item.id, item.primaryImageTag),
        )
    }.toImmutableList()
    val first = playable.first()
    return PlaybackLaunchRequest(
        itemId = first.id,
        title = entries.first().title,
        subtitle = entries.first().subtitle,
        startPositionTicks = first.playbackPositionTicks,
        posterUrl = entries.first().posterUrl,
        episodeQueue = entries,
        queueIndex = 0,
    )
}

/**
 * Shuffle launch request for results already randomized by Jellyfin (`SortBy=Random`) or a
 * locally shuffled playlist.
 */
fun buildShuffleLaunchRequest(
    serverUrl: String,
    items: List<JellyfinMediaSummary>,
): PlaybackLaunchRequest? = buildQueueLaunchRequest(serverUrl, items, shuffle = false)

/** Ordered queue-play request for BoxSet / Playlist / library cached children. */
fun buildContainerLaunchRequest(
    serverUrl: String,
    items: List<CachedMediaItem>,
): PlaybackLaunchRequest? = buildQueueLaunchRequest(
    serverUrl = serverUrl,
    items = items.map { it.toQueueSummary() },
    shuffle = false,
)

private fun CachedMediaItem.toQueueSummary(): JellyfinMediaSummary = JellyfinMediaSummary(
    id = id,
    parentId = parentId,
    itemType = itemType,
    name = name,
    seriesName = seriesName,
    seriesId = seriesId,
    seasonNumber = seasonNumber,
    episodeNumber = episodeNumber,
    productionYear = productionYear,
    communityRating = communityRating,
    officialRating = officialRating,
    runtimeTicks = runtimeTicks,
    playbackPositionTicks = playbackPositionTicks,
    played = played,
    primaryImageTag = primaryImageTag,
    backdropImageTag = backdropImageTag,
    backdropItemId = backdropItemId,
)
