package dev.aurefin.android

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Process
import dev.aurefin.core.database.AurefinDatabase
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.designsystem.warmUpAurefinTypography
import dev.aurefin.core.image.AurefinImageLoaderFactory
import dev.aurefin.core.image.AurefinMemoryProfile
import dev.aurefin.core.image.AurefinMemoryTier
import dev.aurefin.core.image.HctSeedColorExtractor
import dev.aurefin.core.image.MemoryTrimLevel
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.ClientHardwareDecodeCapabilities
import dev.aurefin.core.jellyfin.JellyfinAuthSession
import dev.aurefin.core.jellyfin.ServerAddressCodec
import dev.aurefin.core.jellyfin.ServerAddressManager
import dev.aurefin.core.player.AurefinPlayerController
import dev.aurefin.core.player.SystemMediaControls
import dev.aurefin.core.player.android.AndroidMediaCodecProbe
import dev.aurefin.core.player.android.AndroidMediaSessionControls
import dev.aurefin.core.player.android.Media3BufferConfig
import dev.aurefin.core.player.android.Media3PlayerController
import dev.aurefin.feature.settings.AppUpdateController
import dev.aurefin.feature.settings.DownloadedUpdateArtifact
import dev.aurefin.feature.settings.UpdateCheckResult
import dev.aurefin.feature.settings.UpdateReleaseAsset
import dev.aurefin.shared.AurefinAppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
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
    private val _memoryTrimEvents = MutableSharedFlow<MemoryTrimLevel>(extraBufferCapacity = 4)
    override val memoryTrimEvents: SharedFlow<MemoryTrimLevel> = _memoryTrimEvents.asSharedFlow()

    override fun dispatchMemoryTrim(level: MemoryTrimLevel) {
        _memoryTrimEvents.tryEmit(level)
    }

    private val managedDatabaseLazy = lazy { AurefinDatabaseFactory.createManaged(appContext) }
    val database: AurefinDatabase get() = managedDatabaseLazy.value.database

    override val localStore: AurefinLocalStore by lazy { AurefinLocalStore(database) }

    @Volatile
    private var _preloadedStartup: Deferred<AurefinLocalStore.StartupSnapshot>? = null
    override val preloadedStartup: Deferred<AurefinLocalStore.StartupSnapshot>?
        get() = _preloadedStartup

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
        val deviceLabel = formatAndroidDeviceName(Build.MANUFACTURER, Build.MODEL)
        AurefinJellyfinClient(
            clientVersion = readAppVersionName(appContext),
            hostName = deviceLabel,
            configureJellyfin = {
                // jellyfin-android requires an Android Context in JellyfinOptions.Builder.
                context = appContext
            },
        ).apply {
            setHardwareCapabilitiesProvider { androidHardwareCapabilities() }
            setPreferMpegTsHls(true)
            setFailoverHandler { failedUrl -> serverAddressManager.tryFailoverFrom(failedUrl) }
        }
    }

    override val colorExtractor: HctSeedColorExtractor by lazy { HctSeedColorExtractor() }

    override val memoryProfile: AurefinMemoryProfile by lazy {
        resolveAndroidMemoryProfile(appContext)
    }

    private val media3ControllerLazy = lazy {
        val maxAssFontBytes = if (memoryProfile.tier == AurefinMemoryTier.LOW) {
            16L * 1024L * 1024L
        } else {
            32L * 1024L * 1024L
        }
        Media3PlayerController(
            appContext = appContext,
            httpClient = AurefinImageLoaderFactory.sharedHttpClient,
            bufferConfig = Media3BufferConfig(
                targetBufferBytes = memoryProfile.media3TargetBufferBytes,
                minBufferMs = memoryProfile.media3MinBufferMs,
                maxBufferMs = memoryProfile.media3MaxBufferMs,
                bufferForPlaybackMs = memoryProfile.media3BufferForPlaybackMs,
                bufferForPlaybackAfterRebufferMs = memoryProfile.media3BufferForPlaybackAfterRebufferMs,
                maxAssFontBytes = maxAssFontBytes,
            ),
        )
    }
    private val media3Controller: Media3PlayerController by media3ControllerLazy

    override val playerController: AurefinPlayerController get() = media3Controller

    override fun peekMediaEnginePath(): String? = null

    private val systemMediaControlsLazy = lazy {
        AndroidMediaSessionControls(appContext, media3Controller)
    }
    override val systemMediaControls: SystemMediaControls by systemMediaControlsLazy

    override val updateChecker: AppUpdateController by lazy { NoOpAndroidUpdateController }

    val isTelevision: Boolean by lazy { isTelevisionUiMode(appContext) }

    /**
     * Coil 3 memory-cache budget sourced from [memoryProfile] (see `docs/MEMORY_OPTIMIZATION_PLAN.md`).
     */
    fun imageMemoryCacheBudgetBytes(): Long = memoryProfile.imageMemoryCacheMaxBytes

    private fun resolveAndroidMemoryProfile(context: Context): AurefinMemoryProfile {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val lowRamDevice = activityManager?.isLowRamDevice == true
        val memoryClassMb = activityManager?.memoryClass ?: 0
        val totalRamBytes = runCatching {
            val info = ActivityManager.MemoryInfo()
            activityManager?.getMemoryInfo(info)
            info.totalMem
        }.getOrDefault(0L)
        val isLowRamByTotal = totalRamBytes in 1L..(3L * 1024L * 1024L * 1024L)
        val tier = if (!Process.is64Bit() || lowRamDevice || memoryClassMb in 1..192 || isLowRamByTotal) {
            AurefinMemoryTier.LOW
        } else {
            AurefinMemoryTier.STANDARD
        }
        return AurefinMemoryProfile.forTier(tier)
    }

    private fun androidHardwareCapabilities(): ClientHardwareDecodeCapabilities =
        AndroidMediaCodecProbe.probe()

    fun warmUpAsync() {
        _preloadedStartup = appScope.async(Dispatchers.IO) {
            val snapshot = localStore.loadStartupSnapshot()
            val saved = snapshot.activeSession
            if (saved != null) {
                val savedAddresses = ServerAddressCodec.decode(
                    snapshot.preferences[AurefinLocalStore.serverAddressesKey(saved.serverId)],
                )
                val autoSwitch = snapshot.preferences[AurefinLocalStore.PREF_SERVER_AUTO_SWITCH]
                    ?.toBooleanStrictOrNull() ?: true
                jellyfinClient.restoreSession(
                    JellyfinAuthSession(
                        serverId = saved.serverId,
                        serverName = saved.serverName,
                        serverUrl = saved.serverUrl,
                        userId = saved.userId,
                        username = saved.username,
                        accessToken = saved.accessToken,
                        deviceId = saved.deviceId,
                    ),
                )
                serverAddressManager.configureSession(
                    serverId = saved.serverId,
                    serverName = saved.serverName,
                    currentUrl = saved.serverUrl,
                    savedAddresses = savedAddresses,
                    autoSwitchEnabled = autoSwitch,
                )
            }
            snapshot
        }
        appScope.launch(Dispatchers.IO) {
            runCatching { warmUpAurefinTypography() }
            if (closed.get()) return@launch
            runCatching { jellyfinClient.currentHardwareCapabilities() }
        }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { serverAddressManager.clearSession() }
        runCatching { if (systemMediaControlsLazy.isInitialized()) systemMediaControls.clear() }
        runCatching { if (media3ControllerLazy.isInitialized()) media3Controller.shutdown() }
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
