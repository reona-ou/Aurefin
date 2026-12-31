package dev.aurefin.desktop

import dev.aurefin.core.database.AurefinDatabase
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.designsystem.AurefinColorSchemeCache
import dev.aurefin.core.designsystem.warmUpAurefinTypography
import dev.aurefin.core.image.AurefinImageLoaderFactory
import dev.aurefin.core.image.AurefinMemoryProfile
import dev.aurefin.core.image.HctSeedColorExtractor
import dev.aurefin.core.image.MemoryTrimLevel
import dev.aurefin.core.image.warmUp
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.ClientHardwareDecodeCapabilities
import dev.aurefin.core.jellyfin.JellyfinAuthSession
import dev.aurefin.core.jellyfin.ServerAddressCodec
import dev.aurefin.core.jellyfin.ServerAddressManager
import dev.aurefin.core.player.AurefinPlayerController
import dev.aurefin.core.player.LibMpvLocator
import dev.aurefin.core.player.LibMpvPlayerController
import dev.aurefin.core.player.SystemMediaControls
import java.nio.file.Files
import dev.aurefin.core.player.WindowsD3D11DecodeProbe
import dev.aurefin.core.player.WindowsTabletModeObserver
import dev.aurefin.core.player.createDesktopSystemMediaControls
import dev.aurefin.desktop.update.AurefinBuildInfo
import dev.aurefin.desktop.update.AurefinUpdateChecker
import dev.aurefin.feature.settings.AppUpdateController
import dev.aurefin.shared.AurefinAppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

class AppContainer : AurefinAppContainer {
    override val memoryProfile: AurefinMemoryProfile = AurefinMemoryProfile.DESKTOP
    private val _memoryTrimEvents = MutableSharedFlow<MemoryTrimLevel>(extraBufferCapacity = 4)
    override val memoryTrimEvents: SharedFlow<MemoryTrimLevel> = _memoryTrimEvents.asSharedFlow()
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun dispatchMemoryTrim(level: MemoryTrimLevel) {
        _memoryTrimEvents.tryEmit(level)
    }

    fun isActivelyPlaying(): Boolean =
        playerControllerLazy.isInitialized() && playerController.state.value.isPlaying

    private val managedDatabaseLazy = lazy { AurefinDatabaseFactory.createManaged() }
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
        AurefinJellyfinClient(clientVersion = AurefinBuildInfo.version).apply {
            setHardwareCapabilitiesProvider { probeClientHardwareCapabilities() }
            setFailoverHandler { failedUrl -> serverAddressManager.tryFailoverFrom(failedUrl) }
        }
    }
    override val colorExtractor: HctSeedColorExtractor by lazy { HctSeedColorExtractor() }
    private val playerControllerLazy = lazy {
        LibMpvPlayerController.createOrFallback(
            demuxerMaxBytesMiB = memoryProfile.mpvDemuxerMaxBytesMiB,
            demuxerMaxBackBytesMiB = memoryProfile.mpvDemuxerMaxBackBytesMiB,
        )
    }
    override val playerController: AurefinPlayerController by playerControllerLazy

    override fun peekMediaEnginePath(): String? {
        if (playerControllerLazy.isInitialized()) {
            return playerController.state.value.libraryPath
        }
        return LibMpvLocator.candidateLibraryPaths()
            .firstOrNull { Files.isRegularFile(it) }
            ?.toAbsolutePath()
            ?.toString()
    }
    private val systemMediaControlsLazy = lazy { createDesktopSystemMediaControls() }
    override val systemMediaControls: SystemMediaControls by systemMediaControlsLazy
    override val updateChecker: AppUpdateController by lazy { AurefinUpdateChecker() }
    private val closed = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun probeClientHardwareCapabilities(): ClientHardwareDecodeCapabilities {
        val hw = WindowsD3D11DecodeProbe.getOrProbe()
        return ClientHardwareDecodeCapabilities(
            adapterName = hw.adapterName,
            probedByHardwareApi = hw.probedByHardwareApi,
            h264 = hw.h264,
            h264Bit10 = hw.h264Bit10,
            hevc = hw.hevc,
            hevc10Bit = hw.hevc10Bit,
            av1 = hw.av1,
            av1Bit10 = hw.av1Bit10,
            vp9 = hw.vp9,
            vp9Bit10 = hw.vp9Bit10,
            vp8 = hw.vp8,
            mpeg2 = hw.mpeg2,
            vc1 = hw.vc1,
            maxWidth = hw.maxWidth,
            maxHeight = hw.maxHeight,
        )
    }

    /**
     * Staged startup warmup tuned for ARM64:
     * - Stage 1 (immediate, zero SQLite contention): Typography discovery, OkHttp pool, default ColorScheme.
     * - Stage 2 (deferred +650ms after session + Home SQLite read settles): hydrate color_cache LRU
     *   and probe D3D11 GPU hardware video decode capabilities for Jellyfin transcode negotiation.
     * - Stage 3 (deferred +2.8s): libmpv DLL symbol table so first playback is instant without stealing
     *   HotSpot JIT CPU during initial paint.
     */
    fun warmUpAsync() {
        // Start SQLite snapshot preload immediately in parallel with AWT/Skiko window creation
        // so Frame 0 can skip the splash screen and paint Home directly.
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
        }
        // Defer non-critical CPU/allocation warmup until after Frame 0 settles so HotSpot JIT
        // and first-frame Compose layout get full CPU priority during launch.
        appScope.launch(Dispatchers.IO) {
            delay(350L)
            if (closed.get()) return@launch
            runCatching { AurefinImageLoaderFactory.warmUp() }
            runCatching { AurefinColorSchemeCache.warmUp() }
        }
        appScope.launch(Dispatchers.IO) {
            delay(1800L)
            if (closed.get()) return@launch
            runCatching { jellyfinClient.currentHardwareCapabilities() }
            // Keep libmpv-2.dll strictly on-demand (loaded on first playback behind the 140ms fade-in)
            // so pure browsing sessions never allocate 30-40 MB of native DLL/JNA memory.
        }
    }

    fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { WindowsTabletModeObserver.stopMonitoring() }
        runCatching { serverAddressManager.clearSession() }
        runCatching { appScope.cancel() }
        // Only tear down subsystems that were actually created: touching a lazy here would load
        // libmpv-2.dll / spin up the SMTC thread just to shut it down on early exit.
        runCatching { if (systemMediaControlsLazy.isInitialized()) systemMediaControls.close() }
        runCatching { if (playerControllerLazy.isInitialized()) playerController.shutdown() }
        runCatching { if (managedDatabaseLazy.isInitialized()) managedDatabaseLazy.value.close() }
    }
}
