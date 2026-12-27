package dev.aurefin.desktop.update

import java.net.URI
import java.util.Properties

/**
 * Single source of truth for runtime app version, target platform architecture,
 * and release update manifest URL (populated at build time by Gradle `processResources`).
 */
object AurefinBuildInfo {
    private val props: Properties by lazy {
        Properties().apply {
            val stream = AurefinBuildInfo::class.java.classLoader?.getResourceAsStream("aurefin-build.properties")
            if (stream != null) {
                stream.use { load(it) }
            }
        }
    }

    val version: String
        get() = System.getProperty("aurefin.app.version")?.takeIf { it.isNotBlank() }
            ?: props.getProperty("app.version")?.takeIf { it.isNotBlank() }
            ?: "0.1.0"

    val platformArch: String
        get() = detectPlatformArch()

    const val DEFAULT_GITHUB_REPO: String = "reona-ou/Aurefin"

    val defaultUpdateFeedUrl: String
        get() = URI("https", "api.github.com", "/repos/$DEFAULT_GITHUB_REPO/releases/latest", null).toASCIIString()

    val updateFeedUrl: String
        get() = System.getProperty("aurefin.update.url")?.takeIf { it.isNotBlank() }
            ?: System.getenv("AUREFIN_UPDATE_URL")?.takeIf { it.isNotBlank() }
            ?: props.getProperty("update.feed.url")?.takeIf { it.isNotBlank() }
            ?: defaultUpdateFeedUrl

    fun detectPlatformArch(
        osName: String = System.getProperty("os.name").orEmpty(),
        osArch: String = System.getProperty("os.arch").orEmpty(),
    ): String {
        val os = osName.lowercase()
        val arch = osArch.lowercase()
        val normOs = when {
            os.contains("win") -> "win"
            os.contains("mac") || os.contains("darwin") -> "macos"
            else -> "linux"
        }
        val normArch = when {
            arch.contains("aarch64") || arch.contains("arm64") -> "arm64"
            arch.contains("64") -> "x64"
            else -> "x86"
        }
        return "$normOs-$normArch"
    }
}
