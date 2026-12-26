package dev.aurefin.desktop.update

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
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
            else -> preRelease.compareTo(other.preRelease, ignoreCase = true)
        }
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

@Immutable
data class UpdateReleaseAsset(
    val fileName: String,
    val downloadUrl: String,
    val sha256: String? = null,
    val isInstaller: Boolean = true,
)

@Immutable
data class UpdateReleaseInfo(
    val version: String,
    val publishedAt: String? = null,
    val releaseNotes: String = "",
    val releasePageUrl: String? = null,
    val matchingAsset: UpdateReleaseAsset? = null,
)

@Immutable
sealed interface UpdateCheckResult {
    data object NotConfigured : UpdateCheckResult
    data class UpToDate(val currentVersion: String) : UpdateCheckResult
    data class UpdateAvailable(
        val currentVersion: String,
        val release: UpdateReleaseInfo,
    ) : UpdateCheckResult

    data class Failed(val message: String) : UpdateCheckResult
}

/**
 * Lightweight online update checker using JDK's built-in `java.net.http.HttpClient`
 * (already included in our jlink runtime modules — zero extra HTTP library footprint).
 *
 * Supports both:
 * 1. Aurefin's dual-arch `latest.json` manifest (emitted by `.github/workflows/release.yml`), and
 * 2. Standard GitHub Releases API (`/repos/<owner>/<repo>/releases/latest`).
 */
class AurefinUpdateChecker(
    private val currentVersionProvider: () -> String = { AurefinBuildInfo.version },
    private val platformArchProvider: () -> String = { AurefinBuildInfo.platformArch },
    private val feedUrlProvider: () -> String = { AurefinBuildInfo.updateFeedUrl },
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val httpClient: HttpClient by lazy {
        HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build()
    }

    suspend fun checkForUpdates(overrideFeedUrl: String? = null): UpdateCheckResult = withContext(Dispatchers.IO) {
        val currentVersion = currentVersionProvider()
        val feedUrl = overrideFeedUrl?.takeIf { it.isNotBlank() } ?: feedUrlProvider()
        if (feedUrl.isBlank()) {
            return@withContext UpdateCheckResult.NotConfigured
        }

        val responseBody = runCatching {
            val request = HttpRequest.newBuilder()
                .uri(URI.create(feedUrl))
                .timeout(Duration.ofSeconds(12))
                .header("Accept", "application/vnd.github+json, application/json")
                .header("User-Agent", "Aurefin/$currentVersion (${platformArchProvider()})")
                .GET()
                .build()
            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() !in 200..299) {
                error("更新服务器返回 HTTP ${response.statusCode()}")
            }
            response.body()
        }.getOrElse { err ->
            return@withContext UpdateCheckResult.Failed(err.message ?: "无法连接更新服务器")
        }

        val parsed = parseReleasePayload(
            rawJson = responseBody,
            platformArch = platformArchProvider(),
        ) ?: return@withContext UpdateCheckResult.Failed("无法解析更新清单格式")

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

    /**
     * Streams the update asset to `%LOCALAPPDATA%/Aurefin/updates/` and verifies SHA-256 when provided.
     */
    suspend fun downloadAndVerifyAsset(
        asset: UpdateReleaseAsset,
        targetDirOverride: Path? = null,
        onProgress: (Float) -> Unit = {},
    ): Result<Path> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = targetDirOverride ?: run {
                val localAppData = System.getenv("LOCALAPPDATA") ?: System.getProperty("user.home")
                Path.of(localAppData, "Aurefin", "updates")
            }
            Files.createDirectories(updatesDir)

            val safeName = asset.fileName.replace(Regex("""[^A-Za-z0-9._-]"""), "_")
            val targetPath = updatesDir.resolve(safeName)
            val partPath = updatesDir.resolve("$safeName.part")

            val request = HttpRequest.newBuilder()
                .uri(URI.create(asset.downloadUrl))
                .timeout(Duration.ofMinutes(5))
                .header("User-Agent", "Aurefin/${currentVersionProvider()}")
                .GET()
                .build()
            val response = httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream())
            if (response.statusCode() !in 200..299) {
                error("下载更新包失败：HTTP ${response.statusCode()}")
            }
            val totalBytes = response.headers().firstValueAsLong("content-length").orElse(-1L)
            val digest = MessageDigest.getInstance("SHA-256")
            var lastReportedPercent = -1

            response.body().use { input ->
                Files.newOutputStream(partPath).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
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
            if (expectedSha != null && actualSha != expectedSha) {
                Files.deleteIfExists(partPath)
                error("更新包 SHA-256 校验失败，已自动清理损坏文件")
            }

            Files.move(partPath, targetPath, StandardCopyOption.REPLACE_EXISTING)
            onProgress(1f)
            targetPath
        }
    }

    internal fun buildInstallerCommand(
        filePath: Path,
        delayForSelfExit: Boolean = true,
    ): List<String>? {
        val absPath = filePath.toAbsolutePath().toString()
        val fileName = filePath.fileName.toString().lowercase(Locale.US)
        return when {
            fileName.endsWith(".msi") -> {
                if (delayForSelfExit) {
                    listOf("cmd.exe", "/c", "ping -n 3 127.0.0.1 >nul & msiexec /i \"$absPath\" /passive")
                } else {
                    listOf("msiexec", "/i", absPath, "/passive")
                }
            }

            fileName.endsWith(".exe") -> {
                if (delayForSelfExit) {
                    listOf("cmd.exe", "/c", "ping -n 3 127.0.0.1 >nul & start \"\" \"$absPath\"")
                } else {
                    listOf(absPath)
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
            error("安装包文件不存在，请重新下载")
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

    fun openReleasePage(url: String): Result<Unit> = runCatching {
        if (Desktop.isDesktopSupported()) {
            Desktop.getDesktop().browse(URI.create(url))
        }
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
            val msiUrl = obj["msiUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val exeUrl = obj["exeUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            val zipUrl = obj["portableUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
            when {
                msiUrl != null -> UpdateReleaseAsset(
                    fileName = fileNameFromUrl(msiUrl, "Aurefin-$version-$platformArch.msi"),
                    downloadUrl = msiUrl,
                    sha256 = obj["msiSha256"]?.jsonPrimitive?.contentOrNull,
                    isInstaller = true,
                )

                exeUrl != null -> UpdateReleaseAsset(
                    fileName = fileNameFromUrl(exeUrl, "Aurefin-$version-$platformArch.exe"),
                    downloadUrl = exeUrl,
                    sha256 = obj["exeSha256"]?.jsonPrimitive?.contentOrNull,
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
                lower.endsWith(".msi") -> 0
                lower.endsWith(".exe") -> 1
                lower.endsWith(".zip") -> 2
                else -> 9
            }
            Triple(
                priority,
                UpdateReleaseAsset(
                    fileName = name,
                    downloadUrl = url,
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

    private fun fileNameFromUrl(url: String, fallback: String): String {
        val clean = url.substringBefore('?').substringAfterLast('/')
        return clean.takeIf { it.isNotBlank() && it.contains('.') } ?: fallback
    }
}
