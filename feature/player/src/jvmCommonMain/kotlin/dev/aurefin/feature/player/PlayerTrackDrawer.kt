package dev.aurefin.feature.player

import dev.aurefin.core.designsystem.AurefinStringsRuntime
import dev.aurefin.core.designsystem.aurefinStrings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import dev.aurefin.core.designsystem.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurefin.core.designsystem.AurefinExpressiveChip
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinMediaBadge
import dev.aurefin.core.designsystem.AurefinMotion
import dev.aurefin.core.designsystem.LocalInputMode
import dev.aurefin.core.designsystem.rememberMouseOnlyHoverState
import dev.aurefin.core.designsystem.drawInsetRoundedBorder
import dev.aurefin.core.designsystem.drawRoundedFill
import dev.aurefin.core.designsystem.expressiveInteractiveScale
import dev.aurefin.core.designsystem.expressivePointerHand
import dev.aurefin.core.designsystem.smoothDesktopVerticalScroll
import dev.aurefin.core.jellyfin.ClientHardwareDecodeCapabilities
import dev.aurefin.core.jellyfin.JellyfinChapterMarker
import dev.aurefin.core.jellyfin.JellyfinPlaybackPlan
import dev.aurefin.core.jellyfin.PlaybackBitrateLimit
import dev.aurefin.core.jellyfin.PlaybackCodecPreference
import dev.aurefin.core.jellyfin.PlaybackQualityPreset
import dev.aurefin.core.player.DesktopRenderQualityMode
import dev.aurefin.core.player.HardwareDecodeMode
import dev.aurefin.core.player.PlayerEngineState
import dev.aurefin.core.player.PlayerTrack
import dev.aurefin.core.player.PlayerTrackState
import dev.aurefin.core.player.SubtitleStyle
import dev.aurefin.core.player.VideoAspectMode
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import java.util.Locale
import kotlin.math.abs

/**
 * Side tonal drawer (DESIGN_M3E.md #13):
 * Large rounded tonal container (zero blur) for switching audio tracks, embedded/external ASS
 * subtitles, playback speed, and hardware decoding diagnostics.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayerTrackDrawer(
    activeTab: PlayerDrawerTab,
    mpvState: PlayerEngineState,
    trackState: PlayerTrackState,
    plan: JellyfinPlaybackPlan?,
    chapters: ImmutableList<JellyfinChapterMarker> = persistentListOf(),
    episodeQueue: ImmutableList<PlayerQueueEntry> = persistentListOf(),
    currentQueueIndex: Int = -1,
    qualityPreset: PlaybackQualityPreset = PlaybackQualityPreset.AUTO_HARDWARE,
    codecPreference: PlaybackCodecPreference = PlaybackCodecPreference.AUTO,
    bitrateLimit: PlaybackBitrateLimit = PlaybackBitrateLimit.AUTO,
    hardwareCapabilities: ClientHardwareDecodeCapabilities = ClientHardwareDecodeCapabilities(),
    hardwareCapabilitiesSummary: String = "",
    autoSkipIntro: Boolean = false,
    autoSkipOutro: Boolean = false,
    autoPlayNextEpisode: Boolean = true,
    onSelectTab: (PlayerDrawerTab) -> Unit,
    onSelectAudio: (Int) -> Unit,
    onSelectSubtitle: (Int?) -> Unit,
    onAdjustSubtitleDelay: (Double) -> Unit = {},
    onResetSubtitleDelay: () -> Unit = {},
    onApplySubtitleStyle: (SubtitleStyle, String) -> Unit = { _, _ -> },
    onLoadLocalSubtitle: () -> Unit = {},
    onSeekToChapter: (Double) -> Unit = {},
    onJumpToQueueIndex: (Int) -> Unit = {},
    onSelectSpeed: (Double) -> Unit,
    onSelectAspectRatio: (VideoAspectMode) -> Unit = {},
    onSelectQualityPreset: (PlaybackQualityPreset) -> Unit = {},
    onSelectCodecPreference: (PlaybackCodecPreference) -> Unit = {},
    onSelectBitrateLimit: (PlaybackBitrateLimit) -> Unit = {},
    onResetTranscodeAuto: () -> Unit = {},
    onSelectHwdec: (HardwareDecodeMode) -> Unit,
    onSelectRenderQuality: (DesktopRenderQualityMode) -> Unit = {},
    onToggleHdrComputePeak: () -> Unit = {},
    onToggleLoudnessBoost: () -> Unit,
    onToggleAutoSkipIntro: () -> Unit = {},
    onToggleAutoSkipOutro: () -> Unit = {},
    onToggleAutoPlayNextEpisode: () -> Unit = {},
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        shadowElevation = 12.dp,
        modifier = modifier
            .widthIn(max = 460.dp)
            .fillMaxWidth(0.92f)
            .fillMaxHeight()
            .pointerInput(onClose) {
                var swipeRightPx = 0f
                val closeThresholdPx = 64.dp.toPx()
                detectHorizontalDragGestures(
                    onDragStart = { swipeRightPx = 0f },
                    onHorizontalDrag = { _, dragAmount ->
                        swipeRightPx += dragAmount
                    },
                    onDragEnd = {
                        if (swipeRightPx > closeThresholdPx) {
                            onClose()
                        }
                    },
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .padding(20.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    AurefinExpressiveChip(
                        label = aurefinStrings().player.tabTracks,
                        selected = activeTab == PlayerDrawerTab.TRACKS,
                        icon = Icons.Rounded.Subtitles,
                        onClick = { onSelectTab(PlayerDrawerTab.TRACKS) },
                    )
                    AurefinExpressiveChip(
                        label = aurefinStrings().player.tabChapters,
                        selected = activeTab == PlayerDrawerTab.CHAPTERS,
                        icon = Icons.Rounded.Bookmarks,
                        onClick = { onSelectTab(PlayerDrawerTab.CHAPTERS) },
                    )
                    AurefinExpressiveChip(
                        label = aurefinStrings().player.tabQueue,
                        selected = activeTab == PlayerDrawerTab.QUEUE,
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        onClick = { onSelectTab(PlayerDrawerTab.QUEUE) },
                    )
                    AurefinExpressiveChip(
                        label = aurefinStrings().player.tabSettings,
                        selected = activeTab == PlayerDrawerTab.SETTINGS,
                        icon = Icons.Rounded.Tune,
                        onClick = { onSelectTab(PlayerDrawerTab.SETTINGS) },
                    )
                }
                Spacer(Modifier.width(6.dp))
                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = aurefinStrings().player.closePanel,
                    onClick = onClose,
                    size = 36.dp,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            Spacer(Modifier.height(14.dp))

            val drawerScrollState = rememberScrollState()
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = {
                    val forward = targetState.ordinal >= initialState.ordinal
                    AurefinMotion.horizontalStepTransition(forward = forward)
                },
                label = "playerDrawerTab",
                modifier = Modifier.weight(1f),
            ) { tab ->
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxHeight()
                        .smoothDesktopVerticalScroll(drawerScrollState, pixelsPerNotch = 84f)
                        .verticalScroll(drawerScrollState),
                ) {
                    when (tab) {
                    PlayerDrawerTab.TRACKS -> {
                        DrawerSectionHeader(
                            icon = Icons.Rounded.Audiotrack,
                            title = aurefinStrings().player.audioCountFormat.format(trackState.audioTracks.size),
                        )
                        if (trackState.audioTracks.isEmpty()) {
                            Text(
                                text = aurefinStrings().player.audioEmptyHint,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (track in trackState.audioTracks) {
                                    TrackSelectionRow(
                                        track = track,
                                        selected = track.id == trackState.activeAudioId,
                                        onClick = { onSelectAudio(track.id) },
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                        DrawerSectionHeader(
                            icon = Icons.Rounded.Subtitles,
                            title = aurefinStrings().player.subtitleCountFormat.format(trackState.subtitleTracks.size),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SimpleTrackOptionRow(
                                title = aurefinStrings().player.subtitlesOff,
                                badge = null,
                                selected = trackState.activeSubtitleId == null,
                                onClick = { onSelectSubtitle(null) },
                            )
                            for (track in trackState.subtitleTracks) {
                                TrackSelectionRow(
                                    track = track,
                                    selected = track.id == trackState.activeSubtitleId,
                                    onClick = { onSelectSubtitle(track.id) },
                                )
                            }
                        }

                        AurefinExpressiveChip(
                            label = aurefinStrings().player.loadLocalSubtitle,
                            selected = false,
                            icon = Icons.Rounded.FolderOpen,
                            onClick = onLoadLocalSubtitle,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                        val delayLabel = if (mpvState.subtitleDelaySeconds >= 0.0) {
                            String.format(Locale.US, "+%.1fs", mpvState.subtitleDelaySeconds)
                        } else {
                            String.format(Locale.US, "%.1fs", mpvState.subtitleDelaySeconds)
                        }
                        DrawerSectionHeader(
                            icon = Icons.Rounded.Subtitles,
                            title = aurefinStrings().player.subtitleDelayFormat.format(delayLabel),
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AurefinExpressiveChip(
                                label = "-0.1s",
                                selected = false,
                                onClick = { onAdjustSubtitleDelay(-0.1) },
                            )
                            AurefinExpressiveChip(
                                label = aurefinStrings().player.resetDelay,
                                selected = abs(mpvState.subtitleDelaySeconds) < 0.01,
                                onClick = onResetSubtitleDelay,
                            )
                            AurefinExpressiveChip(
                                label = "+0.1s",
                                selected = false,
                                onClick = { onAdjustSubtitleDelay(+0.1) },
                            )
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val currentStyle = mpvState.subtitleStyle
                            AurefinExpressiveChip(
                                label = aurefinStrings().player.styleStandard,
                                selected = abs(currentStyle.scale - SubtitleStyle.STANDARD.scale) < 0.02f &&
                                    currentStyle.backgroundAlpha < 0.05f,
                                onClick = { onApplySubtitleStyle(SubtitleStyle.STANDARD, AurefinStringsRuntime.current.player.styleStandard) },
                            )
                            AurefinExpressiveChip(
                                label = aurefinStrings().player.styleLarge,
                                selected = abs(currentStyle.scale - SubtitleStyle.LARGE.scale) < 0.02f &&
                                    currentStyle.backgroundAlpha < 0.05f,
                                onClick = { onApplySubtitleStyle(SubtitleStyle.LARGE, AurefinStringsRuntime.current.player.styleLarge) },
                            )
                            AurefinExpressiveChip(
                                label = aurefinStrings().player.styleBoxed,
                                selected = currentStyle.backgroundAlpha >= 0.3f,
                                onClick = { onApplySubtitleStyle(SubtitleStyle.BOXED, AurefinStringsRuntime.current.player.styleBoxed) },
                            )
                        }
                    }

                    PlayerDrawerTab.CHAPTERS -> {
                        DrawerSectionHeader(
                            icon = Icons.Rounded.Bookmarks,
                            title = aurefinStrings().player.chaptersCountFormat.format(chapters.size),
                        )
                        if (chapters.isEmpty()) {
                            Text(
                                text = aurefinStrings().player.chaptersEmpty,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                chapters.forEachIndexed { idx, chapter ->
                                    SimpleTrackOptionRow(
                                        title = chapter.name.ifBlank { aurefinStrings().player.chapterFallbackFormat.format(idx + 1) },
                                        subtitle = null,
                                        badge = formatPlaybackTime(chapter.startSeconds),
                                        selected = false,
                                        onClick = { onSeekToChapter(chapter.startSeconds) },
                                    )
                                }
                            }
                        }
                    }

                    PlayerDrawerTab.QUEUE -> {
                        DrawerSectionHeader(
                            icon = Icons.AutoMirrored.Rounded.QueueMusic,
                            title = aurefinStrings().player.queueCountFormat.format(episodeQueue.size),
                        )
                        if (episodeQueue.isEmpty()) {
                            Text(
                                text = aurefinStrings().player.queueEmpty,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                episodeQueue.forEachIndexed { idx, entry ->
                                    SimpleTrackOptionRow(
                                        title = entry.title,
                                        subtitle = entry.subtitle,
                                        badge = if (idx == currentQueueIndex) aurefinStrings().player.nowPlayingBadge else "#${idx + 1}",
                                        selected = idx == currentQueueIndex,
                                        onClick = { onJumpToQueueIndex(idx) },
                                    )
                                }
                            }
                        }
                    }

                    PlayerDrawerTab.SETTINGS -> {
                        DrawerSectionHeader(
                            icon = Icons.Rounded.AspectRatio,
                            title = aurefinStrings().player.aspectRatioTitle,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (mode in VideoAspectMode.entries) {
                                AurefinExpressiveChip(
                                    label = mode.displayLabel,
                                    selected = mpvState.aspectRatioMode == mode,
                                    onClick = { onSelectAspectRatio(mode) },
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                        DrawerSectionHeader(
                            icon = Icons.Rounded.Speed,
                            title = aurefinStrings().player.playbackSpeedTitle,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (preset in PlayerSessionController.SPEED_PRESETS) {
                                val selected = kotlin.math.abs(mpvState.speed - preset) < 0.02
                                AurefinExpressiveChip(
                                    label = String.format(Locale.US, "%.2gx", preset),
                                    selected = selected,
                                    onClick = { onSelectSpeed(preset) },
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                        DrawerSectionHeader(
                            icon = Icons.Rounded.Tune,
                            title = aurefinStrings().player.qualityTranscodeTitle,
                        )
                        val isAutoTranscode = codecPreference == PlaybackCodecPreference.AUTO &&
                            bitrateLimit == PlaybackBitrateLimit.AUTO
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            SimpleTrackOptionRow(
                                title = aurefinStrings().player.autoTitle,
                                subtitle = aurefinStrings().player.autoSubtitle,
                                badge = aurefinStrings().player.recommendedBadge,
                                selected = isAutoTranscode,
                                onClick = onResetTranscodeAuto,
                            )

                            TranscodeDropdownField(
                                label = aurefinStrings().player.codecLabel,
                                selectedTitle = codecPreference.displayLabel,
                                selectedBadge = codecPreference.badge,
                                items = PlaybackCodecPreference.entries,
                                itemTitle = { it.displayLabel },
                                itemSubtitle = { pref ->
                                    when (pref) {
                                        PlaybackCodecPreference.AV1 -> if (hardwareCapabilities.av1) {
                                            AurefinStringsRuntime.current.player.av1HwDesc
                                        } else {
                                            AurefinStringsRuntime.current.player.av1SwDesc
                                        }
                                        PlaybackCodecPreference.HEVC -> if (hardwareCapabilities.hevc) {
                                            AurefinStringsRuntime.current.player.hevcHwDesc
                                        } else {
                                            AurefinStringsRuntime.current.player.hevcSwDesc
                                        }
                                        else -> pref.description
                                    }
                                },
                                itemSelected = { it == codecPreference },
                                onSelectItem = { pref -> onSelectCodecPreference(pref) },
                            )

                            TranscodeDropdownField(
                                label = aurefinStrings().player.bitrateLimitLabel,
                                selectedTitle = if (codecPreference == PlaybackCodecPreference.FORCE_DIRECT) {
                                    aurefinStrings().player.bitrateAutoIgnored
                                } else {
                                    bitrateLimit.displayLabel
                                },
                                selectedBadge = if (codecPreference == PlaybackCodecPreference.FORCE_DIRECT) {
                                    aurefinStrings().player.originalBadge
                                } else {
                                    bitrateLimit.badge
                                },
                                items = PlaybackBitrateLimit.entries,
                                itemTitle = { it.displayLabel },
                                itemSubtitle = { it.description },
                                itemSelected = { it == bitrateLimit },
                                enabled = codecPreference != PlaybackCodecPreference.FORCE_DIRECT,
                                helperText = if (codecPreference == PlaybackCodecPreference.FORCE_DIRECT) {
                                    aurefinStrings().player.directPlayIgnoresBitrate
                                } else {
                                    null
                                },
                                onSelectItem = { limit -> onSelectBitrateLimit(limit) },
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                        DrawerSectionHeader(
                            icon = Icons.Rounded.FastForward,
                            title = aurefinStrings().player.skipAndAutoplayTitle,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SimpleTrackOptionRow(
                                title = aurefinStrings().player.autoSkipIntroTitle,
                                subtitle = aurefinStrings().player.autoSkipIntroSubtitle,
                                badge = if (autoSkipIntro) aurefinStrings().server.stateEnabled else aurefinStrings().player.manualPromptBadge,
                                selected = autoSkipIntro,
                                onClick = onToggleAutoSkipIntro,
                            )
                            SimpleTrackOptionRow(
                                title = aurefinStrings().player.autoSkipOutroTitle,
                                subtitle = aurefinStrings().player.autoSkipOutroSubtitle,
                                badge = if (autoSkipOutro) aurefinStrings().server.stateEnabled else aurefinStrings().player.manualPromptBadge,
                                selected = autoSkipOutro,
                                onClick = onToggleAutoSkipOutro,
                            )
                            SimpleTrackOptionRow(
                                title = aurefinStrings().player.autoPlayNextTitle,
                                subtitle = aurefinStrings().player.autoPlayNextSubtitle,
                                badge = if (autoPlayNextEpisode) aurefinStrings().server.stateEnabled else aurefinStrings().server.stateDisabled,
                                selected = autoPlayNextEpisode,
                                onClick = onToggleAutoPlayNextEpisode,
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                        DrawerSectionHeader(
                            icon = Icons.Rounded.Audiotrack,
                            title = aurefinStrings().player.loudnessTitle,
                        )
                        SimpleTrackOptionRow(
                            title = aurefinStrings().player.loudnessItemTitle,
                            subtitle = aurefinStrings().player.loudnessItemSubtitle,
                            badge = if (mpvState.loudnessBoostEnabled) aurefinStrings().server.stateEnabled else aurefinStrings().player.passthroughBadge,
                            selected = mpvState.loudnessBoostEnabled,
                            onClick = onToggleLoudnessBoost,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                        DrawerSectionHeader(
                            icon = Icons.Rounded.Memory,
                            title = aurefinStrings().player.hwdecModeTitle,
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (mode in HardwareDecodeMode.entries) {
                                SimpleTrackOptionRow(
                                    title = mode.displayLabel,
                                    subtitle = mode.description,
                                    badge = mode.shortCode,
                                    selected = mpvState.configuredHwdec == mode,
                                    onClick = { onSelectHwdec(mode) },
                                )
                            }
                        }

                        if (mpvState.backendName.contains("libmpv", ignoreCase = true)) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                            DrawerSectionHeader(
                                icon = Icons.Rounded.Tune,
                                title = aurefinStrings().player.desktopRenderPresetTitle,
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                for (mode in DesktopRenderQualityMode.entries) {
                                    SimpleTrackOptionRow(
                                        title = mode.displayLabel,
                                        subtitle = mode.description,
                                        badge = mode.shortCode,
                                        selected = mpvState.renderQualityMode == mode,
                                        onClick = { onSelectRenderQuality(mode) },
                                    )
                                }
                                SimpleTrackOptionRow(
                                    title = aurefinStrings().player.hdrComputePeakTitle,
                                    subtitle = aurefinStrings().player.hdrComputePeakSubtitle,
                                    badge = if (mpvState.hdrComputePeakEnabled) aurefinStrings().server.stateEnabled else aurefinStrings().server.stateDisabled,
                                    selected = mpvState.hdrComputePeakEnabled,
                                    onClick = onToggleHdrComputePeak,
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                        DrawerSectionHeader(
                            icon = Icons.Rounded.Tune,
                            title = aurefinStrings().player.diagTitle,
                        )
                        DiagnosticsCard(
                            mpvState = mpvState,
                            plan = plan,
                            hardwareCapabilitiesSummary = hardwareCapabilitiesSummary,
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun DrawerSectionHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun TrackSelectionRow(
    track: PlayerTrack,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val badge = when {
        track.isAssOrSsa -> AurefinStringsRuntime.current.player.badgeAss
        track.isExternal -> AurefinStringsRuntime.current.player.badgeExternal
        track.isForced -> AurefinStringsRuntime.current.player.badgeForced
        track.isDefault -> AurefinStringsRuntime.current.player.badgeDefault
        else -> null
    }
    SimpleTrackOptionRow(
        title = track.title,
        subtitle = null,
        badge = badge,
        selected = selected,
        onClick = onClick,
    )
}

@Composable
private fun SimpleTrackOptionRow(
    title: String,
    subtitle: String? = null,
    badge: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val (hoveredState, mouseHoverModifier) = rememberMouseOnlyHoverState()
    val hovered = hoveredState.value
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val corner = animateDpAsState(
        targetValue = if (pressed) 10.dp else 14.dp,
        animationSpec = AurefinMotion.fastSpatialSpring(),
        label = "drawerRowCorner",
    )
    val bg = animateColorAsState(
        targetValue = when {
            selected -> MaterialTheme.colorScheme.secondaryContainer
            pressed -> MaterialTheme.colorScheme.surfaceContainerHighest
            hovered -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "drawerRowBg",
    )
    val borderColor = animateColorAsState(
        targetValue = when {
            focused -> MaterialTheme.colorScheme.primary
            selected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.50f)
            hovered -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.22f)
        },
        animationSpec = AurefinMotion.fastEffectsSpring(),
        label = "drawerRowBorder",
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .then(mouseHoverModifier)
            .expressivePointerHand()
            .expressiveInteractiveScale(
                hovered = hovered,
                pressed = pressed,
                focused = focused,
                hoverScale = 1.012f,
                pressScale = 0.976f,
            )
            .drawBehind {
                val r = corner.value.toPx().coerceIn(0f, size.minDimension / 2f)
                drawRoundedFill(color = bg.value, cornerRadiusPx = r)
                drawInsetRoundedBorder(
                    color = borderColor.value,
                    widthPx = (if (focused) 1.8.dp else 1.dp).toPx(),
                    cornerRadiusPx = r,
                )
            }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!badge.isNullOrBlank()) {
            AurefinMediaBadge(text = badge, emphasized = badge == aurefinStrings().player.badgeAss)
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = aurefinStrings().player.selectedCd,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun <T> TranscodeDropdownField(
    label: String,
    selectedTitle: String,
    selectedBadge: String,
    items: List<T>,
    itemTitle: (T) -> String,
    itemSubtitle: (T) -> String,
    itemSelected: (T) -> Boolean,
    enabled: Boolean = true,
    helperText: String? = null,
    onSelectItem: (T) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    var anchorWidthPx by remember { mutableStateOf(0) }
    val density = LocalDensity.current
    val anchorWidthDp = with(density) { anchorWidthPx.toDp() }
    val dropdownWidthModifier = if (anchorWidthDp > 0.dp) {
        Modifier.width(anchorWidthDp.coerceAtMost(380.dp))
    } else {
        Modifier.widthIn(min = 320.dp, max = 380.dp)
    }
    val shape = RoundedCornerShape(16.dp)
    val bgColor = if (enabled) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f)
    }
    val borderColor = if (expanded) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { anchorWidthPx = it.size.width },
        ) {
            Surface(
                shape = shape,
                color = bgColor,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .clickable(enabled = enabled) { expanded = true },
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = selectedTitle,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = if (enabled) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    AurefinMediaBadge(text = selectedBadge, emphasized = enabled && selectedBadge == "AV1")
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = aurefinStrings().player.expandPrefixFormat.format(label),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = dropdownWidthModifier
                    .heightIn(max = 360.dp),
            ) {
                for (item in items) {
                    val selected = itemSelected(item)
                    val subtitle = itemSubtitle(item)
                    DropdownMenuItem(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = itemTitle(item),
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (subtitle.isNotBlank()) {
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        },
                        trailingIcon = if (selected) {
                            {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = aurefinStrings().player.selectedCd,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else {
                            null
                        },
                        onClick = {
                            expanded = false
                            onSelectItem(item)
                        },
                    )
                }
            }
        }
        if (!helperText.isNullOrBlank()) {
            Text(
                text = helperText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }
}

@Composable
private fun DiagnosticsCard(
    mpvState: PlayerEngineState,
    plan: JellyfinPlaybackPlan?,
    hardwareCapabilitiesSummary: String = "",
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.padding(12.dp),
        ) {
            if (hardwareCapabilitiesSummary.isNotBlank()) {
                DiagLine(aurefinStrings().player.diagLocalHwdec, hardwareCapabilitiesSummary)
            }
            DiagLine(aurefinStrings().player.diagPipeline, mpvState.backendName)
            DiagLine(aurefinStrings().player.diagActiveHwdec, mpvState.hardwareDecoder)
            DiagLine(aurefinStrings().player.diagTransport, plan?.transportContainerLabel ?: "-")
            if (plan != null && plan.transcodeReasons.isNotEmpty()) {
                DiagLine(aurefinStrings().player.diagTranscodeReasons, plan.transcodeReasons.joinToString(", "))
            }
            val res = if (mpvState.videoWidth > 0 && mpvState.videoHeight > 0) {
                "${mpvState.videoWidth}×${mpvState.videoHeight}"
            } else {
                plan?.videoResolution ?: "-"
            }
            DiagLine(aurefinStrings().player.diagVideoSpecs, listOfNotNull(res, mpvState.videoCodec ?: plan?.videoCodec, plan?.videoRange).joinToString(" · "))
            if (mpvState.fps > 0.1) {
                DiagLine(aurefinStrings().player.diagLiveFps, String.format(Locale.US, "%.2f fps", mpvState.fps))
            }
            mpvState.libraryPath?.let { path ->
                DiagLine(aurefinStrings().player.diagNativeLib, path)
            }
        }
    }
}

@Composable
private fun DiagLine(label: String, value: String) {
    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
