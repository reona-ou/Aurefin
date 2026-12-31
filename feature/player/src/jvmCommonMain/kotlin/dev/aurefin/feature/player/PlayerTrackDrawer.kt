package dev.aurefin.feature.player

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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import dev.aurefin.core.designsystem.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.input.pointer.pointerInput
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
import dev.aurefin.core.jellyfin.JellyfinChapterMarker
import dev.aurefin.core.jellyfin.JellyfinPlaybackPlan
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
                        label = "音轨",
                        selected = activeTab == PlayerDrawerTab.TRACKS,
                        icon = Icons.Rounded.Subtitles,
                        onClick = { onSelectTab(PlayerDrawerTab.TRACKS) },
                    )
                    AurefinExpressiveChip(
                        label = "章节",
                        selected = activeTab == PlayerDrawerTab.CHAPTERS,
                        icon = Icons.Rounded.Bookmarks,
                        onClick = { onSelectTab(PlayerDrawerTab.CHAPTERS) },
                    )
                    AurefinExpressiveChip(
                        label = "队列",
                        selected = activeTab == PlayerDrawerTab.QUEUE,
                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                        onClick = { onSelectTab(PlayerDrawerTab.QUEUE) },
                    )
                    AurefinExpressiveChip(
                        label = "设置",
                        selected = activeTab == PlayerDrawerTab.SETTINGS,
                        icon = Icons.Rounded.Tune,
                        onClick = { onSelectTab(PlayerDrawerTab.SETTINGS) },
                    )
                }
                Spacer(Modifier.width(6.dp))
                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.Close,
                    contentDescription = "关闭面板",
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
                            title = "音轨 (${trackState.audioTracks.size})",
                        )
                        if (trackState.audioTracks.isEmpty()) {
                            Text(
                                text = "播放就绪后自动载入实时音轨列表",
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
                            title = "字幕 (${trackState.subtitleTracks.size})",
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SimpleTrackOptionRow(
                                title = "关闭字幕",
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
                            label = "加载本地字幕 (.ass / .srt / .vtt)",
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
                            title = "字幕微调 ($delayLabel)",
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
                                label = "重置 0.0s",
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
                                label = "标准",
                                selected = abs(currentStyle.scale - SubtitleStyle.STANDARD.scale) < 0.02f &&
                                    currentStyle.backgroundAlpha < 0.05f,
                                onClick = { onApplySubtitleStyle(SubtitleStyle.STANDARD, "标准") },
                            )
                            AurefinExpressiveChip(
                                label = "大字",
                                selected = abs(currentStyle.scale - SubtitleStyle.LARGE.scale) < 0.02f &&
                                    currentStyle.backgroundAlpha < 0.05f,
                                onClick = { onApplySubtitleStyle(SubtitleStyle.LARGE, "大字") },
                            )
                            AurefinExpressiveChip(
                                label = "黑底高对比",
                                selected = currentStyle.backgroundAlpha >= 0.3f,
                                onClick = { onApplySubtitleStyle(SubtitleStyle.BOXED, "黑底高对比") },
                            )
                        }
                    }

                    PlayerDrawerTab.CHAPTERS -> {
                        DrawerSectionHeader(
                            icon = Icons.Rounded.Bookmarks,
                            title = "章节 (${chapters.size})",
                        )
                        if (chapters.isEmpty()) {
                            Text(
                                text = "当前影片暂无章节标记",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                chapters.forEachIndexed { idx, chapter ->
                                    SimpleTrackOptionRow(
                                        title = chapter.name.ifBlank { "章节 ${idx + 1}" },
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
                            title = "待播队列 (${episodeQueue.size})",
                        )
                        if (episodeQueue.isEmpty()) {
                            Text(
                                text = "当前为单视频播放，暂无待播队列",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                episodeQueue.forEachIndexed { idx, entry ->
                                    SimpleTrackOptionRow(
                                        title = entry.title,
                                        subtitle = entry.subtitle,
                                        badge = if (idx == currentQueueIndex) "正在播放" else "#${idx + 1}",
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
                            title = "画面比例",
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
                            title = "播放倍速",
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
                            title = "画质与服务端转码",
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (preset in PlaybackQualityPreset.entries) {
                                SimpleTrackOptionRow(
                                    title = preset.displayLabel,
                                    subtitle = preset.description,
                                    badge = preset.badge,
                                    selected = qualityPreset == preset,
                                    onClick = { onSelectQualityPreset(preset) },
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                        DrawerSectionHeader(
                            icon = Icons.Rounded.FastForward,
                            title = "片头片尾与连播",
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            SimpleTrackOptionRow(
                                title = "自动跳过片头 (MediaSegments)",
                                subtitle = "检测到 Jellyfin 片头标记时自动跳转，关闭则显示跳过按钮",
                                badge = if (autoSkipIntro) "已开启" else "手动提示",
                                selected = autoSkipIntro,
                                onClick = onToggleAutoSkipIntro,
                            )
                            SimpleTrackOptionRow(
                                title = "自动跳过片尾 / 切集",
                                subtitle = "进入片尾标记时自动切下一集或跳至结尾",
                                badge = if (autoSkipOutro) "已开启" else "手动提示",
                                selected = autoSkipOutro,
                                onClick = onToggleAutoSkipOutro,
                            )
                            SimpleTrackOptionRow(
                                title = "播完自动连播下一集",
                                subtitle = "剧集播放结束时 5 秒倒计时自动衔接下一集",
                                badge = if (autoPlayNextEpisode) "已开启" else "已关闭",
                                selected = autoPlayNextEpisode,
                                onClick = onToggleAutoPlayNextEpisode,
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                        DrawerSectionHeader(
                            icon = Icons.Rounded.Audiotrack,
                            title = "音频响度增强",
                        )
                        SimpleTrackOptionRow(
                            title = "多声道人声响度增强",
                            subtitle = "针对平板/笔记本双扬声器优化 5.1/7.1 电影人声音量，外接功放可关闭",
                            badge = if (mpvState.loudnessBoostEnabled) "已开启" else "原声直通",
                            selected = mpvState.loudnessBoostEnabled,
                            onClick = onToggleLoudnessBoost,
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                        DrawerSectionHeader(
                            icon = Icons.Rounded.Memory,
                            title = "硬件解码模式",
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
                                title = "桌面渲染画质预设",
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
                                    title = "动态 HDR 峰值亮度计算 (hdr-compute-peak)",
                                    subtitle = "开启可提升 SDR 屏映射 HDR 对比度，但会增加每帧 4K HDR10 GPU 3D 计算负载（默认关闭）",
                                    badge = if (mpvState.hdrComputePeakEnabled) "已开启" else "已关闭",
                                    selected = mpvState.hdrComputePeakEnabled,
                                    onClick = onToggleHdrComputePeak,
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

                        DrawerSectionHeader(
                            icon = Icons.Rounded.Tune,
                            title = "实时渲染诊断",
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
        track.isAssOrSsa -> "ASS 特效"
        track.isExternal -> "外挂"
        track.isForced -> "强制"
        track.isDefault -> "默认"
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
            AurefinMediaBadge(text = badge, emphasized = badge == "ASS 特效")
        }
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "已选中",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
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
                DiagLine("本机硬解", hardwareCapabilitiesSummary)
            }
            DiagLine("渲染管线", mpvState.backendName)
            DiagLine("活跃硬解", mpvState.hardwareDecoder)
            DiagLine("传输方式", plan?.playMethod?.displayLabel ?: "-")
            if (plan != null && plan.transcodeReasons.isNotEmpty()) {
                DiagLine("转码原因", plan.transcodeReasons.joinToString(", "))
            }
            val res = if (mpvState.videoWidth > 0 && mpvState.videoHeight > 0) {
                "${mpvState.videoWidth}×${mpvState.videoHeight}"
            } else {
                plan?.videoResolution ?: "-"
            }
            DiagLine("视频规格", listOfNotNull(res, mpvState.videoCodec ?: plan?.videoCodec, plan?.videoRange).joinToString(" · "))
            if (mpvState.fps > 0.1) {
                DiagLine("实时帧率", String.format(Locale.US, "%.2f fps", mpvState.fps))
            }
            mpvState.libraryPath?.let { path ->
                DiagLine("原生库", path)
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
