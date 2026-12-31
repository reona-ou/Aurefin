package dev.aurefin.core.player.android

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.os.Build
import android.util.Log
import dev.aurefin.core.jellyfin.ClientHardwareDecodeCapabilities

/**
 * Pure descriptor extracted from [MediaCodecInfo] so codec capability parsing is unit-testable
 * on JVM without Android instrumentation.
 */
data class AndroidCodecDescriptor(
    val name: String,
    val isEncoder: Boolean,
    val isHardwareAccelerated: Boolean,
    val supportedTypes: List<String>,
    val supportsMain10: Boolean = false,
    val maxWidth: Int = 1920,
    val maxHeight: Int = 1080,
)

/**
 * Probes the Android device's real hardware video decoders via [MediaCodecList].
 */
object AndroidMediaCodecProbe {

    fun probe(): ClientHardwareDecodeCapabilities = runCatching {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        val descriptors = list.codecInfos.flatMap { info ->
            val videoTypes = info.supportedTypes.filter { it.startsWith("video/", ignoreCase = true) }
            if (info.isEncoder || !info.isHardwareAccelerated || videoTypes.isEmpty()) {
                return@flatMap emptyList()
            }
            videoTypes.map { type ->
                var main10 = false
                var maxW = 1920
                var maxH = 1080
                runCatching {
                    val caps = info.getCapabilitiesForType(type)
                    val vc = caps.videoCapabilities
                    if (vc != null) {
                        maxW = maxOf(maxW, vc.supportedWidths.upper)
                        maxH = maxOf(maxH, vc.supportedHeights.upper)
                    }
                    if (caps.profileLevels.any { pl -> isTenBitProfile(type, pl.profile) }) {
                        main10 = true
                    }
                    if (
                        !main10 &&
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        type.equals("video/hevc", ignoreCase = true) &&
                        caps.colorFormats.any { it == MediaCodecInfo.CodecCapabilities.COLOR_FormatYUVP010 }
                    ) {
                        main10 = true
                    }
                }
                AndroidCodecDescriptor(
                    name = info.name,
                    isEncoder = info.isEncoder,
                    isHardwareAccelerated = info.isHardwareAccelerated,
                    supportedTypes = listOf(type),
                    supportsMain10 = main10,
                    maxWidth = maxW,
                    maxHeight = maxH,
                )
            }
        }
        val mfg = Build.MANUFACTURER.orEmpty().trim()
        val mdl = Build.MODEL.orEmpty().trim()
        val deviceName = when {
            mdl.isBlank() -> mfg.ifBlank { "Android" }
            mfg.isBlank() -> mdl
            mdl.startsWith(mfg, ignoreCase = true) -> mdl
            else -> "$mfg $mdl"
        }
        val result = parseCodecCapabilities(
            entries = descriptors,
            adapterName = "$deviceName MediaCodec",
        )
        runCatching {
            val hevcDecoders = descriptors
                .filter { !it.isEncoder && it.supportedTypes.any { t -> t.equals("video/hevc", ignoreCase = true) } }
                .joinToString("; ") { "${it.name}(hw=${it.isHardwareAccelerated},main10=${it.supportsMain10},${it.maxWidth}x${it.maxHeight})" }
            Log.i(
                "AurefinCodecProbe",
                "probed hevc=${result.hevc} hevc10Bit=${result.hevc10Bit} av1=${result.av1} vp9=${result.vp9} max=${result.maxWidth}x${result.maxHeight} | hevcDecoders=[$hevcDecoders]",
            )
        }
        result
    }.getOrElse {
        ClientHardwareDecodeCapabilities(
            adapterName = "Android MediaCodec (fallback)",
            probedByHardwareApi = false,
            h264 = true,
            h264Bit10 = false,
            hevc = false,
            hevc10Bit = false,
            av1 = false,
            av1Bit10 = false,
            vp9 = false,
            vp9Bit10 = false,
            maxWidth = 1920,
            maxHeight = 1080,
        )
    }

    /**
     * Pure capability parser mapping codec descriptors to [ClientHardwareDecodeCapabilities].
     */
    fun parseCodecCapabilities(
        entries: List<AndroidCodecDescriptor>,
        adapterName: String = "Android MediaCodec",
    ): ClientHardwareDecodeCapabilities {
        val hwDecoders = entries.filter { !it.isEncoder && it.isHardwareAccelerated }
        var h264 = false
        var hevc = false
        var hevc10Bit = false
        var av1 = false
        var av1Bit10 = false
        var vp9 = false
        var vp9Bit10 = false
        var maxWidth = 1920
        var maxHeight = 1080

        for (entry in hwDecoders) {
            for (rawMime in entry.supportedTypes) {
                val mime = rawMime.lowercase()
                when (mime) {
                    "video/avc" -> {
                        h264 = true
                        maxWidth = maxOf(maxWidth, entry.maxWidth)
                        maxHeight = maxOf(maxHeight, entry.maxHeight)
                    }
                    "video/hevc" -> {
                        hevc = true
                        if (entry.supportsMain10) hevc10Bit = true
                        maxWidth = maxOf(maxWidth, entry.maxWidth)
                        maxHeight = maxOf(maxHeight, entry.maxHeight)
                    }
                    "video/av01" -> {
                        av1 = true
                        if (entry.supportsMain10) av1Bit10 = true
                        maxWidth = maxOf(maxWidth, entry.maxWidth)
                        maxHeight = maxOf(maxHeight, entry.maxHeight)
                    }
                    "video/x-vnd.on2.vp9" -> {
                        vp9 = true
                        if (entry.supportsMain10) vp9Bit10 = true
                        maxWidth = maxOf(maxWidth, entry.maxWidth)
                        maxHeight = maxOf(maxHeight, entry.maxHeight)
                    }
                }
            }
        }

        return ClientHardwareDecodeCapabilities(
            adapterName = adapterName,
            probedByHardwareApi = hwDecoders.isNotEmpty(),
            h264 = h264 || hwDecoders.isEmpty(),
            h264Bit10 = false,
            hevc = hevc,
            hevc10Bit = hevc10Bit,
            av1 = av1,
            av1Bit10 = av1Bit10,
            vp9 = vp9,
            vp9Bit10 = vp9Bit10,
            vp8 = false,
            mpeg2 = false,
            vc1 = false,
            maxWidth = maxWidth.coerceAtLeast(1920),
            maxHeight = maxHeight.coerceAtLeast(1080),
        )
    }

    private fun isTenBitProfile(mime: String, profile: Int): Boolean = when (mime.lowercase()) {
        "video/hevc" -> profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10 ||
            profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10 ||
            profile == MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10HDR10Plus
        "video/av01" -> profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10 ||
            profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10 ||
            profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10HDR10Plus
        "video/x-vnd.on2.vp9" -> profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2 ||
            profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR ||
            profile == MediaCodecInfo.CodecProfileLevel.VP9Profile2HDR10Plus
        else -> false
    }
}
