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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.designsystem.AppLanguage
import dev.aurefin.core.designsystem.AppearanceMode
import dev.aurefin.core.designsystem.aurefinStrings
import dev.aurefin.core.designsystem.localizedLabel
import dev.aurefin.feature.settings.DownloadedUpdateArtifact
import dev.aurefin.feature.settings.UpdateCheckResult
import dev.aurefin.tv.TvAppContainer
import kotlinx.coroutines.launch

const val PREF_MAX_DIRECT_PLAY_RESOLUTION = "player.max_direct_play_resolution"

enum class TvDirectPlayResolutionCap(
    val storageValue: String,
) {
    AUTO("auto"),
    P1080("1080p"),
    ;

    fun localizedLabel(language: AppLanguage): String = when (this) {
        AUTO -> when (language) {
            AppLanguage.ZH_CN -> "自动（按设备能力）"
            AppLanguage.EN -> "Auto (by device capability)"
            AppLanguage.JA -> "自動（端末性能に合わせる）"
        }
        P1080 -> when (language) {
            AppLanguage.ZH_CN -> "限制最高 1080p"
            AppLanguage.EN -> "Cap at 1080p"
            AppLanguage.JA -> "最大 1080p に制限"
        }
    }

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
    updateResult: UpdateCheckResult?,
    isCheckingUpdates: Boolean,
    onCheckForUpdates: () -> Unit,
    contentEntryRequester: FocusRequester,
    activeRailRequester: FocusRequester,
    onSelectLanguage: (AppLanguage) -> Unit,
    onSelectAppearance: (AppearanceMode) -> Unit,
    onSelectResolutionCap: (TvDirectPlayResolutionCap) -> Unit,
    onSignOut: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val strings = aurefinStrings()
    val scope = rememberCoroutineScope()
    val profile = container.memoryProfile
    var cacheClearedHint by remember { mutableStateOf<String?>(null) }

    val releaseVersionKey = (updateResult as? UpdateCheckResult.UpdateAvailable)?.release?.version
    var isDownloading by remember(releaseVersionKey) { mutableStateOf(false) }
    var downloadProgress by remember(releaseVersionKey) { mutableFloatStateOf(0f) }
    var downloadedArtifact by remember(releaseVersionKey) { mutableStateOf<DownloadedUpdateArtifact?>(null) }
    var updateActionError by remember(releaseVersionKey) { mutableStateOf<String?>(null) }

    fun t(zh: String, en: String, ja: String): String = when (appLanguage) {
        AppLanguage.ZH_CN -> zh
        AppLanguage.EN -> en
        AppLanguage.JA -> ja
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 32.dp, end = 48.dp, top = 28.dp, bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = Modifier
            .fillMaxSize()
            .focusGroup(),
    ) {
        item(key = "settings_title") {
            Text(
                text = strings.settingsTitle,
                style = MaterialTheme.typography.headlineLarge,
                color = colors.onBackground,
            )
        }

        item(key = "settings_language") {
            TvSettingsSection(
                title = strings.settingsLanguageTitle,
                subtitle = strings.settingsLanguageSubtitle,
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
                title = strings.settingsAppearanceTitle,
                subtitle = t(
                    "电视与投影仪场景推荐保持深色模式。",
                    "Dark mode is recommended for TVs and projectors.",
                    "テレビやプロジェクターではダークモードを推奨します。",
                ),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.focusGroup(),
                ) {
                    AppearanceMode.entries.forEachIndexed { index, mode ->
                        TvChip(
                            label = mode.localizedLabel(strings),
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
                title = t("最大直出分辨率", "Max Direct Play Resolution", "最大ダイレクト再生解像度"),
                subtitle = t(
                    "部分电视/投影仪芯片会虚报 4K60 硬件能力；勾选 1080p 后播放协商将限制为 1080p 直出或由服务端转码。",
                    "Some TV/projector SoCs over-report 4K60 decode support. Capping at 1080p limits Direct Play to 1080p or lets Jellyfin transcode.",
                    "一部のテレビ/プロジェクターは 4K60 対応を過大申告することがあります。1080p を選ぶと最大 1080p またはサーバー変換に制限します。",
                ),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.focusGroup(),
                ) {
                    TvDirectPlayResolutionCap.entries.forEachIndexed { index, cap ->
                        TvChip(
                            label = cap.localizedLabel(appLanguage),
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

        item(key = "settings_update") {
            TvSettingsSection(
                title = strings.settingsOnlineUpdateTitle,
                subtitle = "Aurefin TV v${container.appVersionName} · ${container.activeAbi}",
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.focusGroup(),
                ) {
                    TvButton(
                        label = if (isCheckingUpdates) strings.settingsCheckingUpdate else strings.settingsCheckUpdate,
                        icon = Icons.Rounded.Refresh,
                        onClick = {
                            if (!isCheckingUpdates && !isDownloading) {
                                updateActionError = null
                                onCheckForUpdates()
                            }
                        },
                        modifier = Modifier.tvBridgeLeftToRail(activeRailRequester),
                    )
                    if (updateResult is UpdateCheckResult.UpdateAvailable) {
                        val release = updateResult.release
                        val asset = release.matchingAsset
                        if (asset != null) {
                            TvButton(
                                label = when {
                                    isDownloading -> strings.settingsUpdateDownloading.format((downloadProgress * 100).toInt())
                                    downloadedArtifact != null -> strings.settingsUpdateLaunchInstaller
                                    else -> strings.settingsUpdateDownloadInstall
                                },
                                icon = Icons.Rounded.Download,
                                primary = true,
                                onClick = {
                                    if (isDownloading) return@TvButton
                                    val existing = downloadedArtifact
                                    if (existing != null && container.updateChecker.isDownloadedAvailable(existing)) {
                                        container.updateChecker.launchInstaller(existing)
                                            .onFailure { updateActionError = it.message }
                                        return@TvButton
                                    }
                                    downloadedArtifact = null
                                    isDownloading = true
                                    downloadProgress = 0f
                                    updateActionError = null
                                    scope.launch {
                                        container.updateChecker.downloadAndVerifyAsset(asset) { p ->
                                            scope.launch { downloadProgress = p }
                                        }.onSuccess { artifact ->
                                            downloadedArtifact = artifact
                                            isDownloading = false
                                            container.updateChecker.launchInstaller(artifact)
                                                .onFailure { updateActionError = it.message }
                                        }.onFailure { err ->
                                            isDownloading = false
                                            updateActionError = err.message ?: strings.server.downloadFailed
                                        }
                                    }
                                },
                            )
                        }
                        release.releasePageUrl?.let { pageUrl ->
                            TvButton(
                                label = strings.settingsUpdateOpenReleasePage,
                                icon = Icons.Rounded.OpenInBrowser,
                                onClick = {
                                    container.updateChecker.openReleasePage(pageUrl)
                                        .onFailure { updateActionError = it.message }
                                },
                            )
                        }
                    }
                }

                if (isCheckingUpdates) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                } else if (isDownloading) {
                    LinearProgressIndicator(
                        progress = { downloadProgress },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                when (updateResult) {
                    null -> {
                        Text(
                            text = strings.settingsUpdateIdleHint,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    UpdateCheckResult.NotConfigured -> {
                        Text(
                            text = strings.settingsUpdateNotConfigured,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    is UpdateCheckResult.UpToDate -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = strings.settingsUpdateUpToDate.format(updateResult.currentVersion),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurface,
                            )
                        }
                    }
                    is UpdateCheckResult.Failed -> {
                        Text(
                            text = "${strings.settingsUpdateFailedPrefix}${updateResult.message}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.error,
                        )
                    }
                    is UpdateCheckResult.UpdateAvailable -> {
                        val release = updateResult.release
                        val assetText = release.matchingAsset?.fileName?.let { " · $it" }.orEmpty()
                        Text(
                            text = "${strings.settingsUpdateAvailablePrefix}${release.version}$assetText",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.primary,
                        )
                        if (release.releaseNotes.isNotBlank()) {
                            Text(
                                text = release.releaseNotes.take(360),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                updateActionError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.error,
                    )
                }
            }
        }

        item(key = "settings_account") {
            TvSettingsSection(
                title = t("当前账号与缓存", "Account & Cache", "アカウントとキャッシュ"),
                subtitle = t(
                    "${session.serverName} · ${session.serverUrl} · 用户 ${session.username}",
                    "${session.serverName} · ${session.serverUrl} · User ${session.username}",
                    "${session.serverName} · ${session.serverUrl} · ユーザー ${session.username}",
                ),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.focusGroup(),
                ) {
                    TvButton(
                        label = t("清除图片内存缓存", "Clear Image Memory Cache", "画像メモリキャッシュを消去"),
                        icon = Icons.Rounded.CleaningServices,
                        onClick = {
                            container.clearImageMemoryCache()
                            cacheClearedHint = t(
                                "已清理 Coil 内存缓存",
                                "Coil memory cache cleared",
                                "Coil メモリキャッシュを消去しました",
                            )
                        },
                        modifier = Modifier.tvBridgeLeftToRail(activeRailRequester),
                    )
                    TvButton(
                        label = strings.signOut,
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
                title = t("设备与内存预算", "Device & Memory Budget", "デバイスとメモリ予算"),
                subtitle = "Aurefin TV v${container.appVersionName} · ${container.packageName} · ${container.activeAbi}",
                focusableCard = true,
                modifier = Modifier.tvBridgeLeftToRail(activeRailRequester),
            ) {
                TvDiagRow(strings.settingsRuntimeLabel, container.androidOsLabel)
                TvDiagRow(strings.settingsMediaEngineLabel, "Media3 · ExoPlayer + libass")
                TvDiagRow(t("内存档位", "Memory Tier", "メモリティア"), profile.tier.name)
                TvDiagRow(
                    t("Coil 内存缓存 / Backdrop", "Coil Cache / Backdrop", "Coil キャッシュ / Backdrop"),
                    "${profile.imageMemoryCacheMaxBytes / (1024L * 1024L)} MiB · ${profile.maxBackdropWidthPx}px",
                )
                TvDiagRow(
                    t("Media3 缓冲", "Media3 Buffer", "Media3 バッファ"),
                    "${profile.media3TargetBufferBytes / (1024 * 1024)} MiB · ${profile.media3MinBufferMs / 1000}s–${profile.media3MaxBufferMs / 1000}s",
                )
                TvDiagRow(
                    t("ASS 字体预算", "ASS Font Budget", "ASS フォント上限"),
                    t(
                        "${profile.media3MaxAssFontBytes / (1024L * 1024L)} MiB（按需挂载 AssSubtitleView）",
                        "${profile.media3MaxAssFontBytes / (1024L * 1024L)} MiB (on-demand ASS overlay)",
                        "${profile.media3MaxAssFontBytes / (1024L * 1024L)} MiB（必要時のみ ASS マウント）",
                    ),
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
