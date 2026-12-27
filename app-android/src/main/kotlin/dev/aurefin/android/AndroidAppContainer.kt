package dev.aurefin.android

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import dev.aurefin.core.database.AurefinDatabase
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.designsystem.warmUpAurefinTypography
import dev.aurefin.core.image.HctSeedColorExtractor
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.ClientHardwareDecodeCapabilities
import dev.aurefin.core.jellyfin.ServerAddressCodec
import dev.aurefin.core.jellyfin.ServerAddressManager
import dev.aurefin.core.player.AurefinPlayerController
import dev.aurefin.core.player.NoOpSystemMediaControls
import dev.aurefin.core.player.StubPlayerController
import dev.aurefin.core.player.SystemMediaControls
import dev.aurefin.feature.settings.AppUpdateController
import dev.aurefin.feature.settings.DownloadedUpdateArtifact
import dev.aurefin.feature.settings.UpdateCheckResult
import dev.aurefin.feature.settings.UpdateReleaseAsset
import dev.aurefin.shared.AurefinAppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android implementation of [AurefinAppContainer].
 *
 * Phase-1 shell scope:
 * - SQLite via `AndroidSqliteDriver` (`AurefinDatabaseFactory.createManaged(appContext)`).
 * - Playback is still [StubPlayerController]; phase 4 swaps in Media3 / mpv-android and a real
 *   `MediaSession`-backed [SystemMediaControls].
 * - Coil 3 is initialised in [AurefinAndroidApplication] with an ABI/RAM-aware memory budget
 *   (see [imageMemoryCacheBudgetBytes]) per roadmap §6.4.
 */
class AndroidAppContainer(
    private val appContext: Context,
) : AurefinAppContainer {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val closed = AtomicBoolean(false)

    private val managedDatabaseLazy = lazy { AurefinDatabaseFactory.createManaged(appContext) }
    val database: AurefinDatabase get() = managedDatabaseLazy.value.database

    override val localStore: AurefinLocalStore by lazy { AurefinLocalStore(database) }

    override val serverAddressManager: ServerAddressManager by lazy {
        ServerAddressManager(
            scope = appScope,
            onActiveUrlChanged = { newUrl ->
                jellyfinClient.switchBaseUrl(newUrl)
                appScope.launch {
                    runCatching {
                        val active = localStore.getActiveSession()
                        if (active != null && !active.serverUrl.equals(newUrl, ignoreCase = true)) {
                            localStore.saveActiveSession(
                                active.copy(serverUrl = newUrl, updatedAt = System.currentTimeMillis()),
                            )
                        }
                    }
                }
            },
            onPersistConfig = { serverId, entries, autoSwitch ->
                localStore.setPreference(
                    AurefinLocalStore.serverAddressesKey(serverId),
                    ServerAddressCodec.encode(entries),
                )
                localStore.setPreference(
                    AurefinLocalStore.PREF_SERVER_AUTO_SWITCH,
                    autoSwitch.toString(),
                )
            },
        )
    }

    override val jellyfinClient: AurefinJellyfinClient by lazy {
        AurefinJellyfinClient(clientVersion = readAppVersionName(appContext)).apply {
            setHardwareCapabilitiesProvider { androidHardwareCapabilities() }
            setFailoverHandler { failedUrl -> serverAddressManager.tryFailoverFrom(failedUrl) }
        }
    }

    override val colorExtractor: HctSeedColorExtractor by lazy { HctSeedColorExtractor() }

    /** Phase 1 placeholder: Media3 / mpv-android engine is wired in phase 4. */
    override val playerController: AurefinPlayerController by lazy {
        StubPlayerController("Android 播放引擎将在阶段四接入 Media3 / mpv-android")
    }

    override val systemMediaControls: SystemMediaControls by lazy { NoOpSystemMediaControls }

    override val updateChecker: AppUpdateController by lazy { NoOpAndroidUpdateController }

    val isTelevision: Boolean by lazy { isTelevisionUiMode(appContext) }

    /**
     * Coil 3 memory-cache budget aligned with roadmap §6.4 (desktop uses 96 MB):
     * - 32-bit `armeabi-v7a` TV boxes: 40 MB (tight virtual address space).
     * - Low-RAM / <= 192 MB memory-class devices: 48 MB.
     * - 64-bit tablets: 64 MB.
     */
    fun imageMemoryCacheBudgetBytes(): Long {
        val activityManager = appContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val lowRamDevice = activityManager?.isLowRamDevice == true
        val memoryClassMb = activityManager?.memoryClass ?: 0
        return when {
            !Process.is64Bit() -> 40L * 1024L * 1024L
            lowRamDevice || memoryClassMb in 1..192 -> 48L * 1024L * 1024L
            else -> 64L * 1024L * 1024L
        }
    }

    /**
     * Conservative Android decode profile until phase 4 MediaCodec / Media3 probing lands:
     * only claims H.264 8-bit up to 1080p so Jellyfin transcode negotiation stays safe.
     */
    private fun androidHardwareCapabilities(): ClientHardwareDecodeCapabilities =
        ClientHardwareDecodeCapabilities(
            adapterName = "Android MediaCodec",
            probedByHardwareApi = false,
            h264 = true,
            h264Bit10 = false,
            hevc = false,
            hevc10Bit = false,
            av1 = false,
            av1Bit10 = false,
            vp9 = false,
            vp9Bit10 = false,
            vp8 = false,
            mpeg2 = false,
            vc1 = false,
            maxWidth = 1920,
            maxHeight = 1080,
        )

    fun warmUpAsync() {
        appScope.launch(Dispatchers.IO) {
            runCatching { warmUpAurefinTypography() }
            if (closed.get()) return@launch
            runCatching { jellyfinClient.currentHardwareCapabilities() }
        }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { serverAddressManager.clearSession() }
        runCatching { appScope.cancel() }
        runCatching { if (managedDatabaseLazy.isInitialized()) managedDatabaseLazy.value.close() }
    }
}

/**
 * Placeholder update contract: online update / in-app installer is out of scope for the phase-1 shell.
 */
private object NoOpAndroidUpdateController : AppUpdateController {
    private const val UNSUPPORTED = "Android 应用内更新将在后续阶段接入"

    override suspend fun checkForUpdates(overrideFeedUrl: String?): UpdateCheckResult =
        UpdateCheckResult.NotConfigured

    override fun isDownloadedAvailable(artifact: DownloadedUpdateArtifact): Boolean = false

    override suspend fun downloadAndVerifyAsset(
        asset: UpdateReleaseAsset,
        onProgress: (Float) -> Unit,
    ): Result<DownloadedUpdateArtifact> = Result.failure(UnsupportedOperationException(UNSUPPORTED))

    override fun launchInstaller(artifact: DownloadedUpdateArtifact): Result<Boolean> =
        Result.failure(UnsupportedOperationException(UNSUPPORTED))

    override fun openReleasePage(url: String): Result<Unit> =
        Result.failure(UnsupportedOperationException(UNSUPPORTED))
}
