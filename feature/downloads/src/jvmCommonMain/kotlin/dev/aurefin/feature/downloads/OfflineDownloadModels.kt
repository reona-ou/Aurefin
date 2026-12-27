package dev.aurefin.feature.downloads

import dev.aurefin.core.database.OfflineDownloadRecord
import dev.aurefin.core.database.OfflineDownloadStatus
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Request describing a movie or episode to enqueue for offline download.
 */
data class OfflineDownloadRequest(
    val serverId: String,
    val userId: String,
    val itemId: String,
    val seriesId: String? = null,
    val seasonId: String? = null,
    val title: String,
    val subtitle: String? = null,
    val estimatedSizeBytes: Long = 0L,
    val downloadUrl: String,
    val authHeader: String? = null,
    val subtitleUrls: List<Pair<String, String>> = emptyList(),
)

/**
 * Enforces a configurable storage cap for offline downloads.
 */
data class DownloadStorageBudget(
    val maxBytes: Long = DEFAULT_MAX_BYTES,
) {
    fun canAccept(usedBytes: Long, incomingBytes: Long): Boolean {
        if (maxBytes <= 0L) return true
        if (incomingBytes <= 0L) return usedBytes < maxBytes
        return usedBytes + incomingBytes <= maxBytes
    }

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 20L * 1024L * 1024L * 1024L // 20 GiB
    }
}

data class OfflineSyncSummary(
    val attempted: Int,
    val succeeded: Int,
    val failed: Int,
)

fun buildJellyfinDownloadUrl(
    serverUrl: String,
    itemId: String,
    accessToken: String? = null,
): String {
    val base = serverUrl.trimEnd('/')
    val encodedItem = URLEncoder.encode(itemId, StandardCharsets.UTF_8).replace("+", "%20")
    val tokenQuery = accessToken?.takeIf { it.isNotBlank() }?.let {
        "?api_key=${URLEncoder.encode(it, StandardCharsets.UTF_8).replace("+", "%20")}"
    }.orEmpty()
    return "$base/Items/$encodedItem/Download$tokenQuery"
}

fun OfflineDownloadRecord.isActive(): Boolean =
    status == OfflineDownloadStatus.QUEUED || status == OfflineDownloadStatus.DOWNLOADING
