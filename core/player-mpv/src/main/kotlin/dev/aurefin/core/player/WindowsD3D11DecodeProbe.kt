package dev.aurefin.core.player

import com.sun.jna.Memory
import com.sun.jna.Native
import com.sun.jna.Pointer
import com.sun.jna.Structure
import com.sun.jna.platform.win32.COM.Unknown
import com.sun.jna.platform.win32.Guid
import com.sun.jna.platform.win32.WinNT
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference
import com.sun.jna.win32.StdCallLibrary
import com.sun.jna.win32.W32APIOptions
import java.util.Locale

/**
 * Snapshot of the current device's real GPU hardware video decode capabilities,
 * probed directly from Windows D3D11 Video (`ID3D11VideoDevice`) — the exact same
 * D3D11VA driver stack used by libmpv (`hwdec=d3d11va`).
 */
data class HardwareDecodeCapabilities(
    val adapterName: String? = null,
    val probedByHardwareApi: Boolean = false,
    val h264: Boolean = true,
    val h264Bit10: Boolean = false,
    val hevc: Boolean = true,
    val hevc10Bit: Boolean = true,
    val av1: Boolean = false,
    val av1Bit10: Boolean = false,
    val vp9: Boolean = true,
    val vp9Bit10: Boolean = false,
    val vp8: Boolean = false,
    val mpeg2: Boolean = false,
    val vc1: Boolean = false,
    val maxWidth: Int = 3840,
    val maxHeight: Int = 2160,
    val rawProfileCount: Int = 0,
) {
    fun summaryLabel(): String {
        val codecs = buildList {
            if (h264) add(if (h264Bit10) "H.264 10-bit" else "H.264 8-bit")
            if (hevc) add(if (hevc10Bit) "HEVC 10-bit" else "HEVC 8-bit")
            if (av1) add(if (av1Bit10) "AV1 10-bit" else "AV1 8-bit")
            if (vp9) add(if (vp9Bit10) "VP9 10-bit" else "VP9 8-bit")
        }.joinToString(" / ").ifBlank { "仅基础软解" }
        val res = when {
            maxWidth >= 7680 -> "8K"
            maxWidth >= 3840 -> "4K"
            else -> "1080p"
        }
        val gpu = adapterName?.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
        return "$gpu$codecs ($res)"
    }
}

/**
 * Queries Windows `ID3D11VideoDevice` via JNA COM vtables (x64 & ARM64 compatible, zero extra deps)
 * to discover the exact hardware video decoder profiles exposed by the active GPU driver.
 */
object WindowsD3D11DecodeProbe {
    private val isWindows: Boolean =
        System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)

    private const val D3D_DRIVER_TYPE_HARDWARE = 1
    private const val D3D11_CREATE_DEVICE_VIDEO_SUPPORT = 0x800
    private const val D3D11_SDK_VERSION = 7
    private const val DXGI_FORMAT_NV12 = 103
    private const val DXGI_FORMAT_P010 = 104

    // COM Interface IIDs
    private val IID_IDXGIDEVICE = Guid.IID("{54EC77FA-1377-44E6-8C32-88FD5F44C84C}")
    private val IID_ID3D11VIDEODEVICE = Guid.IID("{10EC4D5B-975A-4689-B9E4-D0AAC30FE333}")

    // Standard D3D11 / DXVA2 Video Decoder Profile GUIDs (normalized uppercase without braces)
    private val H264_PROFILES = setOf(
        "1B81BE68-A0C7-11D3-B984-00C04F2E73C5", // H264_VLD_NOFGT
        "1B81BE69-A0C7-11D3-B984-00C04F2E73C5", // H264_VLD_FGT
        "D79BE8DA-0CF1-4C81-B82A-69A4E236F43D", // H264_VLD_WITHFMOASO_NOFGT
        "1B81BE64-A0C7-11D3-B984-00C04F2E73C5", // H264_VLD_MULTIVIEW_NOFGT
        "1B81BE65-A0C7-11D3-B984-00C04F2E73C5", // H264_VLD_STEREO_PROGRESSIVE_NOFGT
        "1B81BE66-A0C7-11D3-B984-00C04F2E73C5", // H264_VLD_STEREO_NOFGT
    )
    private const val HEVC_MAIN_GUID = "5B11D51B-2F4C-4452-BCC3-09F2A1160CC0"
    private const val HEVC_MAIN10_GUID = "107AF0E0-EF1A-4D19-ABA8-67A163073D13"
    private const val VP9_PROFILE0_GUID = "463707F8-A1D0-4585-876D-83AA6D60B89E"
    private const val VP9_10BIT_PROFILE2_GUID = "A4C749EF-6ECF-48AA-8448-50A7A1165FF7"
    private const val AV1_PROFILE0_GUID = "B8BE4CCB-CF53-46BA-8D59-D6B8A6DA5D2A"
    private const val AV1_PROFILE1_GUID = "6936FF0F-45B1-4163-9CC1-646EF6946108"
    private const val VP8_VLD_GUID = "90B899EA-3A62-4705-88B3-8DF04B2744E7"
    private val MPEG2_PROFILES = setOf(
        "EE27417F-5E28-4E65-BEEA-1D26B508ADC9", // MPEG2_VLD
        "E07EC519-E651-4CD6-AC84-1370CCEEC851", // MPEG2and1_VLD
    )
    private val VC1_PROFILES = setOf(
        "1B81BEA3-A0C7-11D3-B984-00C04F2E73C5", // VC1_VLD
        "A74CCAE2-F466-45AE-86F5-AB8BE8AF8483", // VC1_D2010
    )

    @Volatile
    private var cached: HardwareDecodeCapabilities? = null
    private val lock = Any()

    fun getOrProbe(): HardwareDecodeCapabilities {
        cached?.let { return it }
        synchronized(lock) {
            cached?.let { return it }
            val result = probeUncached()
            cached = result
            return result
        }
    }

    fun probeUncached(): HardwareDecodeCapabilities {
        if (!isWindows) return fallbackDefaults()
        return runCatching { probeD3D11VideoDevice() }.getOrElse { err ->
            println("[Aurefin][hwdec-probe] D3D11 probe failed (${err.message}), using safe defaults")
            fallbackDefaults()
        }
    }

    internal fun fallbackDefaults(): HardwareDecodeCapabilities {
        val arch = System.getProperty("os.arch").orEmpty().lowercase(Locale.US)
        val isArm = arch.contains("aarch64") || arch.contains("arm")
        return HardwareDecodeCapabilities(
            adapterName = if (isArm) "ARM64 Fallback" else "Desktop Fallback",
            probedByHardwareApi = false,
            h264 = true,
            h264Bit10 = false,
            hevc = true,
            hevc10Bit = true,
            av1 = false,
            av1Bit10 = false,
            vp9 = true,
            vp9Bit10 = false,
            vp8 = false,
            mpeg2 = !isArm,
            vc1 = !isArm,
            maxWidth = 3840,
            maxHeight = 2160,
        )
    }

    private fun probeD3D11VideoDevice(): HardwareDecodeCapabilities {
        val d3d11 = Native.load("d3d11", D3D11Library::class.java, W32APIOptions.DEFAULT_OPTIONS)
        val deviceRef = PointerByReference()
        val contextRef = PointerByReference()

        var hr = d3d11.D3D11CreateDevice(
            null,
            D3D_DRIVER_TYPE_HARDWARE,
            null,
            D3D11_CREATE_DEVICE_VIDEO_SUPPORT,
            null,
            0,
            D3D11_SDK_VERSION,
            deviceRef,
            null,
            contextRef,
        )
        if (hr < 0 || deviceRef.value == null) {
            hr = d3d11.D3D11CreateDevice(
                null,
                D3D_DRIVER_TYPE_HARDWARE,
                null,
                0,
                null,
                0,
                D3D11_SDK_VERSION,
                deviceRef,
                null,
                contextRef,
            )
        }
        if (hr < 0 || deviceRef.value == null) {
            error("D3D11CreateDevice failed hr=0x${hr.toUInt().toString(16)}")
        }

        val deviceCom = ComObject(deviceRef.value)
        val contextCom = contextRef.value?.let { ComObject(it) }
        var dxgiDeviceCom: ComObject? = null
        var adapterCom: ComObject? = null
        var videoDeviceCom: ComObject? = null

        try {
            // 1. Read GPU adapter name via IDXGIDevice -> IDXGIAdapter::GetDesc
            var adapterName: String? = null
            val dxgiPtrRef = PointerByReference()
            if (deviceCom.queryInterface(IID_IDXGIDEVICE, dxgiPtrRef) >= 0 && dxgiPtrRef.value != null) {
                dxgiDeviceCom = ComObject(dxgiPtrRef.value)
                val adapterPtrRef = PointerByReference()
                if (dxgiDeviceCom.invokeInt(7, adapterPtrRef) >= 0 && adapterPtrRef.value != null) {
                    adapterCom = ComObject(adapterPtrRef.value)
                    // DXGI_ADAPTER_DESC is 312 bytes on 64-bit; first 256 bytes are WCHAR Description[128]
                    val descBuf = Memory(384)
                    descBuf.clear()
                    if (adapterCom.invokeInt(8, descBuf) >= 0) {
                        adapterName = descBuf.getWideString(0).trim().takeIf { it.isNotBlank() }
                    }
                }
            }

            // 2. Query ID3D11VideoDevice & enumerate hardware decoder profile GUIDs
            val videoPtrRef = PointerByReference()
            val videoHr = deviceCom.queryInterface(IID_ID3D11VIDEODEVICE, videoPtrRef)
            if (videoHr < 0 || videoPtrRef.value == null) {
                error("QueryInterface(ID3D11VideoDevice) failed hr=0x${videoHr.toUInt().toString(16)}")
            }
            videoDeviceCom = ComObject(videoPtrRef.value)

            val profileCount = videoDeviceCom.invokeInt(11).coerceIn(0, 512)
            val discovered = LinkedHashMap<String, Guid.GUID>(profileCount)
            for (i in 0 until profileCount) {
                val guid = Guid.GUID()
                val gHr = videoDeviceCom.invokeInt(12, i, guid)
                if (gHr >= 0) {
                    guid.read()
                    val norm = normalizeGuid(guid)
                    discovered[norm] = guid
                }
            }

            fun supportsFormat(guid: Guid.GUID?, dxgiFormat: Int): Boolean {
                if (guid == null) return false
                val supported = IntByReference(0)
                val cHr = videoDeviceCom.invokeInt(13, guid, dxgiFormat, supported)
                return cHr >= 0 && supported.value != 0
            }

            fun supportsResolution(guid: Guid.GUID?, width: Int, height: Int, dxgiFormat: Int): Boolean {
                if (guid == null) return false
                val desc = D3D11VideoDecoderDesc(guid, width, height, dxgiFormat)
                desc.write()
                val countRef = IntByReference(0)
                val cHr = videoDeviceCom.invokeInt(14, desc, countRef)
                return cHr >= 0 && countRef.value > 0
            }

            val h264Guid = H264_PROFILES.firstNotNullOfOrNull { discovered[it] }
            val hevcMainGuid = discovered[HEVC_MAIN_GUID]
            val hevcMain10Guid = discovered[HEVC_MAIN10_GUID]
            val vp9MainGuid = discovered[VP9_PROFILE0_GUID]
            val vp9Bit10Guid = discovered[VP9_10BIT_PROFILE2_GUID]
            val av1MainGuid = discovered[AV1_PROFILE0_GUID] ?: discovered[AV1_PROFILE1_GUID]

            val hasH264 = h264Guid != null && supportsFormat(h264Guid, DXGI_FORMAT_NV12)
            val hasHevc8 = hevcMainGuid != null && supportsFormat(hevcMainGuid, DXGI_FORMAT_NV12)
            val hasHevc10 = hevcMain10Guid != null && supportsFormat(hevcMain10Guid, DXGI_FORMAT_P010)
            val hasHevc = hasHevc8 || hasHevc10
            val hasVp9 = vp9MainGuid != null && supportsFormat(vp9MainGuid, DXGI_FORMAT_NV12)
            val hasVp9Bit10 = vp9Bit10Guid != null && supportsFormat(vp9Bit10Guid, DXGI_FORMAT_P010)
            val hasAv1 = av1MainGuid != null && (
                supportsFormat(av1MainGuid, DXGI_FORMAT_NV12) ||
                    supportsFormat(av1MainGuid, DXGI_FORMAT_P010)
                )
            val hasAv1Bit10 = av1MainGuid != null && supportsFormat(av1MainGuid, DXGI_FORMAT_P010)
            val hasVp8 = discovered[VP8_VLD_GUID] != null
            val hasMpeg2 = MPEG2_PROFILES.any { it in discovered }
            val hasVc1 = VC1_PROFILES.any { it in discovered }

            // Probe practical max resolution using primary modern codec (HEVC -> H.264)
            val probeGuid = hevcMain10Guid ?: hevcMainGuid ?: h264Guid
            val probeFmt = if (probeGuid === hevcMain10Guid) DXGI_FORMAT_P010 else DXGI_FORMAT_NV12
            val (maxW, maxH) = when {
                supportsResolution(probeGuid, 7680, 4320, probeFmt) -> 7680 to 4320
                supportsResolution(probeGuid, 3840, 2160, probeFmt) -> 3840 to 2160
                else -> 1920 to 1080
            }

            val caps = HardwareDecodeCapabilities(
                adapterName = adapterName,
                probedByHardwareApi = true,
                h264 = hasH264,
                // D3D11VA/DXVA2 does not expose standard hardware H.264 10-bit (Hi10P) decode
                h264Bit10 = false,
                hevc = hasHevc,
                hevc10Bit = hasHevc10,
                av1 = hasAv1,
                av1Bit10 = hasAv1Bit10,
                vp9 = hasVp9 || hasVp9Bit10,
                vp9Bit10 = hasVp9Bit10,
                vp8 = hasVp8,
                mpeg2 = hasMpeg2,
                vc1 = hasVc1,
                maxWidth = maxW,
                maxHeight = maxH,
                rawProfileCount = profileCount,
            )
            println("[Aurefin][hwdec-probe] ${caps.summaryLabel()} (profiles=$profileCount)")
            return caps
        } finally {
            runCatching { videoDeviceCom?.Release() }
            runCatching { adapterCom?.Release() }
            runCatching { dxgiDeviceCom?.Release() }
            runCatching { contextCom?.Release() }
            runCatching { deviceCom.Release() }
        }
    }

    private fun normalizeGuid(guid: Guid.GUID): String {
        return guid.toGuidString().trim().removePrefix("{").removeSuffix("}").uppercase(Locale.US)
    }

    private interface D3D11Library : StdCallLibrary {
        fun D3D11CreateDevice(
            pAdapter: Pointer?,
            driverType: Int,
            software: Pointer?,
            flags: Int,
            pFeatureLevels: Pointer?,
            featureLevels: Int,
            sdkVersion: Int,
            ppDevice: PointerByReference,
            pFeatureLevel: IntByReference?,
            ppImmediateContext: PointerByReference,
        ): Int
    }

    @Structure.FieldOrder("decoderGuid", "SampleWidth", "SampleHeight", "OutputFormat")
    class D3D11VideoDecoderDesc(
        @JvmField var decoderGuid: Guid.GUID = Guid.GUID(),
        @JvmField var SampleWidth: Int = 0,
        @JvmField var SampleHeight: Int = 0,
        @JvmField var OutputFormat: Int = DXGI_FORMAT_NV12,
    ) : Structure()

    private class ComObject(pointer: Pointer) : Unknown(pointer) {
        fun queryInterface(iid: Guid.IID, ppv: PointerByReference): Int {
            val hr: WinNT.HRESULT = QueryInterface(Guid.REFIID(iid), ppv)
            return hr.toInt()
        }

        fun invokeInt(vtableId: Int, vararg args: Any?): Int {
            val fullArgs = Array<Any?>(args.size + 1) { idx ->
                if (idx == 0) pointer else args[idx - 1]
            }
            return _invokeNativeInt(vtableId, fullArgs)
        }
    }
}
