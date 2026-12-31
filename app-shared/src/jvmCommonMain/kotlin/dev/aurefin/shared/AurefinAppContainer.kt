package dev.aurefin.shared

import dev.aurefin.core.database.AurefinLocalStore
import dev.aurefin.core.image.AurefinMemoryProfile
import dev.aurefin.core.image.HctSeedColorExtractor
import dev.aurefin.core.image.MemoryTrimLevel
import dev.aurefin.core.jellyfin.AurefinJellyfinClient
import dev.aurefin.core.jellyfin.ServerAddressManager
import dev.aurefin.core.player.AurefinPlayerController
import dev.aurefin.core.player.SystemMediaControls
import dev.aurefin.feature.settings.AppUpdateController
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

private val EmptyMemoryTrimFlow: SharedFlow<MemoryTrimLevel> =
    MutableSharedFlow<MemoryTrimLevel>().asSharedFlow()

/**
 * Platform-neutral view of the application object graph consumed by [AurefinApp].
 *
 * `app-desktop` provides `AppContainer` (libmpv + SMTC + Windows D3D11 probe + update checker);
 * `app-android` will provide its own implementation (Media3 / mpv-android + Android update flow).
 * The shared shell only depends on this contract, never on desktop-only singletons.
 */
interface AurefinAppContainer {
    val memoryProfile: AurefinMemoryProfile get() = AurefinMemoryProfile.DESKTOP
    val memoryTrimEvents: SharedFlow<MemoryTrimLevel> get() = EmptyMemoryTrimFlow
    fun dispatchMemoryTrim(level: MemoryTrimLevel) {}
    val localStore: AurefinLocalStore
    /** Optional startup snapshot preloaded off-EDT before Window composition starts. */
    val preloadedStartup: Deferred<AurefinLocalStore.StartupSnapshot>? get() = null
    val jellyfinClient: AurefinJellyfinClient
    val serverAddressManager: ServerAddressManager
    val colorExtractor: HctSeedColorExtractor
    val playerController: AurefinPlayerController
    /** Non-initializing probe of native media engine path for Settings display. */
    fun peekMediaEnginePath(): String? = null
    val systemMediaControls: SystemMediaControls
    val updateChecker: AppUpdateController
}
