package dev.aurefin.feature.settings

import dev.aurefin.core.designsystem.AurefinStringsRuntime
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.util.Locale

object AurefinUpdateConstants {
    const val DEFAULT_GITHUB_REPO: String = "reona-ou/Aurefin"
    val DEFAULT_GITHUB_UPDATE_FEED_URL: String =
        URI("https", "api.github.com", "/repos/$DEFAULT_GITHUB_REPO/releases/latest", null).toASCIIString()
}

sealed interface AndroidUpdateTarget {
    val activeAbi: String

    data class Mobile(override val activeAbi: String) : AndroidUpdateTarget
    data class Tv(override val activeAbi: String) : AndroidUpdateTarget
}

data class UpdateSemVer(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val preRelease: String? = null,
) : Comparable<UpdateSemVer> {
    override fun compareTo(other: UpdateSemVer): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        return when {
            preRelease == null && other.preRelease == null -> 0
            preRelease == null -> 1
            other.preRelease == null -> -1
            else -> comparePreRelease(preRelease, other.preRelease)
        }
    }

    private fun comparePreRelease(a: String, b: String): Int {
        val segsA = a.split('.')
        val segsB = b.split('.')
        val limit = minOf(segsA.size, segsB.size)
        for (i in 0 until limit) {
            val sA = segsA[i]
            val sB = segsB[i]
            if (sA == sB) continue
            val nA = sA.toLongOrNull()
            val nB = sB.toLongOrNull()
            return when {
                nA != null && nB != null -> nA.compareTo(nB)
                nA != null -> -1
                nB != null -> 1
                else -> sA.compareTo(sB)
            }
        }
        return segsA.size.compareTo(segsB.size)
    }

    override fun toString(): String = buildString {
        append(major).append('.').append(minor).append('.').append(patch)
        if (!preRelease.isNullOrBlank()) {
            append('-').append(preRelease)
        }
    }

    companion object {
        private val REGEX = Regex("""^[vV]?(\d+)\.(\d+)\.(\d+)(?:-([0-9A-Za-z.-]+))?(?:\+[0-9A-Za-z.-]+)?$""")

        fun parse(raw: String): UpdateSemVer? {
            val match = REGEX.matchEntire(raw.trim()) ?: return null
            return UpdateSemVer(
                major = match.groupValues[1].toIntOrNull() ?: return null,
                minor = match.groupValues[2].toIntOrNull() ?: return null,
                patch = match.groupValues[3].toIntOrNull() ?: return null,
                preRelease = match.groupValues[4].takeIf { it.isNotBlank() },
            )
        }
    }
}

object UpdateReleaseParser {
    private val json = Json { ignoreUnknownKeys = true }
    private val sha256HexRegex = Regex("""^[0-9a-f]{64}$""")
    private val knownAndroidAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")

    fun parseAllowedHttpUri(rawUrl: String): URI {
        val strings = AurefinStringsRuntime.current.server
        val uri = URI.create(rawUrl.trim())
        val scheme = uri.scheme?.lowercase(Locale.US)
        require(scheme == "https" || scheme == "http") {
            strings.updateInvalidUrlSchemeFormat.format(rawUrl)
        }
        require(!uri.host.isNullOrBlank()) {
            strings.updateInvalidUrlHostFormat.format(rawUrl)
        }
        return uri
    }

    fun parseAndroidReleasePayload(rawJson: String, target: AndroidUpdateTarget): UpdateReleaseInfo? {
        val root = runCatching { json.parseToJsonElement(rawJson).jsonObject }.getOrNull() ?: return null
        return when {
            root.containsKey("tag_name") -> parseGitHubAndroidRelease(root, target)
            root.containsKey("version") -> parseAurefinAndroidManifest(root, target)
            else -> null
        }
    }

    private fun parseAurefinAndroidManifest(root: JsonObject, target: AndroidUpdateTarget): UpdateReleaseInfo? {
        val version = root["version"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val publishedAt = root["publishedAt"]?.jsonPrimitive?.contentOrNull
        val notes = root["notes"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val releaseUrl = root["releaseUrl"]?.jsonPrimitive?.contentOrNull
        val assetsObj = root["assets"] as? JsonObject

        val candidateKeys = when (target) {
            is AndroidUpdateTarget.Mobile -> listOf(
                "android-${target.activeAbi}",
                "android-universal",
                "android",
            )
            is AndroidUpdateTarget.Tv -> listOf(
                "android-tv-${target.activeAbi}",
                "android-tv-universal",
                "android-tv",
            )
        }

        val asset = candidateKeys.firstNotNullOfOrNull { key ->
            val obj = assetsObj?.get(key) as? JsonObject ?: return@firstNotNullOfOrNull null
            val apkUrl = obj["apkUrl"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                ?: return@firstNotNullOfOrNull null
            val sha = obj["apkSha256"]?.jsonPrimitive?.contentOrNull
                ?.trim()
                ?.removePrefix("sha256:")
                ?.lowercase(Locale.US)
                ?.takeIf { sha256HexRegex.matches(it) }
            UpdateReleaseAsset(
                fileName = fileNameFromUrl(apkUrl, "Aurefin-$version-$key.apk"),
                downloadUrl = apkUrl,
                sha256 = sha,
                isInstaller = true,
            )
        }

        return UpdateReleaseInfo(
            version = version.removePrefix("v").removePrefix("V"),
            publishedAt = publishedAt,
            releaseNotes = notes,
            releasePageUrl = releaseUrl,
            matchingAsset = asset,
        )
    }

    private fun parseGitHubAndroidRelease(root: JsonObject, target: AndroidUpdateTarget): UpdateReleaseInfo? {
        val tagName = root["tag_name"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() } ?: return null
        val version = tagName.removePrefix("v").removePrefix("V")
        val publishedAt = root["published_at"]?.jsonPrimitive?.contentOrNull
        val notes = root["body"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val htmlUrl = root["html_url"]?.jsonPrimitive?.contentOrNull
        val assetsArray = root["assets"] as? JsonArray

        val normalizedAbi = target.activeAbi.lowercase(Locale.US)
        val otherAbis = knownAndroidAbis.filter { it != normalizedAbi }

        val candidates = assetsArray.orEmpty().mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val url = obj["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
            val lower = name.lowercase(Locale.US)
            if (!lower.endsWith(".apk")) return@mapNotNull null

            val isTvApk = lower.contains("android-tv") || lower.contains("-tv-") || lower.endsWith("-tv.apk")
            val isAndroidApk = lower.contains("android")
            if (!isAndroidApk) return@mapNotNull null

            val matchesTarget = when (target) {
                is AndroidUpdateTarget.Mobile -> !isTvApk
                is AndroidUpdateTarget.Tv -> isTvApk
            }
            if (!matchesTarget) return@mapNotNull null

            val matchesExactAbi = normalizedAbi.isNotBlank() && lower.contains(normalizedAbi)
            val matchesDifferentAbi = !matchesExactAbi && otherAbis.any { abi ->
                if (abi == "x86") {
                    lower.contains("-x86.") || lower.contains("-x86-")
                } else {
                    lower.contains(abi)
                }
            }
            if (matchesDifferentAbi) return@mapNotNull null

            val priority = when {
                matchesExactAbi -> 0
                lower.contains("universal") -> 1
                else -> 2
            }

            val sha256 = parseSha256Digest(obj["digest"]?.jsonPrimitive?.contentOrNull)
            Triple(
                priority,
                UpdateReleaseAsset(
                    fileName = name,
                    downloadUrl = url,
                    sha256 = sha256,
                    isInstaller = true,
                ),
                name,
            )
        }.sortedWith(compareBy<Triple<Int, UpdateReleaseAsset, String>>({ it.first }, { it.third }))

        return UpdateReleaseInfo(
            version = version,
            publishedAt = publishedAt,
            releaseNotes = notes,
            releasePageUrl = htmlUrl,
            matchingAsset = candidates.firstOrNull()?.second,
        )
    }

    fun parseSha256Digest(rawDigest: String?): String? {
        val trimmed = rawDigest?.trim() ?: return null
        if (!trimmed.startsWith("sha256:", ignoreCase = true)) return null
        val hex = trimmed.substringAfter(':').trim().lowercase(Locale.US)
        return hex.takeIf { sha256HexRegex.matches(it) }
    }

    fun fileNameFromUrl(url: String, fallback: String): String {
        val clean = url.substringBefore('?').substringAfterLast('/')
        return clean.takeIf { it.isNotBlank() && it.contains('.') } ?: fallback
    }
}
