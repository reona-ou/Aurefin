package dev.aurefin.tv

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import coil3.SingletonImageLoader
import dev.aurefin.core.database.AurefinDatabase
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.designsystem.warmUpAurefinTypography
import dev.aurefin.core.image.AurefinImageLoaderFactory
import dev.aurefin.core.image.AurefinMemoryProfile
import dev.aurefin.core.image.HctSeedColorExtractor
import dev.aurefin.core.image.MemoryTrimLevel
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.ClientHardwareDecodeCapabilities
import dev.aurefin.core.jellyfin.ServerAddressCodec
import dev.aurefin.core.jellyfin.ServerAddressManager
import dev.aurefin.core.player.AurefinPlayerController
import dev.aurefin.core.player.SystemMediaControls
import dev.aurefin.core.player.android.AndroidMediaCodecProbe
import dev.aurefin.core.player.android.AndroidMediaSessionControls
import dev.aurefin.core.player.android.Media3BufferConfig
import dev.aurefin.core.player.android.Media3PlayerController
import dev.aurefin.feature.settings.AndroidUpdateChecker
import dev.aurefin.feature.settings.AndroidUpdateTarget
import dev.aurefin.feature.settings.AppUpdateController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Standalone dependency container for `:app-android-tv`.
 *
 * Reuses `:core:*` and `:feature:*` controllers directly without pulling in `:app-shared`
 * or mobile/tablet UI shell dependencies.
 */
class TvAppContainer(
    private val appContext: Context,
) {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val closed = AtomicBoolean(false)

    private val _memoryTrimEvents = MutableSharedFlow<MemoryTrimLevel>(extraBufferCapacity = 4)
    val memoryTrimEvents: SharedFlow<MemoryTrimLevel> = _memoryTrimEvents.asSharedFlow()

    val appVersionName: String by lazy { readTvVersionName(appContext) }
    val packageName: String get() = appContext.packageName
    val activeAbi: String by lazy { resolveCurrentAbi() }
    val androidOsLabel: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"

    val memoryProfile: AurefinMemoryProfile by lazy {
        resolveTvMemoryProfile(appContext)
    }

    private val managedDatabaseLazy = lazy { AurefinDatabaseFactory.createManaged(appContext) }
    val database: AurefinDatabase get() = managedDatabaseLazy.value.database

    val localStore: AurefinLocalStore by lazy { AurefinLocalStore(database) }

    val serverAddressManager: ServerAddressManager by lazy {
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

    val jellyfinClient: AurefinJellyfinClient by lazy {
        val deviceLabel = formatTvDeviceName(Build.MANUFACTURER, Build.MODEL)
        AurefinJellyfinClient(
            clientVersion = appVersionName,
            clientName = "Aurefin TV",
            hostName = "$deviceLabel (TV)",
            configureJellyfin = {
                context = appContext
            },
        ).apply {
            setHardwareCapabilitiesProvider { tvHardwareCapabilities() }
            setPreferMpegTsHls(true)
            setFailoverHandler { failedUrl -> serverAddressManager.tryFailoverFrom(failedUrl) }
        }
    }

    val colorExtractor: HctSeedColorExtractor by lazy { HctSeedColorExtractor() }

    private val media3ControllerLazy = lazy {
        Media3PlayerController(
            appContext = appContext,
            httpClient = AurefinImageLoaderFactory.sharedHttpClient,
            bufferConfig = Media3BufferConfig(
                targetBufferBytes = memoryProfile.media3TargetBufferBytes,
                minBufferMs = memoryProfile.media3MinBufferMs,
                maxBufferMs = memoryProfile.media3MaxBufferMs,
                bufferForPlaybackMs = memoryProfile.media3BufferForPlaybackMs,
                bufferForPlaybackAfterRebufferMs = memoryProfile.media3BufferForPlaybackAfterRebufferMs,
                maxAssFontBytes = memoryProfile.media3MaxAssFontBytes,
            ),
        )
    }
    val isPlayerInitialized: Boolean get() = media3ControllerLazy.isInitialized()
    val media3Controller: Media3PlayerController by media3ControllerLazy
    val playerController: AurefinPlayerController get() = media3Controller

    private val systemMediaControlsLazy = lazy {
        AndroidMediaSessionControls(appContext, media3Controller)
    }
    val systemMediaControls: SystemMediaControls by systemMediaControlsLazy

    val updateChecker: AppUpdateController by lazy {
        AndroidUpdateChecker(
            appContext = appContext,
            currentVersionProvider = { appVersionName },
            target = AndroidUpdateTarget.Tv(activeAbi = activeAbi),
        )
    }

    fun dispatchMemoryTrim(level: MemoryTrimLevel) {
        _memoryTrimEvents.tryEmit(level)
    }

    fun clearImageMemoryCache() {
        runCatching { SingletonImageLoader.get(appContext).memoryCache?.clear() }
    }

    fun imageMemoryCacheBudgetBytes(): Long = memoryProfile.imageMemoryCacheMaxBytes

    private fun resolveTvMemoryProfile(context: Context): AurefinMemoryProfile {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val lowRamDevice = activityManager?.isLowRamDevice == true
        val memoryClassMb = activityManager?.memoryClass ?: 0
        val totalRamBytes = runCatching {
            val info = ActivityManager.MemoryInfo()
            activityManager?.getMemoryInfo(info)
            info.totalMem
        }.getOrDefault(0L)
        val tier = AurefinMemoryProfile.resolveAndroidTier(
            is64Bit = Process.is64Bit(),
            isLowRamDevice = lowRamDevice,
            memoryClassMb = memoryClassMb,
            totalRamBytes = totalRamBytes,
        )
        return AurefinMemoryProfile.forTier(tier)
    }

    private val probedCapabilities: ClientHardwareDecodeCapabilities by lazy {
        AndroidMediaCodecProbe.probe()
    }

    @Volatile
    var maxDirectPlayHeight: Int? = null
        private set

    fun setMaxDirectPlayHeight(maxHeight: Int?) {
        maxDirectPlayHeight = maxHeight
        jellyfinClient.updateHardwareCapabilities(tvHardwareCapabilities())
    }

    private fun tvHardwareCapabilities(): ClientHardwareDecodeCapabilities =
        applyDirectPlayHeightCap(probedCapabilities, maxDirectPlayHeight)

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
        runCatching { if (systemMediaControlsLazy.isInitialized()) systemMediaControls.clear() }
        runCatching { if (media3ControllerLazy.isInitialized()) media3Controller.shutdown() }
        runCatching { appScope.cancel() }
        runCatching { if (managedDatabaseLazy.isInitialized()) managedDatabaseLazy.value.close() }
    }
}

internal fun applyDirectPlayHeightCap(
    probed: ClientHardwareDecodeCapabilities,
    maxHeight: Int?,
): ClientHardwareDecodeCapabilities {
    return if (maxHeight != null && maxHeight > 0) {
        val capW = (maxHeight * 16) / 9
        probed.copy(
            maxWidth = minOf(probed.maxWidth, capW),
            maxHeight = minOf(probed.maxHeight, maxHeight),
        )
    } else {
        probed
    }
}

private fun readTvVersionName(context: Context): String = runCatching {
    context.packageManager.getPackageInfo(
        context.packageName,
        PackageManager.PackageInfoFlags.of(0),
    ).versionName
}.getOrNull()?.takeIf { it.isNotBlank() } ?: "0.4.3"

private fun formatTvDeviceName(manufacturer: String?, model: String?): String {
    val mfg = manufacturer.orEmpty().trim()
    val mdl = model.orEmpty().trim()
    return when {
        mdl.isBlank() -> mfg.ifBlank { "Android TV" }
        mfg.isBlank() -> mdl
        mdl.startsWith(mfg, ignoreCase = true) -> mdl
        else -> "$mfg $mdl"
    }
}

private fun resolveCurrentAbi(): String {
    val abis = if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS
    return abis.firstOrNull { it == "arm64-v8a" || it == "armeabi-v7a" }
        ?: abis.firstOrNull()
        ?: if (Process.is64Bit()) "arm64-v8a" else "armeabi-v7a"
}
