package dev.aurefin.feature.detail

import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.image.JellyfinImageUrlBuilder
import dev.aurefin.core.jellyfin.JellyfinMediaSummary
import kotlinx.collections.immutable.toImmutableList

const val SHUFFLE_QUEUE_LIMIT: Int = 50
const val CONTAINER_ITEMS_LIMIT: Int = 200

private val EpisodeTitleSeparatorChars = charArrayOf(' ', '\t', '\u3000', '·', '-', '–', '—', ':', '：', '|', '/', '\\')

private fun buildFlexiblePrefixRegex(prefix: String): Regex {
    val body = buildString {
        var i = 0
        while (i < prefix.length) {
            val ch = prefix[i]
            when {
                ch.isWhitespace() || ch == '\u3000' -> {
                    append("\\s+")
                    while (i + 1 < prefix.length && (prefix[i + 1].isWhitespace() || prefix[i + 1] == '\u3000')) {
                        i++
                    }
                }
                ch == ':' || ch == '：' -> append("[:：]")
                else -> append(Regex.escape(ch.toString()))
            }
            i++
        }
    }
    return Regex("^$body(?=$|[\\s\\u3000·\\-–—:：|/\\\\])", RegexOption.IGNORE_CASE)
}

/**
 * Formats an episode label (`SxxEyy Title` or `SxxEyy`) without duplicating the series name or
 * episode code when servers (e.g. Jellyfin 12.4+) already embed them inside [episodeName].
 */
internal fun formatEpisodeSubtitle(
    seriesName: String?,
    seasonNumber: Int?,
    episodeNumber: Int?,
    episodeName: String,
): String {
    val code = formatEpisodeCode(seasonNumber, episodeNumber)
    val rawName = episodeName.trim()
    var remainder = rawName

    val series = seriesName?.trim().orEmpty()
    if (series.isNotEmpty()) {
        val seriesRegex = buildFlexiblePrefixRegex(series)
        if (seriesRegex.containsMatchIn(remainder)) {
            remainder = seriesRegex.replaceFirst(remainder, "")
                .trimStart { it in EpisodeTitleSeparatorChars }
        }
    }

    if (code.isNotEmpty()) {
        val codeRegex = Regex("^${Regex.escape(code)}(?=$|[\\s\\u3000·\\-–—:：|/\\\\])", RegexOption.IGNORE_CASE)
        if (codeRegex.containsMatchIn(remainder)) {
            remainder = codeRegex.replaceFirst(remainder, "")
                .trimStart { it in EpisodeTitleSeparatorChars }
        }
    }

    return listOfNotNull(code.takeIf { it.isNotBlank() }, remainder.takeIf { it.isNotBlank() })
        .joinToString(" ")
        .ifBlank { rawName }
}

/**
 * Formats a full episode display title (`Series · SxxEyy Title` or `Series · SxxEyy`) without
 * repeating series title or episode code already present in [episodeName].
 */
internal fun formatEpisodeDisplayTitle(
    seriesName: String?,
    seasonNumber: Int?,
    episodeNumber: Int?,
    episodeName: String,
): String {
    val series = seriesName?.trim().orEmpty()
    val epLabel = formatEpisodeSubtitle(series, seasonNumber, episodeNumber, episodeName)
    return if (series.isNotEmpty()) {
        if (epLabel.isNotBlank()) "$series · $epLabel" else series
    } else {
        epLabel
    }
}

/** Formats a queue entry title: episodes become `Series · SxxEyy Name`, others just the name. */
fun queueEntryTitle(item: JellyfinMediaSummary): String {
    if (!item.itemType.equals("Episode", ignoreCase = true)) return item.name
    return formatEpisodeDisplayTitle(
        seriesName = item.seriesName,
        seasonNumber = item.seasonNumber,
        episodeNumber = item.episodeNumber,
        episodeName = item.name,
    )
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
