package dev.aurefin.desktop.update

import androidx.compose.runtime.Immutable
import dev.aurefin.core.designsystem.AurefinStringsRuntime
import dev.aurefin.feature.settings.AppUpdateController
import dev.aurefin.feature.settings.DownloadedUpdateArtifact
import dev.aurefin.feature.settings.UpdateCheckResult
import dev.aurefin.feature.settings.UpdateReleaseAsset
import dev.aurefin.feature.settings.UpdateReleaseInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.awt.Desktop
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Duration
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

@Immutable
data class SemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        return when {
            preRelease == null && other.preRelease == null -> 0
            preRelease == null -> 1 // stable > pre-release
            other.preRelease == null -> -1
            else -> comparePreRelease(preRelease, other.preRelease)
        }
    }

    private fun comparePreRelease(a: String, b: String): Int {
        val partsA = a.split('.')
        val partsB = b.split('.')
        val minLen = minOf(partsA.size, partsB.size)
        for (i in 0 until minLen) {
            val segA = partsA[i]
            val segB = partsB[i]
            if (segA == segB) continue
            val numA = if (segA.isNotEmpty() && segA.all { it.isDigit() }) segA.toLongOrNull() else null
            val numB = if (segB.isNotEmpty() && segB.all { it.isDigit() }) segB.toLongOrNull() else null
            val cmp = when {
                numA != null && numB != null -> numA.compareTo(numB)
                numA != null -> -1
                numB != null -> 1
                else -> segA.compareTo(segB)
            }
            if (cmp != 0) return cmp
        }
        return partsA.size.compareTo(partsB.size)
    }

    override fun toString(): String = buildString {
        append("$major.$minor.$patch")
        if (!preRelease.isNullOrBlank()) {
            append("-")
            append(preRelease)
        }
    }

    companion object {
        private val SEMVER_REGEX = Regex("""^[vV]?(\d+)(?:\.(\d+))?(?:\.(\d+))?(?:-([0-9A-Za-z.-]+))?""")

        fun parse(raw: String): SemVer? {
            val match = SEMVER_REGEX.find(raw.trim()) ?: return null
            val major = match.groupValues[1].toIntOrNull() ?: return null
            val minor = match.groupValues[2].toIntOrNull() ?: 0
            val patch = match.groupValues[3].toIntOrNull() ?: 0
            val pre = match.groupValues[4].takeIf { it.isNotBlank() }
            return SemVer(major, minor, patch, pre)
        }
    }
}

/**
 * Lightweight online update checker using JDK's built-in `java.net.http.HttpClient`
 * (already included in our jlink runtime modules — zero extra HTTP library footprint).
 *
 * Supports:
 * 1. Standard GitHub Releases API (`/repos/<owner>/<repo>/releases/latest`) with native
 *    `asset.digest` (`sha256:<hex>`) verification and `ETag` / `If-None-Match` conditional caching.
 * 2. Custom dual-arch JSON manifests (for self-hosted / override feed URLs).
 *
 * Desktop implementation of [AppUpdateController]: downloads update packages via the JDK
 * HTTP client, verifies SHA-256, and launches MSI/EXE installers.
 */
class AurefinUpdateChecker(
    private val currentVersionProvider: () -> String = { AurefinBuildInfo.version },
    private val platformArchProvider: () -> String = { AurefinBuildInfo.platformArch },
    private val feedUrlProvider: () -> String = { AurefinBuildInfo.updateFeedUrl },
) : AppUpdateController {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val etagCache = ConcurrentHashMap<String, CachedReleaseResponse>()

    private val httpClient: HttpClient by lazy {
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build()
    }

    override suspend fun checkForUpdates(overrideFeedUrl: String?): UpdateCheckResult = withContext(Dispatchers.IO) {
        val currentVersion = currentVersionProvider()
        val feedUrl = overrideFeedUrl?.takeIf { it.isNotBlank() } ?: feedUrlProvider()
        if (feedUrl.isBlank()) {
            return@withContext UpdateCheckResult.NotConfigured
        }

        val cached = etagCache[feedUrl]
        val fetchResult = runCatching {
            val requestBuilder = HttpRequest.newBuilder()
                .uri(parseAllowedHttpUri(feedUrl))
                .timeout(Duration.ofSeconds(12))
                .header("Accept", "application/vnd.github+json, application/json")
                .header("User-Agent", "Aurefin/$currentVersion (${platformArchProvider()})")
            if (cached != null) {
                requestBuilder.header("If-None-Match", cached.etag)
            }
            val response = httpClient.send(requestBuilder.GET().build(), HttpResponse.BodyHandlers.ofString())
            val responseEtag = response.headers().firstValue("etag").orElse(null)?.takeIf { it.isNotBlank() }
            when {
                response.statusCode() == 304 && cached != null -> {
                    val effectiveEtag = responseEtag ?: cached.etag
                    if (effectiveEtag != cached.etag) {
                        etagCache[feedUrl] = cached.copy(etag = effectiveEtag)
                    }
                    FetchedPayload(body = cached.rawJson, etag = null)
                }

                response.statusCode() in 200..299 -> {
                    FetchedPayload(body = response.body(), etag = responseEtag)
                }

                (response.statusCode() == 403 || response.statusCode() == 429) &&
                    response.headers().firstValue("x-ratelimit-remaining").orElse(null) == "0" -> {
                    error(AurefinStringsRuntime.current.server.updateCheckHttpErrorFormat.format(response.statusCode()))
                }

                else -> {
                    error(AurefinStringsRuntime.current.server.updateCheckHttpErrorFormat.format(response.statusCode()))
                }
            }
        }.getOrElse { err ->
            if (err is CancellationException) throw err
            return@withContext UpdateCheckResult.Failed(err.message ?: AurefinStringsRuntime.current.server.updateCheckUnknownError)
        }

        val parsed = parseReleasePayload(
            rawJson = fetchResult.body,
            platformArch = platformArchProvider(),
        ) ?: return@withContext UpdateCheckResult.Failed(AurefinStringsRuntime.current.server.updateCheckBadFormat)

        fetchResult.etag?.let { etag ->
            etagCache[feedUrl] = CachedReleaseResponse(etag = etag, rawJson = fetchResult.body)
        }

        val currentSemVer = SemVer.parse(currentVersion)
        val latestSemVer = SemVer.parse(parsed.version)
        val hasUpdate = when {
            currentSemVer != null && latestSemVer != null -> latestSemVer > currentSemVer
            else -> parsed.version.trim().removePrefix("v") != currentVersion.trim().removePrefix("v")
        }

        if (hasUpdate) {
            UpdateCheckResult.UpdateAvailable(currentVersion = currentVersion, release = parsed)
        } else {
            UpdateCheckResult.UpToDate(currentVersion = currentVersion)
        }
    }

    override suspend fun downloadAndVerifyAsset(
        asset: UpdateReleaseAsset,
        onProgress: (Float) -> Unit,
    ): Result<DownloadedUpdateArtifact> =
        downloadAndVerifyAsset(asset = asset, targetDirOverride = null, onProgress = onProgress)
            .map { DesktopDownloadedUpdate(path = it) }

    override fun isDownloadedAvailable(artifact: DownloadedUpdateArtifact): Boolean {
        val desktopArtifact = artifact as? DesktopDownloadedUpdate ?: return false
        return Files.exists(desktopArtifact.path)
    }

    override fun launchInstaller(artifact: DownloadedUpdateArtifact): Result<Boolean> {
        val desktopArtifact = artifact as? DesktopDownloadedUpdate
            ?: return Result.failure(IllegalArgumentException(AurefinStringsRuntime.current.server.updateInstallerMissing))
        return launchInstaller(filePath = desktopArtifact.path)
    }

    /**
     * Streams the update asset to `%LOCALAPPDATA%/AurefinCache/updates/` (kept outside the
     * `%LOCALAPPDATA%/Aurefin/` per-user MSI install dir so self-updating never locks or wipes it)
     * and verifies SHA-256 when provided.
     */
    suspend fun downloadAndVerifyAsset(
        asset: UpdateReleaseAsset,
        targetDirOverride: Path? = null,
        onProgress: (Float) -> Unit = {},
    ): Result<Path> = withContext(Dispatchers.IO) {
        try {
            val updatesDir = targetDirOverride ?: run {
                val localAppData = System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home")
                Path.of(localAppData, "AurefinCache", "updates")
            }
            Files.createDirectories(updatesDir)

            val safeName = asset.fileName
                .substringAfterLast('/')
                .substringAfterLast('\\')
                .replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            require(safeName.isNotBlank() && safeName != "." && safeName != ".." && !safeName.contains("..")) {
                AurefinStringsRuntime.current.server.updateCheckBadFormat
            }
            val normalizedDir = updatesDir.toAbsolutePath().normalize()
            val targetPath = normalizedDir.resolve(safeName).normalize()
            val partPath = normalizedDir.resolve("$safeName.part").normalize()
            require(targetPath.startsWith(normalizedDir) && partPath.startsWith(normalizedDir)) {
                AurefinStringsRuntime.current.server.updateCheckBadFormat
            }

            val request = HttpRequest.newBuilder()
                .uri(parseAllowedHttpUri(asset.downloadUrl))
                .timeout(Duration.ofMinutes(5))
                .header("User-Agent", "Aurefin/${currentVersionProvider()}")
                .GET()
                .build()
            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream())
            val totalBytes = response.headers().firstValueAsLong("content-length").orElse(-1L)
            val digest = MessageDigest.getInstance("SHA-256")
            var lastReportedPercent = -1

            try {
                response.body().use { input ->
                    if (response.statusCode() !in 200..299) {
                        error(AurefinStringsRuntime.current.server.updateDownloadHttpErrorFormat.format(response.statusCode()))
                    }
                    Files.newOutputStream(partPath).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var copied = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            copied += read
                            if (totalBytes > 0L) {
                                val progress = (copied.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                                val percent = (progress * 100f).toInt()
                                if (percent != lastReportedPercent) {
                                    lastReportedPercent = percent
                                    onProgress(progress)
                                }
                            }
                        }
                    }
                }

                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                val expectedSha = asset.sha256?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotBlank() }
                if (expectedSha == null) {
                    error(AurefinStringsRuntime.current.server.updateChecksumMismatch)
                }
                if (actualSha != expectedSha) {
                    error(AurefinStringsRuntime.current.server.updateChecksumMismatch)
                }

                Files.move(partPath, targetPath, StandardCopyOption.REPLACE_EXISTING)
                onProgress(1f)
                Result.success(targetPath)
            } catch (t: Throwable) {
                runCatching { Files.deleteIfExists(partPath) }
                if (t is CancellationException) throw t
                Result.failure(t)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    internal fun buildInstallerCommand(
        filePath: Path,
        delayForSelfExit: Boolean = true,
    ): List<String>? {
        val absPath = filePath.toAbsolutePath().toString()
        val fileName = filePath.fileName.toString().lowercase(Locale.US)
        val psQuotedPath = "'${absPath.replace("'", "''")}'"
        return when {
            fileName.endsWith(".msi") -> {
                if (delayForSelfExit) {
                    listOf(
                        "powershell.exe",
                        "-NoProfile",
                        "-WindowStyle",
                        "Hidden",
                        "-Command",
                        "Start-Sleep -Seconds 2; Start-Process -FilePath msiexec -ArgumentList @('/i', $psQuotedPath, '/passive')",
                    )
                } else {
                    listOf("msiexec", "/i", absPath, "/passive")
                }
            }

            fileName.endsWith(".exe") -> {
                if (delayForSelfExit) {
                    listOf(
                        "powershell.exe",
                        "-NoProfile",
                        "-WindowStyle",
                        "Hidden",
                        "-Command",
                        "Start-Sleep -Seconds 2; Start-Process -FilePath $psQuotedPath -ArgumentList @('/SILENT', '/CLOSEAPPLICATIONS', '/NORESTART')",
                    )
                } else {
                    listOf(absPath, "/SILENT", "/CLOSEAPPLICATIONS", "/NORESTART")
                }
            }

            else -> null
        }
    }

    /**
     * Launches the downloaded installer (or opens the containing folder for portable ZIP archives).
     * Returns `true` when the caller should exit the current app so the installer can replace files cleanly.
     */
    fun launchInstaller(
        filePath: Path,
        delayForSelfExit: Boolean = true,
    ): Result<Boolean> = runCatching {
        if (!Files.exists(filePath)) {
            error(AurefinStringsRuntime.current.server.updateInstallerMissing)
        }
        val cmd = buildInstallerCommand(filePath, delayForSelfExit = delayForSelfExit)
        if (cmd != null) {
            ProcessBuilder(cmd).start()
            true
        } else {
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(filePath.parent.toFile())
            }
            false
        }
    }

    override fun openReleasePage(url: String): Result<Unit> = runCatching {
        val uri = parseAllowedHttpUri(url)
        if (Desktop.isDesktopSupported()) {
            Desktop.getDesktop().browse(uri)
        }
    }

    private fun parseAllowedHttpUri(rawUrl: String): URI {
        val uri = URI.create(rawUrl.trim())
        val scheme = uri.scheme?.lowercase(Locale.US)
        require(scheme == "https" || scheme == "http") { AurefinStringsRuntime.current.server.updateInvalidUrlSchemeFormat.format(rawUrl) }
        require(!uri.host.isNullOrBlank()) { AurefinStringsRuntime.current.server.updateInvalidUrlHostFormat.format(rawUrl) }
        return uri
    }

    internal fun parseReleasePayload(rawJson: String, platformArch: String): UpdateReleaseInfo? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        return if (root.containsKey("tag_name")) {
            parseGitHubRelease(root, platformArch)
        } else if (root.containsKey("version")) {
            parseAurefinManifest(root, platformArch)
        } else {
            null
        }
    }

    private fun parseAurefinManifest(root: JsonObject, platformArch: String): UpdateReleaseInfo? {
        val version = root["version"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val publishedAt = root["publishedAt"]?.jsonPrimitive?.contentOrNull
        val notes = root["notes"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val releaseUrl = root["releaseUrl"]?.jsonPrimitive?.contentOrNull
        val assetsObj = root["assets"] as? JsonObject
        val archObj = assetsObj?.get(platformArch) as? JsonObject

        val asset = archObj?.let { obj ->
            val exeUrl = obj["exeUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val msiUrl = obj["msiUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val zipUrl = obj["portableUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            when {
                exeUrl != null -> UpdateReleaseAsset(
                    fileName = fileNameFromUrl(exeUrl, "Aurefin-$version-$platformArch.exe"),
                    downloadUrl = exeUrl,
                    sha256 = obj["exeSha256"]?.jsonPrimitive?.contentOrNull,
                    isInstaller = true,
                )

                msiUrl != null -> UpdateReleaseAsset(
                    fileName = fileNameFromUrl(msiUrl, "Aurefin-$version-$platformArch.msi"),
                    downloadUrl = msiUrl,
                    sha256 = obj["msiSha256"]?.jsonPrimitive?.contentOrNull,
                    isInstaller = true,
                )

                zipUrl != null -> UpdateReleaseAsset(
                    fileName = fileNameFromUrl(zipUrl, "Aurefin-$version-$platformArch-portable.zip"),
                    downloadUrl = zipUrl,
                    sha256 = obj["portableSha256"]?.jsonPrimitive?.contentOrNull,
                    isInstaller = false,
                )

                else -> null
            }
        }

        return UpdateReleaseInfo(
            version = version.removePrefix("v").removePrefix("V"),
            publishedAt = publishedAt,
            releaseNotes = notes,
            releasePageUrl = releaseUrl,
            matchingAsset = asset,
        )
    }

    private fun parseGitHubRelease(root: JsonObject, platformArch: String): UpdateReleaseInfo? {
        val tagName = root["tag_name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val version = tagName.removePrefix("v").removePrefix("V")
        val publishedAt = root["published_at"]?.jsonPrimitive?.contentOrNull
        val notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val htmlUrl = root["html_url"]?.jsonPrimitive?.contentOrNull
        val assetsArray = root["assets"] as? JsonArray

        val archKeywords = when {
            platformArch.endsWith("arm64") -> listOf("arm64", "aarch64")
            platformArch.endsWith("x64") -> listOf("x64", "x86_64", "amd64")
            else -> listOf(platformArch)
        }

        val candidates = assetsArray.orEmpty().mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val url = obj["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val lower = name.lowercase(Locale.US)
            if (lower.endsWith(".sha256") || lower.endsWith(".txt") || lower.endsWith(".json")) {
                return@mapNotNull null
            }
            val matchesArch = archKeywords.any { kw -> lower.contains(kw) }
            if (!matchesArch) return@mapNotNull null
            val priority = when {
                lower.endsWith(".exe") -> 0
                lower.endsWith(".msi") -> 1
                lower.endsWith(".zip") -> 2
                else -> 9
            }
            val sha256 = parseSha256Digest(obj["digest"]?.jsonPrimitive?.contentOrNull)
            Triple(
                priority,
                UpdateReleaseAsset(
                    fileName = name,
                    downloadUrl = url,
                    sha256 = sha256,
                    isInstaller = lower.endsWith(".msi") || lower.endsWith(".exe"),
                ),
                name,
            )
        }.sortedBy { it.first }

        return UpdateReleaseInfo(
            version = version,
            publishedAt = publishedAt,
            releaseNotes = notes,
            releasePageUrl = htmlUrl,
            matchingAsset = candidates.firstOrNull()?.second,
        )
    }

    private fun parseSha256Digest(rawDigest: String?): String? {
        val trimmed = rawDigest?.trim() ?: return null
        if (!trimmed.startsWith("sha256:", ignoreCase = true)) return null
        val hex = trimmed.substringAfter(':').trim().lowercase(Locale.US)
        return hex.takeIf { SHA256_HEX_REGEX.matches(it) }
    }

    private fun fileNameFromUrl(url: String, fallback: String): String {
        val clean = url.substringBefore('?').substringAfterLast('/')
        return clean.takeIf { it.isNotBlank() && it.contains('.') } ?: fallback
    }

    private data class CachedReleaseResponse(val etag: String, val rawJson: String)

    private data class FetchedPayload(val body: String, val etag: String?)

    /** Desktop handle wrapping the verified local installer path. */
    private data class DesktopDownloadedUpdate(val path: Path) : DownloadedUpdateArtifact

    private companion object {
        private val SHA256_HEX_REGEX = Regex("""^[0-9a-f]{64}$""")
    }
}
