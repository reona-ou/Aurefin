package dev.aurefin.feature.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import dev.aurefin.core.designsystem.AurefinStringsRuntime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Android & Android TV online update controller:
 * - Queries GitHub Releases API (with ETag / 304 caching) or Aurefin JSON manifests.
 * - Matches the right APK for phone/tablet (`android.apk`) or TV (`android-tv-<abi>.apk` / `universal`).
 * - Streams download to `cacheDir/updates/` with progress callbacks and SHA-256 verification.
 * - Hands the verified APK to the system package installer via [FileProvider], prompting for
 *   "Install unknown apps" permission when needed.
 */
class AndroidUpdateChecker(
    private val appContext: Context,
    private val currentVersionProvider: () -> String,
    private val target: AndroidUpdateTarget,
    private val feedUrlProvider: () -> String = { AurefinUpdateConstants.DEFAULT_GITHUB_UPDATE_FEED_URL },
) : AppUpdateController {

    private data class CachedReleaseResponse(val etag: String, val rawJson: String)
    private data class FetchedPayload(val body: String, val etag: String?)
    private data class AndroidDownloadedUpdate(val file: File) : DownloadedUpdateArtifact

    private val etagCache = ConcurrentHashMap<String, CachedReleaseResponse>()

    private fun userAgent(): String = "Aurefin-Android/${currentVersionProvider()}"

    private fun updatesDir(): File = File(appContext.cacheDir, "updates").apply { mkdirs() }

    private fun fileProviderAuthority(): String = "${appContext.packageName}.updateprovider"

    override suspend fun checkForUpdates(overrideFeedUrl: String?): UpdateCheckResult = withContext(Dispatchers.IO) {
        val feedUrl = (overrideFeedUrl ?: feedUrlProvider()).trim()
        if (feedUrl.isEmpty()) return@withContext UpdateCheckResult.NotConfigured

        val strings = AurefinStringsRuntime.current.server
        val currentVersion = currentVersionProvider()
        runCatching {
            val uri = UpdateReleaseParser.parseAllowedHttpUri(feedUrl)
            val cached = etagCache[feedUrl]
            val fetched = fetchTextWithRedirects(uri = uri, ifNoneMatch = cached?.etag)
                ?: CachedPayloadResult.NotModified

            val rawBody = when (fetched) {
                CachedPayloadResult.NotModified -> cached?.rawJson
                    ?: error(strings.updateCheckBadFormat)
                is CachedPayloadResult.Ok -> {
                    if (!fetched.payload.etag.isNullOrBlank()) {
                        etagCache[feedUrl] = CachedReleaseResponse(fetched.payload.etag, fetched.payload.body)
                    }
                    fetched.payload.body
                }
            }

            val release = UpdateReleaseParser.parseAndroidReleasePayload(rawBody, target)
                ?: return@withContext UpdateCheckResult.Failed(strings.updateCheckBadFormat)

            val curSem = UpdateSemVer.parse(currentVersion)
            val latestSem = UpdateSemVer.parse(release.version)
            if (curSem == null || latestSem == null) {
                return@withContext UpdateCheckResult.Failed(
                    strings.updateCheckBadVersionFormat.format(currentVersion, release.version),
                )
            }

            if (latestSem > curSem) {
                UpdateCheckResult.UpdateAvailable(currentVersion = currentVersion, release = release)
            } else {
                UpdateCheckResult.UpToDate(currentVersion = currentVersion)
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            UpdateCheckResult.Failed(err.message ?: strings.updateCheckUnknownError)
        }
    }

    override fun isDownloadedAvailable(artifact: DownloadedUpdateArtifact): Boolean {
        val file = (artifact as? AndroidDownloadedUpdate)?.file ?: return false
        return file.isFile && file.length() > 0L
    }

    override suspend fun downloadAndVerifyAsset(
        asset: UpdateReleaseAsset,
        onProgress: (Float) -> Unit,
    ): Result<DownloadedUpdateArtifact> = withContext(Dispatchers.IO) {
        val strings = AurefinStringsRuntime.current.server
        try {
            val uri = UpdateReleaseParser.parseAllowedHttpUri(asset.downloadUrl)
            val dir = updatesDir()
            val safeName = asset.fileName
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            require(safeName.isNotBlank() && safeName != "." && safeName != ".." && !safeName.contains("..")) {
                strings.updateCheckBadFormat
            }
            val canonicalDir = dir.canonicalFile.toPath()
            val targetFile = File(dir, safeName)
            val partFile = File(dir, "$safeName.part")
            require(
                targetFile.canonicalFile.toPath().startsWith(canonicalDir) &&
                    partFile.canonicalFile.toPath().startsWith(canonicalDir),
            ) {
                strings.updateCheckBadFormat
            }
            // Prune stale APKs/partial downloads before fetching the new package.
            dir.listFiles()?.forEach { existing ->
                if (existing.isFile && existing.name != safeName) {
                    existing.delete()
                }
            }
            partFile.delete()

            val conn = openConnectionFollowingRedirects(
                initialUri = uri,
                headers = mapOf(
                    "Accept" to "application/octet-stream",
                    "User-Agent" to userAgent(),
                ),
                readTimeoutMs = 60_000,
            )
            try {
                val status = conn.responseCode
                if (status !in 200..299) {
                    error(strings.updateDownloadHttpErrorFormat.format(status))
                }
                val totalBytes = conn.contentLengthLong
                val digest = MessageDigest.getInstance("SHA-256")
                var downloaded = 0L
                var lastReportedPercent = -1
                val buffer = ByteArray(16 * 1024)

                conn.inputStream.use { input ->
                    FileOutputStream(partFile).use { output ->
                        while (true) {
                            coroutineContext.ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            if (read == 0) continue
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val progress = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                                val percent = (progress * 100f).toInt()
                                if (percent != lastReportedPercent) {
                                    lastReportedPercent = percent
                                    onProgress(progress)
                                }
                            }
                        }
                        output.flush()
                    }
                }

                val actualSha = digest.digest().joinToString("") { "%02x".format(Locale.US, it) }
                val expectedSha = asset.sha256?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
                if (expectedSha == null || actualSha != expectedSha) {
                    partFile.delete()
                    error(strings.updateChecksumMismatch)
                }

                if (targetFile.exists()) {
                    targetFile.delete()
                }
                if (!partFile.renameTo(targetFile)) {
                    partFile.copyTo(targetFile, overwrite = true)
                    partFile.delete()
                }
                onProgress(1f)
                Result.success(AndroidDownloadedUpdate(targetFile))
            } catch (t: Throwable) {
                partFile.delete()
                if (t is CancellationException) throw t
                Result.failure(t)
            } finally {
                conn.disconnect()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    override fun launchInstaller(artifact: DownloadedUpdateArtifact): Result<Boolean> = runCatching {
        val strings = AurefinStringsRuntime.current.server
        val file = (artifact as? AndroidDownloadedUpdate)?.file
            ?: error(strings.updateInstallerMissing)
        if (!file.isFile || file.length() <= 0L) {
            error(strings.updateInstallerMissing)
        }

        if (!appContext.packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appContext.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val openedSettings = try {
                appContext.startActivity(settingsIntent)
                true
            } catch (_: ActivityNotFoundException) {
                false
            }
            if (openedSettings) {
                error(strings.updateInstallPermissionNeeded)
            }
        }

        val apkUri = FileProvider.getUriForFile(appContext, fileProviderAuthority(), file)
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        appContext.startActivity(installIntent)
        // Android package installer overlays the app and restarts it after installation.
        false
    }

    override fun openReleasePage(url: String): Result<Unit> = runCatching {
        val uri = UpdateReleaseParser.parseAllowedHttpUri(url)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri.toString()))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        appContext.startActivity(intent)
    }

    private sealed interface CachedPayloadResult {
        data object NotModified : CachedPayloadResult
        data class Ok(val payload: FetchedPayload) : CachedPayloadResult
    }

    private fun fetchTextWithRedirects(uri: URI, ifNoneMatch: String?): CachedPayloadResult? {
        val strings = AurefinStringsRuntime.current.server
        val headers = buildMap {
            put("Accept", "application/vnd.github+json, application/json")
            put("User-Agent", userAgent())
            if (!ifNoneMatch.isNullOrBlank()) {
                put("If-None-Match", ifNoneMatch)
            }
        }
        val conn = openConnectionFollowingRedirects(
            initialUri = uri,
            headers = headers,
            readTimeoutMs = 15_000,
        )
        return try {
            val status = conn.responseCode
            when (status) {
                HttpURLConnection.HTTP_NOT_MODIFIED -> CachedPayloadResult.NotModified
                in 200..299 -> {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val etag = conn.getHeaderField("ETag")?.trim()?.takeIf { it.isNotEmpty() }
                    CachedPayloadResult.Ok(FetchedPayload(body = body, etag = etag))
                }
                else -> error(strings.updateCheckHttpErrorFormat.format(status))
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun openConnectionFollowingRedirects(
        initialUri: URI,
        headers: Map<String, String>,
        readTimeoutMs: Int,
        maxHops: Int = 5,
    ): HttpURLConnection {
        var currentUri = initialUri
        repeat(maxHops + 1) { hop ->
            val conn = (currentUri.toURL().openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 10_000
                readTimeout = readTimeoutMs
                requestMethod = "GET"
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            val status = conn.responseCode
            if (status in listOf(301, 302, 303, 307, 308)) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank() || hop >= maxHops) {
                    error(AurefinStringsRuntime.current.server.updateCheckHttpErrorFormat.format(status))
                }
                val resolved = currentUri.resolve(location.trim())
                currentUri = UpdateReleaseParser.parseAllowedHttpUri(resolved.toASCIIString())
            } else {
                return conn
            }
        }
        error(AurefinStringsRuntime.current.server.updateCheckUnknownError)
    }
}
