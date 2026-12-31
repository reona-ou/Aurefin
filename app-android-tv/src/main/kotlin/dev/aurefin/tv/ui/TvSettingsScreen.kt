package dev.aurefin.tv.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.designsystem.AppLanguage
import dev.aurefin.core.designsystem.AppearanceMode
import dev.aurefin.tv.TvAppContainer

const val PREF_MAX_DIRECT_PLAY_RESOLUTION = "player.max_direct_play_resolution"

enum class TvDirectPlayResolutionCap(
    val storageValue: String,
    val label: String,
) {
    AUTO("auto", "自动（按设备能力）"),
    P1080("1080p", "限制最高 1080p"),
    ;

    companion object {
        fun fromStorage(raw: String?): TvDirectPlayResolutionCap =
            entries.firstOrNull { it.storageValue.equals(raw, ignoreCase = true) } ?: AUTO
    }
}

@Composable
fun TvSettingsScreen(
    container: TvAppContainer,
    session: CachedSession,
    appLanguage: AppLanguage,
    appearanceMode: AppearanceMode,
    resolutionCap: TvDirectPlayResolutionCap,
    contentEntryRequester: FocusRequester,
    activeRailRequester: FocusRequester,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectAppearance: (AppearanceMode) -> Unit,
    onSelectResolutionCap: (TvDirectPlayResolutionCap) -> Unit,
    onSignOut: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val profile = container.memoryProfile
    var cacheClearedHint by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        contentPadding = PaddingValues(start = 32.dp, end = 48.dp, top = 28.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier
            .fillMaxSize()
            .focusGroup(),
    ) {
        item(key = "settings_title") {
            Text(
                text = "设置",
                style = MaterialTheme.typography.headlineLarge,
                color = colors.onBackground,
            )
        }

        item(key = "settings_language") {
            TvSettingsSection(
                title = "界面语言",
                subtitle = "即时切换应用语言并持久化到本地配置。",
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.focusGroup(),
                ) {
                    AppLanguage.entries.forEachIndexed { index, lang ->
                        TvChip(
                            label = lang.nativeLabel,
                            selected = lang == appLanguage,
                            onClick = { onSelectLanguage(lang) },
                            modifier = if (index == 0) {
                                Modifier.tvBridgeLeftToRail(activeRailRequester)
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }
        }

        item(key = "settings_appearance") {
            TvSettingsSection(
                title = "外观主题",
                subtitle = "电视与投影仪场景推荐保持深色模式。",
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.focusGroup(),
                ) {
                    AppearanceMode.entries.forEachIndexed { index, mode ->
                        TvChip(
                            label = mode.label,
                            selected = mode == appearanceMode,
                            onClick = { onSelectAppearance(mode) },
                            modifier = if (index == 0) {
                                Modifier.tvBridgeLeftToRail(activeRailRequester)
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }
        }

        item(key = "settings_resolution_cap") {
            TvSettingsSection(
                title = "最大直出分辨率",
                subtitle = "部分电视/投影仪芯片会虚报 4K60 硬件能力；勾选 1080p 后播放协商将限制为 1080p 直出或由服务端转码。",
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.focusGroup(),
                ) {
                    TvDirectPlayResolutionCap.entries.forEachIndexed { index, cap ->
                        TvChip(
                            label = cap.label,
                            selected = cap == resolutionCap,
                            onClick = { onSelectResolutionCap(cap) },
                            modifier = if (index == 0) {
                                Modifier.tvBridgeLeftToRail(activeRailRequester)
                            } else {
                                Modifier
                            },
                        )
                    }
                }
            }
        }

        item(key = "settings_account") {
            TvSettingsSection(
                title = "当前账号与缓存",
                subtitle = "${session.serverName} · ${session.serverUrl} · 用户 ${session.username}",
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.focusGroup(),
                ) {
                    TvButton(
                        label = "清除图片内存缓存",
                        icon = Icons.Rounded.CleaningServices,
                        onClick = {
                            container.clearImageMemoryCache()
                            cacheClearedHint = "已清理 Coil 内存缓存"
                        },
                        modifier = Modifier.tvBridgeLeftToRail(activeRailRequester),
                    )
                    TvButton(
                        label = "退出登录",
                        icon = Icons.AutoMirrored.Rounded.Logout,
                        onClick = onSignOut,
                    )
                }
                cacheClearedHint?.let { hint ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.primary,
                    )
                }
            }
        }

        item(key = "settings_diagnostics") {
            TvSettingsSection(
                title = "设备与内存预算",
                subtitle = "Aurefin TV v${container.appVersionName} · ${container.packageName} · ${container.activeAbi}",
                focusableCard = true,
                modifier = Modifier.tvBridgeLeftToRail(activeRailRequester),
            ) {
                TvDiagRow("系统运行时", container.androidOsLabel)
                TvDiagRow("播放引擎", "Media3 · ExoPlayer + libass")
                TvDiagRow("内存档位", profile.tier.name)
                TvDiagRow(
                    "Coil 内存缓存 / Backdrop",
                    "${profile.imageMemoryCacheMaxBytes / (1024L * 1024L)} MiB · ${profile.maxBackdropWidthPx}px",
                )
                TvDiagRow(
                    "Media3 缓冲",
                    "${profile.media3TargetBufferBytes / (1024 * 1024)} MiB · ${profile.media3MinBufferMs / 1000}s–${profile.media3MaxBufferMs / 1000}s",
                )
                TvDiagRow(
                    "ASS 字体预算",
                    "${profile.media3MaxAssFontBytes / (1024L * 1024L)} MiB（按需挂载 AssSubtitleView）",
                )
            }
        }
    }
}

@Composable
private fun TvSettingsSection(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    focusableCard: Boolean = false,
    content: @Composable () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (focusableCard && isFocused) colors.surfaceContainerHigh else colors.surfaceContainerLow,
        border = if (focusableCard && isFocused) {
            BorderStroke(2.5.dp, colors.primary)
        } else {
            BorderStroke(1.dp, colors.outlineVariant.copy(alpha = 0.25f))
        },
        modifier = modifier
            .widthIn(max = 860.dp)
            .fillMaxWidth()
            .then(
                if (focusableCard) {
                    Modifier.focusable(interactionSource = interactionSource)
                } else {
                    Modifier
                },
            ),
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            content()
        }
    }
}

@Composable
private fun TvDiagRow(
    label: String,
    value: String,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.width(16.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
