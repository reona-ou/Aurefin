package dev.aurefin.feature.downloads

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadForOffline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.aurefin.core.database.OfflineDownloadRecord
import dev.aurefin.core.database.OfflineDownloadStatus
import dev.aurefin.core.designsystem.AurefinExpressiveIconButton
import dev.aurefin.core.designsystem.AurefinMediaBadge
import dev.aurefin.core.designsystem.Text
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun DownloadsScreen(
    downloads: ImmutableList<OfflineDownloadRecord>,
    pendingSyncCount: Long,
    storageUsedBytes: Long,
    storageMaxBytes: Long = DownloadStorageBudget.DEFAULT_MAX_BYTES,
    onPlayOffline: (OfflineDownloadRecord) -> Unit,
    onPauseDownload: (OfflineDownloadRecord) -> Unit,
    onRemoveDownload: (OfflineDownloadRecord) -> Unit,
    onSyncNow: suspend () -> OfflineSyncSummary,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var syncing by remember { mutableStateOf(false) }
    var syncStatusMessage by remember { mutableStateOf<String?>(null) }

    val activeQueue = remember(downloads) {
        downloads.filter { it.status != OfflineDownloadStatus.COMPLETED }
    }
    val completed = remember(downloads) {
        downloads.filter { it.status == OfflineDownloadStatus.COMPLETED }
    }

    LazyColumn(
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        modifier = modifier.fillMaxSize(),
    ) {
        item(key = "header") {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DownloadForOffline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp),
                    )
                    Column {
                        Text(
                            text = "离线下载与同步",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "已用 ${formatBytes(storageUsedBytes)} / ${formatBytes(storageMaxBytes)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                FilledTonalButton(
                    enabled = !syncing,
                    onClick = {
                        syncing = true
                        syncStatusMessage = null
                        scope.launch {
                            val summary = onSyncNow()
                            syncing = false
                            syncStatusMessage = if (summary.attempted == 0) {
                                "暂无待同步进度"
                            } else {
                                "同步完成：成功 ${summary.succeeded} / 失败 ${summary.failed}"
                            }
                        }
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(
                        text = if (pendingSyncCount > 0L) "立即同步 ($pendingSyncCount)" else "立即同步",
                    )
                }
            }
        }

        syncStatusMessage?.let { msg ->
            item(key = "syncFeedback") {
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        if (activeQueue.isNotEmpty()) {
            item(key = "queueHeader") {
                Text(
                    text = "下载队列 (${activeQueue.size})",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            items(activeQueue, key = { "q:${it.serverId}:${it.userId}:${it.itemId}" }) { record ->
                DownloadRowCard(
                    record = record,
                    onPlay = { onPlayOffline(record) },
                    onPause = { onPauseDownload(record) },
                    onRemove = { onRemoveDownload(record) },
                )
            }
        }

        item(key = "completedHeader") {
            Text(
                text = "已下载 (${completed.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        if (completed.isEmpty()) {
            item(key = "emptyCompleted") {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                ) {
                    Text(
                        text = "暂无离线内容，可在电影或剧集详情页点击「离线下载」。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(completed, key = { "c:${it.serverId}:${it.userId}:${it.itemId}" }) { record ->
                DownloadRowCard(
                    record = record,
                    onPlay = { onPlayOffline(record) },
                    onPause = { onPauseDownload(record) },
                    onRemove = { onRemoveDownload(record) },
                )
            }
        }
    }
}

@Composable
private fun DownloadRowCard(
    record: OfflineDownloadRecord,
    onPlay: () -> Unit,
    onPause: () -> Unit,
    onRemove: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(16.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = record.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        AurefinMediaBadge(
                            text = when (record.status) {
                                OfflineDownloadStatus.QUEUED -> "排队中"
                                OfflineDownloadStatus.DOWNLOADING -> "下载中"
                                OfflineDownloadStatus.PAUSED -> "已暂停"
                                OfflineDownloadStatus.COMPLETED -> "已完成"
                                OfflineDownloadStatus.FAILED -> "失败"
                            },
                        )
                    }
                    val meta = buildString {
                        record.subtitle?.takeIf { it.isNotBlank() }?.let { append(it).append(" · ") }
                        if (record.fileSizeBytes > 0L) {
                            append(formatBytes(record.downloadedBytes))
                            append(" / ")
                            append(formatBytes(record.fileSizeBytes))
                        }
                        record.errorMessage?.takeIf { it.isNotBlank() }?.let {
                            if (isNotEmpty()) append(" · ")
                            append(it)
                        }
                    }
                    if (meta.isNotBlank()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (record.status == OfflineDownloadStatus.FAILED) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                when (record.status) {
                    OfflineDownloadStatus.COMPLETED -> {
                        Button(onClick = onPlay) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(4.dp))
                            Text(text = "播放")
                        }
                    }
                    OfflineDownloadStatus.DOWNLOADING, OfflineDownloadStatus.QUEUED -> {
                        AurefinExpressiveIconButton(
                            icon = Icons.Rounded.Pause,
                            contentDescription = "暂停下载",
                            onClick = onPause,
                            size = 36.dp,
                        )
                    }
                    else -> Unit
                }

                AurefinExpressiveIconButton(
                    icon = Icons.Rounded.DeleteOutline,
                    contentDescription = "删除",
                    onClick = onRemove,
                    size = 36.dp,
                    contentColor = MaterialTheme.colorScheme.error,
                )
            }

            if (record.status == OfflineDownloadStatus.DOWNLOADING || record.status == OfflineDownloadStatus.PAUSED) {
                LinearProgressIndicator(
                    progress = { record.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 MB"
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1024.0) {
        String.format(Locale.US, "%.2f GB", mb / 1024.0)
    } else {
        String.format(Locale.US, "%.1f MB", mb)
    }
}
