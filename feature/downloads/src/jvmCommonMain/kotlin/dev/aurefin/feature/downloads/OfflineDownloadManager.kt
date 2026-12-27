package dev.aurefin.feature.downloads

import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.OfflineDownloadRecord
import dev.aurefin.core.database.OfflineDownloadStatus
import kotlinx.collections.immutable.ImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Coordinates offline download persistence, storage-budget enforcement, single/season enqueue,
 * pause/resume/cancel, and local file cleanup (`.media` + `.part`).
 */
class OfflineDownloadManager(
    private val localStore: AurefinLocalStore,
    private val downloadDir: File,
    private val engine: ResumableDownloadEngine,
    private val scope: CoroutineScope,
    private val storageBudget: DownloadStorageBudget = DownloadStorageBudget(),
) {
    private val activeJobs = ConcurrentHashMap<String, Job>()

    fun observeDownloads(serverId: String, userId: String): Flow<ImmutableList<OfflineDownloadRecord>> =
        localStore.observeOfflineDownloads(serverId, userId)

    suspend fun enqueue(request: OfflineDownloadRequest): Result<Unit> {
        val used = localStore.totalOfflineStorageBytes(request.serverId, request.userId)
        if (!storageBudget.canAccept(used, request.estimatedSizeBytes)) {
            return Result.failure(IllegalStateException("超出离线下载存储空间上限"))
        }
        val now = System.currentTimeMillis()
        val target = resolveMediaFile(request.serverId, request.itemId)
        val record = OfflineDownloadRecord(
            serverId = request.serverId,
            userId = request.userId,
            itemId = request.itemId,
            seriesId = request.seriesId,
            seasonId = request.seasonId,
            title = request.title,
            subtitle = request.subtitle,
            status = OfflineDownloadStatus.QUEUED,
            progress = 0f,
            fileSizeBytes = request.estimatedSizeBytes,
            downloadedBytes = 0L,
            localMediaPath = target.absolutePath,
            createdAt = now,
            updatedAt = now,
        )
        localStore.upsertOfflineDownload(record)
        startWorker(request, target)
        return Result.success(Unit)
    }

    suspend fun enqueueSeason(requests: List<OfflineDownloadRequest>): Result<Int> {
        var added = 0
        for (req in requests) {
            val res = enqueue(req)
            if (res.isFailure) {
                return if (added > 0) Result.success(added) else Result.failure(res.exceptionOrNull()!!)
            }
            added++
        }
        return Result.success(added)
    }

    suspend fun pause(serverId: String, userId: String, itemId: String) {
        val key = taskKey(serverId, userId, itemId)
        activeJobs.remove(key)?.cancel()
        val existing = localStore.getOfflineDownload(serverId, userId, itemId) ?: return
        val partFile = existing.localMediaPath?.let { File("$it.part") }
        val bytes = partFile?.takeIf { it.exists() }?.length() ?: existing.downloadedBytes
        localStore.updateOfflineDownloadProgress(
            serverId = serverId,
            userId = userId,
            itemId = itemId,
            status = OfflineDownloadStatus.PAUSED,
            downloadedBytes = bytes,
            fileSizeBytes = existing.fileSizeBytes,
            localMediaPath = existing.localMediaPath,
        )
    }

    suspend fun remove(serverId: String, userId: String, itemId: String) {
        val key = taskKey(serverId, userId, itemId)
        activeJobs.remove(key)?.cancel()
        val existing = localStore.getOfflineDownload(serverId, userId, itemId)
        existing?.localMediaPath?.let { path ->
            runCatching { File(path).delete() }
            runCatching { File("$path.part").delete() }
        }
        localStore.deleteOfflineDownload(serverId, userId, itemId)
    }

    fun resolveMediaFile(serverId: String, itemId: String): File {
        val safeServer = serverId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val safeItem = itemId.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        return File(File(downloadDir, safeServer), "$safeItem.mkv")
    }

    private fun startWorker(request: OfflineDownloadRequest, targetFile: File) {
        val key = taskKey(request.serverId, request.userId, request.itemId)
        activeJobs.remove(key)?.cancel()
        val job = scope.launch {
            localStore.updateOfflineDownloadProgress(
                serverId = request.serverId,
                userId = request.userId,
                itemId = request.itemId,
                status = OfflineDownloadStatus.DOWNLOADING,
                downloadedBytes = 0L,
                fileSizeBytes = request.estimatedSizeBytes,
                localMediaPath = targetFile.absolutePath,
            )
            try {
                when (
                    val res = engine.download(
                        url = request.downloadUrl,
                        targetFile = targetFile,
                        authHeader = request.authHeader,
                        onProgress = { downloaded, total ->
                            localStore.updateOfflineDownloadProgress(
                                serverId = request.serverId,
                                userId = request.userId,
                                itemId = request.itemId,
                                status = OfflineDownloadStatus.DOWNLOADING,
                                downloadedBytes = downloaded,
                                fileSizeBytes = maxOf(total, request.estimatedSizeBytes),
                                localMediaPath = targetFile.absolutePath,
                            )
                        },
                    )
                ) {
                    is ResumableDownloadResult.Completed -> {
                        localStore.updateOfflineDownloadProgress(
                            serverId = request.serverId,
                            userId = request.userId,
                            itemId = request.itemId,
                            status = OfflineDownloadStatus.COMPLETED,
                            downloadedBytes = res.totalBytes,
                            fileSizeBytes = res.totalBytes,
                            localMediaPath = res.finalFile.absolutePath,
                        )
                    }
                    is ResumableDownloadResult.Paused -> {
                        localStore.updateOfflineDownloadProgress(
                            serverId = request.serverId,
                            userId = request.userId,
                            itemId = request.itemId,
                            status = OfflineDownloadStatus.PAUSED,
                            downloadedBytes = res.downloadedBytes,
                            fileSizeBytes = maxOf(res.totalBytes, request.estimatedSizeBytes),
                            localMediaPath = targetFile.absolutePath,
                        )
                    }
                    is ResumableDownloadResult.Failed -> {
                        localStore.updateOfflineDownloadProgress(
                            serverId = request.serverId,
                            userId = request.userId,
                            itemId = request.itemId,
                            status = OfflineDownloadStatus.FAILED,
                            downloadedBytes = res.downloadedBytes,
                            fileSizeBytes = request.estimatedSizeBytes,
                            localMediaPath = targetFile.absolutePath,
                            errorMessage = res.message,
                        )
                    }
                }
            } catch (_: CancellationException) {
                // Pause/remove already persisted the desired state.
            } finally {
                activeJobs.remove(key)
            }
        }
        activeJobs[key] = job
    }

    private fun taskKey(serverId: String, userId: String, itemId: String): String =
        "$serverId:$userId:$itemId"
}
