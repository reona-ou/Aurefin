package dev.aurefin.feature.player

import androidx.compose.runtime.Immutable
import dev.aurefin.core.designsystem.InputMode
import dev.aurefin.core.jellyfin.ClientHardwareDecodeCapabilities
import dev.aurefin.core.jellyfin.JellyfinChapterMarker
import dev.aurefin.core.jellyfin.JellyfinMediaSegment
import dev.aurefin.core.jellyfin.JellyfinPlaybackPlan
import dev.aurefin.core.jellyfin.PlaybackBitrateLimit
import dev.aurefin.core.jellyfin.PlaybackCodecPreference
import dev.aurefin.core.jellyfin.PlaybackQualityPreset
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
data class PlayerQueueEntry(
    val itemId: String,
    val title: String,
    val subtitle: String? = null,
    val startPositionTicks: Long = 0L,
    val posterUrl: String? = null,
)

@Immutable
data class PlayerLaunchInput(
    val itemId: String,
    val title: String,
    val subtitle: String? = null,
    val mediaSourceId: String? = null,
    val audioStreamIndex: Int? = null,
    val subtitleStreamIndex: Int? = null,
    val startPositionTicks: Long = 0L,
    val chapters: ImmutableList<JellyfinChapterMarker> = persistentListOf(),
    val posterUrl: String? = null,
    val episodeQueue: ImmutableList<PlayerQueueEntry> = persistentListOf(),
    val currentQueueIndex: Int = -1,
)

enum class PlayerDrawerTab {
    TRACKS,
    CHAPTERS,
    QUEUE,
    SETTINGS,
}

@Immutable
data class OverlayHostBounds(
    val x: Int = 0,
    val y: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    val isVisible: Boolean = false,
)

/**
 * State handed to the platform OSD host slot ([dev.aurefin.shared.AurefinPlatformHost.OsdHost]).
 * Shared across platforms: desktop renders it inside a transparent overlay window, Android can
 * render the same OSD composable directly on top of its video surface.
 */
@Immutable
data class PlayerOsdHostState(
    val controller: PlayerSessionController,
    val bounds: OverlayHostBounds,
    val visible: Boolean,
    val clickThrough: Boolean,
    val inputMode: InputMode,
    val touchGestureEngine: PlayerTouchGestureEngine,
    val isFullscreen: Boolean,
    val onToggleFullscreen: () -> Unit,
    val onBack: () -> Unit,
    val useNativePassiveOsd: Boolean = false,
)

@Immutable
data class PlayerUiState(
    val launch: PlayerLaunchInput,
    val isLoadingPlan: Boolean = true,
    val plan: JellyfinPlaybackPlan? = null,
    val chapters: ImmutableList<JellyfinChapterMarker> = persistentListOf(),
    val mediaSegments: ImmutableList<JellyfinMediaSegment> = persistentListOf(),
    val activeSegment: JellyfinMediaSegment? = null,
    val autoSkipIntro: Boolean = false,
    val autoSkipOutro: Boolean = false,
    val autoPlayNextEpisode: Boolean = true,
    val prefsLoaded: Boolean = false,
    val nextEpisodeCountdownSeconds: Int? = null,
    val errorMessage: String? = null,
    val osdVisible: Boolean = true,
    val showStatsOverlay: Boolean = false,
    val showShortcutsHelp: Boolean = false,
    val activeDrawer: PlayerDrawerTab? = null,
    val isScrubbing: Boolean = false,
    val isScreenLocked: Boolean = false,
    val lockUnlockButtonVisible: Boolean = false,
    val gestureHud: PlayerGestureHud? = null,
    val toastMessage: String? = null,
    val qualityPreset: PlaybackQualityPreset = PlaybackQualityPreset.AUTO_HARDWARE,
    val codecPreference: PlaybackCodecPreference = PlaybackCodecPreference.AUTO,
    val bitrateLimit: PlaybackBitrateLimit = PlaybackBitrateLimit.AUTO,
    val hardwareCapabilities: ClientHardwareDecodeCapabilities = ClientHardwareDecodeCapabilities(),
    val hardwareCapabilitiesSummary: String = "",
) {
    val hasPreviousEpisode: Boolean
        get() = launch.currentQueueIndex > 0 && launch.episodeQueue.size > 1

    val hasNextEpisode: Boolean
        get() = launch.currentQueueIndex >= 0 && launch.currentQueueIndex < launch.episodeQueue.lastIndex

    val nextEpisodeTitle: String?
        get() = if (hasNextEpisode) launch.episodeQueue[launch.currentQueueIndex + 1].title else null
}
