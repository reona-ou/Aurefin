package dev.aurefin.desktop

import dev.aurefin.core.database.AurefinDatabase
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.designsystem.AurefinColorSchemeCache
import dev.aurefin.core.designsystem.warmUpAurefinTypography
import dev.aurefin.core.image.AurefinImageLoaderFactory
import dev.aurefin.core.image.HctSeedColorExtractor
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.ClientHardwareDecodeCapabilities
import dev.aurefin.core.jellyfin.ServerAddressCodec
import dev.aurefin.core.jellyfin.ServerAddressManager
import dev.aurefin.core.player.AurefinPlayerController
import dev.aurefin.core.player.LibMpvPlayerController
import dev.aurefin.core.player.SystemMediaControls
import dev.aurefin.core.player.WindowsD3D11DecodeProbe
import dev.aurefin.desktop.update.AurefinBuildInfo
import dev.aurefin.desktop.update.AurefinUpdateChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.concurrent.thread

class AppContainer {
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AurefinDatabase by lazy { AurefinDatabaseFactory.create() }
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
        AurefinJellyfinClient(clientVersion = AurefinBuildInfo.version).apply {
            setHardwareCapabilitiesProvider { probeClientHardwareCapabilities() }
            setFailoverHandler { failedUrl -> serverAddressManager.tryFailoverFrom(failedUrl) }
        }
    }
    val colorExtractor: HctSeedColorExtractor by lazy { HctSeedColorExtractor() }
    val playerController: AurefinPlayerController by lazy { LibMpvPlayerController.createOrFallback() }
    val systemMediaControls: SystemMediaControls by lazy { SystemMediaControls.createDefault() }
    val updateChecker: AurefinUpdateChecker by lazy { AurefinUpdateChecker() }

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
        thread(isDaemon = true, name = "Aurefin-Warmup") {
            Thread.currentThread().priority = Thread.NORM_PRIORITY - 1
            runCatching { warmUpAurefinTypography() }
            runCatching { AurefinImageLoaderFactory.warmUp() }
            runCatching { AurefinColorSchemeCache.warmUp() }
            runCatching { Thread.sleep(650) }
            runCatching { jellyfinClient.currentHardwareCapabilities() }
            runCatching {
                val recentColors = kotlinx.coroutines.runBlocking {
                    localStore.loadRecentSeedColors(limit = 256)
                }
                colorExtractor.preloadMemoryCache(recentColors)
            }
            // Defer native libmpv DLL load until initial Home paint & JIT warmup have settled
            runCatching { Thread.sleep(2200) }
            runCatching { playerController }
        }
    }

    fun close() {
        runCatching { serverAddressManager.clearSession() }
        runCatching { appScope.cancel() }
        runCatching { systemMediaControls.close() }
        playerController.shutdown()
    }
}
