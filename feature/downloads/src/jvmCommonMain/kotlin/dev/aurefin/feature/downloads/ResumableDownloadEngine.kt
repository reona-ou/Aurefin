package dev.aurefin.feature.downloads

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

/**
 * Result of a resumable download attempt into a `.part` file.
 */
sealed interface ResumableDownloadResult {
    data class Completed(val finalFile: File, val totalBytes: Long) : ResumableDownloadResult
    data class Paused(val downloadedBytes: Long, val totalBytes: Long) : ResumableDownloadResult
    data class Failed(val message: String, val downloadedBytes: Long) : ResumableDownloadResult
}

/**
 * Streams a media file to `<target>.part` using HTTP `Range: bytes=<offset>-` for seamless resume.
 * Renames `.part` to [targetFile] atomically only once the full response completes.
 */
class ResumableDownloadEngine(
    private val httpClient: OkHttpClient = defaultDownloadHttpClient(),
) {
    suspend fun download(
        url: String,
        targetFile: File,
        authHeader: String? = null,
        onProgress: suspend (downloadedBytes: Long, totalBytes: Long) -> Unit = { _, _ -> },
    ): ResumableDownloadResult = withContext(Dispatchers.IO) {
        targetFile.parentFile?.mkdirs()
        val partFile = File(targetFile.parentFile, "${targetFile.name}.part")
        val existingBytes = if (partFile.exists()) partFile.length().coerceAtLeast(0L) else 0L

        val requestBuilder = Request.Builder().url(url)
        if (!authHeader.isNullOrBlank()) {
            requestBuilder.header("Authorization", authHeader)
        }
        if (existingBytes > 0L) {
            requestBuilder.header("Range", "bytes=$existingBytes-")
        }

        val call = httpClient.newCall(requestBuilder.build())
        try {
            call.execute().use { response ->
                val code = response.code
                if (code == 416) {
                    // Range already satisfied -> finalize existing part file.
                    if (partFile.exists()) {
                        if (targetFile.exists()) targetFile.delete()
                        partFile.renameTo(targetFile)
                    }
                    val size = if (targetFile.exists()) targetFile.length() else existingBytes
                    onProgress(size, size)
                    return@withContext ResumableDownloadResult.Completed(targetFile, size)
                }
                if (!response.isSuccessful) {
                    return@withContext ResumableDownloadResult.Failed(
                        message = "下载失败 (HTTP $code)",
                        downloadedBytes = existingBytes,
                    )
                }

                val isPartial = code == 206
                val append = isPartial && existingBytes > 0L
                val body = response.body
                    ?: return@withContext ResumableDownloadResult.Failed("空响应体", existingBytes)
                val contentLength = body.contentLength()
                val totalBytes = when {
                    isPartial && contentLength >= 0L -> existingBytes + contentLength
                    !isPartial && contentLength >= 0L -> contentLength
                    else -> 0L
                }
                var downloaded = if (append) existingBytes else 0L

                val buffer = ByteArray(DEFAULT_BUFFER_SIZE_BYTES)
                var lastReportMs = 0L
                body.byteStream().use { input ->
                    FileOutputStream(partFile, append).use { output ->
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val now = System.currentTimeMillis()
                            if (now - lastReportMs >= 250L) {
                                lastReportMs = now
                                onProgress(downloaded, totalBytes)
                            }
                        }
                        output.flush()
                    }
                }

                if (targetFile.exists()) targetFile.delete()
                if (!partFile.renameTo(targetFile)) {
                    return@withContext ResumableDownloadResult.Failed(
                        message = "重命名临时文件失败",
                        downloadedBytes = downloaded,
                    )
                }
                val finalSize = targetFile.length()
                onProgress(finalSize, maxOf(totalBytes, finalSize))
                ResumableDownloadResult.Completed(targetFile, finalSize)
            }
        } catch (ce: CancellationException) {
            val currentSize = if (partFile.exists()) partFile.length() else existingBytes
            throw ce
        } catch (t: Throwable) {
            val currentSize = if (partFile.exists()) partFile.length() else existingBytes
            ResumableDownloadResult.Failed(
                message = t.message ?: "网络下载异常",
                downloadedBytes = currentSize,
            )
        }
    }

    companion object {
        private const val DEFAULT_BUFFER_SIZE_BYTES = 64 * 1024

        fun defaultDownloadHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
