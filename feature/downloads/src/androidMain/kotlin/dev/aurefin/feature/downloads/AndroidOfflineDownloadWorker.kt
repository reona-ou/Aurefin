package dev.aurefin.feature.downloads

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.File

/**
 * Android `WorkManager` worker executing resumable offline downloads under `dataSync` foreground
 * service constraints declared in `app-android/src/main/AndroidManifest.xml`.
 */
class AndroidOfflineDownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val url = inputData.getString(KEY_URL) ?: return Result.failure()
        val targetPath = inputData.getString(KEY_TARGET_PATH) ?: return Result.failure()
        val authHeader = inputData.getString(KEY_AUTH_HEADER)

        val engine = ResumableDownloadEngine()
        return when (engine.download(url = url, targetFile = File(targetPath), authHeader = authHeader)) {
            is ResumableDownloadResult.Completed -> Result.success()
            is ResumableDownloadResult.Paused -> Result.retry()
            is ResumableDownloadResult.Failed -> Result.retry()
        }
    }

    companion object {
        const val KEY_URL = "url"
        const val KEY_TARGET_PATH = "target_path"
        const val KEY_AUTH_HEADER = "auth_header"

        fun enqueue(
            context: Context,
            itemId: String,
            url: String,
            targetPath: String,
            authHeader: String?,
            wifiOnly: Boolean,
        ) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()
            val data = Data.Builder()
                .putString(KEY_URL, url)
                .putString(KEY_TARGET_PATH, targetPath)
                .apply {
                    if (!authHeader.isNullOrBlank()) putString(KEY_AUTH_HEADER, authHeader)
                }
                .build()
            val request = OneTimeWorkRequestBuilder<AndroidOfflineDownloadWorker>()
                .setConstraints(constraints)
                .setInputData(data)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                "aurefin_download_$itemId",
                ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
}
