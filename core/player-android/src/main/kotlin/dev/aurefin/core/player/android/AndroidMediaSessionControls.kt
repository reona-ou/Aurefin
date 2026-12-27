package dev.aurefin.core.player.android

import android.content.Context
import androidx.media3.session.MediaSession
import dev.aurefin.core.player.SmtcCommand
import dev.aurefin.core.player.SmtcMetadata
import dev.aurefin.core.player.SmtcPlaybackState
import dev.aurefin.core.player.SmtcTimeline
import dev.aurefin.core.player.SystemMediaControls

/**
 * Android `MediaSession` implementation of [SystemMediaControls] for Bluetooth headsets,
 * notification controls, and TV remote media buttons.
 */
class AndroidMediaSessionControls(
    private val appContext: Context,
    private val media3Controller: Media3PlayerController,
) : SystemMediaControls {

    override val isSupported: Boolean = true

    private var mediaSession: MediaSession? = null

    override fun attach(ownerHwnd: Long, onCommand: (SmtcCommand) -> Unit) {
        val player = media3Controller.underlyingPlayer() ?: return
        if (mediaSession != null) return
        runCatching {
            mediaSession = MediaSession.Builder(appContext, player)
                .setId("aurefin_playback")
                .build()
        }
    }

    override fun updateMetadata(metadata: SmtcMetadata) = Unit

    override fun updatePlaybackState(state: SmtcPlaybackState) = Unit

    override fun updateTimeline(timeline: SmtcTimeline, force: Boolean) = Unit

    override fun clear() {
        runCatching { mediaSession?.release() }
        mediaSession = null
    }

    override fun close() {
        clear()
    }
}
