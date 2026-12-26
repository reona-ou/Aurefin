package dev.aurefin.core.player

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MpvTrackParserTest {
    @Test
    fun `parses audio and ASS subtitle tracks from libmpv track-list json`() {
        val sampleJson = """
            [
              {"id":1,"type":"video","codec":"hevc","selected":true},
              {"id":1,"type":"audio","title":"Japanese TrueHD","lang":"jpn","codec":"truehd","demux-channel-count":8,"default":true,"selected":true},
              {"id":2,"type":"audio","lang":"eng","codec":"eac3","demux-channel-count":6,"selected":false},
              {"id":1,"type":"sub","title":"简日双语特效","lang":"chi","codec":"ass","default":true,"selected":true},
              {"id":2,"type":"sub","title":"English SDH","lang":"eng","codec":"subrip","external":true,"selected":false}
            ]
        """.trimIndent()

        val parsed = MpvTrackParser.parseTrackList(sampleJson)
        assertEquals(2, parsed.audioTracks.size)
        assertEquals(2, parsed.subtitleTracks.size)
        assertEquals(1, parsed.activeAudioId)
        assertEquals(1, parsed.activeSubtitleId)

        val firstAudio = parsed.audioTracks.first()
        assertEquals(8, firstAudio.channels)
        assertTrue(firstAudio.title.contains("7.1"))
        assertTrue(firstAudio.isSelected)

        val assSub = parsed.subtitleTracks[0]
        assertTrue(assSub.isAssOrSsa)
        assertFalse(assSub.isExternal)

        val extSub = parsed.subtitleTracks[1]
        assertFalse(extSub.isAssOrSsa)
        assertTrue(extSub.isExternal)
    }

    @Test
    fun `handles malformed or empty json safely`() {
        val empty = MpvTrackParser.parseTrackList("")
        assertTrue(empty.audioTracks.isEmpty())
        assertTrue(empty.subtitleTracks.isEmpty())

        val invalid = MpvTrackParser.parseTrackList("{not-valid")
        assertTrue(invalid.audioTracks.isEmpty())
    }
}
