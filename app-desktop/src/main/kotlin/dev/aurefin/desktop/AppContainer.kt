package dev.aurefin.desktop

import coil3.PlatformContext
import coil3.SingletonImageLoader
import dev.aurefin.core.database.AurefinDatabase
import dev.aurefin.core.database.AurefinDatabaseFactory
import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.database.CachedLibraryView
import dev.aurefin.core.database.CachedMediaItem
import dev.aurefin.core.database.CachedSession
import dev.aurefin.core.database.HomeSectionKey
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
import dev.aurefin.shared.activateSession
import kotlinx.coroutines.CompletableDeferred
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
import org.jetbrains.skiko.Library as SkikoLibrary

class AppContainer(
    private val trainingMode: Boolean = false,
) : AurefinAppContainer {
    override val memoryProfile: AurefinMemoryProfile = AurefinMemoryProfile.DESKTOP
    private val _memoryTrimEvents = MutableSharedFlow<MemoryTrimLevel>(extraBufferCapacity = 4)
    override val memoryTrimEvents: SharedFlow<MemoryTrimLevel> = _memoryTrimEvents.asSharedFlow()
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val firstFrameRendered = CompletableDeferred<Unit>()

    fun onFirstFrameRendered() {
        firstFrameRendered.complete(Unit)
    }

    override fun dispatchMemoryTrim(level: MemoryTrimLevel) {
        _memoryTrimEvents.tryEmit(level)
    }

    fun isActivelyPlaying(): Boolean =
        playerControllerLazy.isInitialized() && playerController.state.value.isPlaying

    private val managedDatabaseLazy = lazy {
        if (trainingMode) {
            AurefinDatabaseFactory.createManaged(path = null)
        } else {
            AurefinDatabaseFactory.createManaged()
        }
    }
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
     * Populates the isolated in-memory SQLite DB during `aurefin.aot.trainingMode=true` with a
     * synthetic offline session + sample home sections (zero image URLs, zero network calls) so
     * JDK 25 AOT recording captures AuthenticatedShell, HomeScreen, HomeController, LazyRow/Column,
     * SQLDelight queries, and DPAPI token round-trip instead of only the empty Login screen.
     */
    private suspend fun seedAotTrainingDatabase() {
        val now = System.currentTimeMillis()
        val serverId = "aot-training-server"
        val userId = "00000000-0000-4000-8000-000000000001"
        localStore.setPreference(AurefinLocalStore.PREF_SERVER_AUTO_SWITCH, "false")
        localStore.saveActiveSession(
            CachedSession(
                serverId = serverId,
                serverName = "AOT Training",
                serverUrl = "http://127.0.0.1:1",
                userId = userId,
                username = "aot",
                accessToken = "aot-offline-token",
                deviceId = "aot-training-device",
                isActive = true,
                updatedAt = now,
            ),
        )
        localStore.syncLibraries(
            serverId = serverId,
            libraries = listOf(
                CachedLibraryView(
                    id = "aot-lib-movies",
                    serverId = serverId,
                    name = "Movies",
                    collectionType = "movies",
                    imageTag = null,
                    sortOrder = 0,
                ),
                CachedLibraryView(
                    id = "aot-lib-shows",
                    serverId = serverId,
                    name = "Shows",
                    collectionType = "tvshows",
                    imageTag = null,
                    sortOrder = 1,
                ),
            ),
        )
        val sampleItems = listOf(
            CachedMediaItem(
                id = "aot-item-1",
                serverId = serverId,
                parentId = "aot-lib-movies",
                itemType = "Movie",
                name = "AOT Sample Feature",
                seriesName = null,
                seriesId = null,
                seasonNumber = null,
                episodeNumber = null,
                productionYear = 2026,
                communityRating = 8.4,
                officialRating = "PG-13",
                runtimeTicks = 72_000_000_000L,
                playbackPositionTicks = 18_000_000_000L,
                played = false,
                primaryImageTag = null,
                backdropImageTag = null,
                backdropItemId = null,
                videoResolution = "1080p",
                videoRange = "SDR",
                audioChannels = "5.1",
            ),
            CachedMediaItem(
                id = "aot-item-2",
                serverId = serverId,
                parentId = "aot-lib-shows",
                itemType = "Episode",
                name = "Pilot",
                seriesName = "AOT Sample Series",
                seriesId = "aot-series-1",
                seasonNumber = 1,
                episodeNumber = 1,
                productionYear = 2026,
                communityRating = 8.9,
                officialRating = "TV-14",
                runtimeTicks = 28_000_000_000L,
                playbackPositionTicks = 0L,
                played = false,
                primaryImageTag = null,
                backdropImageTag = null,
                backdropItemId = null,
                videoResolution = "4K",
                videoRange = "HDR",
                audioChannels = "5.1",
            ),
        )
        localStore.syncHomeSection(serverId, HomeSectionKey.HERO, sampleItems)
        localStore.syncHomeSection(serverId, HomeSectionKey.CONTINUE_WATCHING, listOf(sampleItems.first()))
        localStore.syncHomeSection(serverId, HomeSectionKey.NEXT_UP, listOf(sampleItems.last()))
        localStore.syncHomeSection(serverId, HomeSectionKey.LATEST, sampleItems)
    }

    /**
     * Staged startup warmup tuned to keep Frame 0 uncontended:
     * - Stage 1 (immediate, parallel with AWT/Skiko init): Skiko native DLL preload + SQLite
     *   snapshot & session restore + Typography discovery on IO.
     * - Stage 2 (after Frame 0 presented + 150ms): Coil ImageLoader pool & ColorScheme cache warmup
     *   (plus offline Jellyfin/Coil classload warmup during AOT training).
     * - Stage 3 (after Frame 0 presented + 1200ms): probe D3D11 GPU hardware video decode capabilities
     *   so the 80-profile driver probe never competes with window creation or first paint.
     */
    fun warmUpAsync(startupT0Ns: Long = System.nanoTime()) {
        val logStartup = System.getProperty("aurefin.debug.startup") == "true"
        // Preload native skiko-windows-*.dll + icudtl.dat off-EDT in parallel with AWT Toolkit init.
        appScope.launch(Dispatchers.IO) {
            runCatching { SkikoLibrary.load() }
        }
        // Start SQLite snapshot preload immediately in parallel with AWT/Skiko window creation
        // so Frame 0 can skip the splash screen and paint Home directly.
        _preloadedStartup = appScope.async(Dispatchers.IO) {
            if (trainingMode) {
                runCatching { seedAotTrainingDatabase() }
            }
            val snapshot = localStore.loadStartupSnapshot()
            val saved = snapshot.activeSession
            if (saved != null) {
                activateSession(session = saved, preferences = snapshot.preferences)
            }
            if (logStartup) {
                val elapsedMs = (System.nanoTime() - startupT0Ns) / 1_000_000L
                println("[Aurefin][STARTUP] +${elapsedMs}ms db_snapshot_ready hasSession=${saved != null}")
            }
            snapshot
        }
        appScope.launch(Dispatchers.IO) {
            runCatching { warmUpAurefinTypography() }
        }
        // Wait until Frame 0 is actually presented before running secondary warmups so HotSpot JIT,
        // Skiko D3D12 init, and first-frame Compose layout get full CPU/driver priority.
        appScope.launch(Dispatchers.IO) {
            firstFrameRendered.await()
            delay(if (trainingMode) 50L else 150L)
            if (closed.get()) return@launch
            runCatching { AurefinImageLoaderFactory.warmUp() }
            runCatching { AurefinColorSchemeCache.warmUp() }
            if (trainingMode) {
                runCatching { SingletonImageLoader.get(PlatformContext.INSTANCE) }
                runCatching { jellyfinClient.warmUpForAotTraining() }
            }
        }
        if (!trainingMode) {
            appScope.launch(Dispatchers.IO) {
                firstFrameRendered.await()
                delay(1200L)
                if (closed.get()) return@launch
                runCatching { jellyfinClient.currentHardwareCapabilities() }
                // Keep libmpv-2.dll strictly on-demand (loaded on first playback behind the 140ms fade-in)
                // so pure browsing sessions never allocate 30-40 MB of native DLL/JNA memory.
            }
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
