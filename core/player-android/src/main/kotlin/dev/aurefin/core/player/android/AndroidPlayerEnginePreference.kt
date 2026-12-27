package dev.aurefin.core.player.android

import dev.aurefin.core.player.AurefinPlayerController

/**
 * User-selectable playback engine on Android tablet & TV.
 */
enum class AndroidPlayerEngineType(
    val shortCode: String,
    val displayLabel: String,
) {
    MEDIA3("media3", "Media3 (ExoPlayer)"),
    MPV_ANDROID("mpv-android", "mpv-android (libass)"),
    ;

    companion object {
        fun fromShortCode(raw: String?): AndroidPlayerEngineType =
            entries.firstOrNull { it.shortCode.equals(raw?.trim(), ignoreCase = true) } ?: MEDIA3
    }
}

data class AndroidPlayerEnginePreference(
    val engineType: AndroidPlayerEngineType = AndroidPlayerEngineType.MEDIA3,
    val autoSwitchMpvOnAss: Boolean = true,
)

/**
 * ABI-aware demuxer buffer budget for `mpv-android` per roadmap §6.4:
 * tightens limits on 32-bit `armeabi-v7a` TV boxes to prevent OOM / virtual address exhaustion.
 */
data class AndroidMpvMemoryBudget(
    val demuxerMaxBytes: Long,
    val demuxerMaxBackBytes: Long,
) {
    companion object {
        private const val MIB = 1024L * 1024L

        fun forProcess(is64Bit: Boolean): AndroidMpvMemoryBudget = if (is64Bit) {
            AndroidMpvMemoryBudget(
                demuxerMaxBytes = 96L * MIB,
                demuxerMaxBackBytes = 24L * MIB,
            )
        } else {
            AndroidMpvMemoryBudget(
                demuxerMaxBytes = 24L * MIB,
                demuxerMaxBackBytes = 8L * MIB,
            )
        }
    }
}

/**
 * Seam for an optional native `mpv-android` backend.
 * Until native `.so` binaries are packaged, [NoOpAndroidMpvEngineBridge] keeps Media3 active safely.
 */
interface AndroidMpvEngineBridge {
    val isNativeLibraryAvailable: Boolean
    fun createController(memoryBudget: AndroidMpvMemoryBudget): AurefinPlayerController?
}

object NoOpAndroidMpvEngineBridge : AndroidMpvEngineBridge {
    override val isNativeLibraryAvailable: Boolean = false
    override fun createController(memoryBudget: AndroidMpvMemoryBudget): AurefinPlayerController? = null
}

/**
 * Selects the effective Android playback controller based on preference and native availability.
 */
fun resolveAndroidPlayerController(
    preference: AndroidPlayerEnginePreference,
    hasAssSubtitle: Boolean,
    mpvBridge: AndroidMpvEngineBridge,
    is64BitProcess: Boolean,
    media3Factory: () -> AurefinPlayerController,
): AurefinPlayerController {
    val wantsMpv = preference.engineType == AndroidPlayerEngineType.MPV_ANDROID ||
        (preference.autoSwitchMpvOnAss && hasAssSubtitle)
    if (wantsMpv && mpvBridge.isNativeLibraryAvailable) {
        val budget = AndroidMpvMemoryBudget.forProcess(is64BitProcess)
        mpvBridge.createController(budget)?.let { return it }
    }
    return media3Factory()
}
