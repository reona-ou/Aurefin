package dev.aurefin.core.player

import kotlinx.collections.immutable.toImmutableList
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class RawMpvTrack(
    val id: Int = 0,
    val type: String = "",
    val title: String? = null,
    val lang: String? = null,
    val codec: String? = null,
    @SerialName("demux-channel-count")
    val demuxChannelCount: Int? = null,
    val default: Boolean = false,
    val forced: Boolean = false,
    val external: Boolean = false,
    val selected: Boolean = false,
)

/**
 * Parses libmpv's JSON `track-list` property into immutable audio & subtitle track lists.
 */
object MpvTrackParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parseTrackList(rawJson: String?): PlayerTrackState {
        if (rawJson.isNullOrBlank()) return PlayerTrackState()
        val parsed = runCatching {
            json.decodeFromString<List<RawMpvTrack>>(rawJson)
        }.getOrElse { return PlayerTrackState() }

        val audio = mutableListOf<PlayerTrack>()
        val subs = mutableListOf<PlayerTrack>()
        var activeAudioId: Int? = null
        var activeSubId: Int? = null

        for (raw in parsed) {
            when (raw.type.lowercase()) {
                "audio" -> {
                    val track = raw.toPlayerTrack(PlayerTrackType.AUDIO)
                    audio += track
                    if (raw.selected) activeAudioId = raw.id
                }

                "sub" -> {
                    val track = raw.toPlayerTrack(PlayerTrackType.SUBTITLE)
                    subs += track
                    if (raw.selected) activeSubId = raw.id
                }
            }
        }

        return PlayerTrackState(
            audioTracks = audio.toImmutableList(),
            subtitleTracks = subs.toImmutableList(),
            activeAudioId = activeAudioId,
            activeSubtitleId = activeSubId,
        )
    }

    private fun RawMpvTrack.toPlayerTrack(trackType: PlayerTrackType): PlayerTrack {
        val displayTitle = buildString {
            val cleanTitle = title?.trim().orEmpty()
            val cleanLang = lang?.trim()?.uppercase().orEmpty()
            when {
                cleanTitle.isNotEmpty() -> append(cleanTitle)
                cleanLang.isNotEmpty() -> append(cleanLang)
                else -> append(if (trackType == PlayerTrackType.AUDIO) "音轨 #$id" else "字幕 #$id")
            }
            if (cleanTitle.isNotEmpty() && cleanLang.isNotEmpty() && !cleanTitle.contains(cleanLang, ignoreCase = true)) {
                append(" · ")
                append(cleanLang)
            }
            val cleanCodec = codec?.trim()?.uppercase().orEmpty()
            if (cleanCodec.isNotEmpty()) {
                append(" (")
                append(cleanCodec)
                if (trackType == PlayerTrackType.AUDIO && demuxChannelCount != null && demuxChannelCount > 0) {
                    append(" ")
                    append(formatChannels(demuxChannelCount))
                }
                append(")")
            }
        }

        return PlayerTrack(
            id = id,
            type = trackType,
            title = displayTitle,
            language = lang?.trim()?.takeIf { it.isNotEmpty() },
            codec = codec?.trim()?.takeIf { it.isNotEmpty() },
            channels = demuxChannelCount,
            isDefault = default,
            isForced = forced,
            isExternal = external,
            isSelected = selected,
        )
    }

    private fun formatChannels(count: Int): String = when (count) {
        1 -> "1.0"
        2 -> "2.0"
        6 -> "5.1"
        8 -> "7.1"
        else -> "${count}ch"
    }
}
