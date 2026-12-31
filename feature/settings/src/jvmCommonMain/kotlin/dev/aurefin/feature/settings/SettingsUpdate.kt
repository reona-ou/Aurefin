package dev.aurefin.feature.settings

import androidx.compose.runtime.Immutable

/**
 * Platform-neutral contracts consumed by [AurefinSettingsScreen].
 *
 * The settings UI must stay free of desktop-only concepts (`java.nio.file.Path`,
 * Skia / Skiko, JDK system properties, `libmpv`). Hosts (Desktop today, Android later)
 * inject these values so the screen can be migrated to `commonMain` without changes.
 */

/** Human-readable runtime / renderer information shown in Settings -> About. */
@Immutable
data class SettingsRuntimeInfo(
    val appVersion: String = "",
    val platformArch: String = "",
    /** e.g. `JDK 25.0.4 (amd64)` on desktop, `ART 17 (arm64-v8a)` on Android. */
    val runtimeLabel: String = "",
    /** e.g. `Skiko DIRECT3D · VSync=true` on desktop, `Media3 / vulkan` on Android. */
    val graphicsLabel: String = "",
    /** Hardware decode capability summary reported by the active media stack. */
    val hardwareDecodeSummary: String = "",
    /** Label for the active media engine row in Settings -> About. */
    val mediaEngineLabel: String = "libmpv",
    /** Path / location or human-readable summary of the active media engine, or null when unloaded. */
    val mediaEnginePath: String? = null,
    /** Whether this platform exposes the in-app online update checker card. */
    val supportsOnlineUpdate: Boolean = true,
)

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
 * Opaque reference to an update package already downloaded (and verified) by
 * [AppUpdateController.downloadAndVerifyAsset]. Desktop uses a local file path,
 * Android may use a content URI or cache file; the settings UI never inspects it.
 */
interface DownloadedUpdateArtifact

/**
 * Online update contract implemented per platform.
 *
 * - Desktop: `AurefinUpdateChecker` (JDK `HttpClient`, SHA-256 verification, MSI/EXE launch).
 * - Android: in-app APK download + `PackageInstaller` session, or release page fallback.
 */
interface AppUpdateController {
    suspend fun checkForUpdates(overrideFeedUrl: String? = null): UpdateCheckResult

    /** Whether the previously downloaded [artifact] is still available locally. */
    fun isDownloadedAvailable(artifact: DownloadedUpdateArtifact): Boolean

    suspend fun downloadAndVerifyAsset(
        asset: UpdateReleaseAsset,
        onProgress: (Float) -> Unit = {},
    ): Result<DownloadedUpdateArtifact>

    /**
     * Hands the downloaded update over to the platform installer.
     * Returns `true` when the caller should exit so the installer can replace the app.
     */
    fun launchInstaller(artifact: DownloadedUpdateArtifact): Result<Boolean>

    /** Opens the release page in the platform browser. */
    fun openReleasePage(url: String): Result<Unit>
}
