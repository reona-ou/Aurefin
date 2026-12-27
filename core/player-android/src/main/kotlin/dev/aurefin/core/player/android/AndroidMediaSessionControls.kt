package dev.aurefin.core.player.android

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.MediaMetadata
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

    private val mainHandler = Handler(Looper.getMainLooper())
    private var mediaSession: MediaSession? = null

    override fun attach(ownerHwnd: Long, onCommand: (SmtcCommand) -> Unit) {
        mainHandler.post {
            val player = media3Controller.underlyingPlayer() ?: return@post
            if (mediaSession != null) return@post
            runCatching {
                mediaSession = MediaSession.Builder(appContext, player)
                    .setId("aurefin_playback")
                    .build()
            }
        }
    }

    override fun updateMetadata(metadata: SmtcMetadata) {
        val builder = MediaMetadata.Builder()
            .setTitle(metadata.title)
            .setDisplayTitle(metadata.title)
            .setSubtitle(metadata.subtitle)
            .setArtist(metadata.subtitle)
        metadata.thumbnailUrl
            ?.takeIf { it.isNotBlank() }
            ?.let { url -> runCatching { builder.setArtworkUri(Uri.parse(url)) } }
        val built = builder.build()
        media3Controller.setPendingMediaMetadata(built)
        mainHandler.post {
            val player = media3Controller.underlyingPlayer() ?: return@post
            runCatching {
                player.playlistMetadata = built
            }
        }
    }

    override fun updatePlaybackState(state: SmtcPlaybackState) = Unit

    override fun updateTimeline(timeline: SmtcTimeline, force: Boolean) = Unit

    override fun clear() {
        mainHandler.post {
            runCatching { mediaSession?.release() }
            mediaSession = null
        }
    }

    override fun close() {
        clear()
    }
}
