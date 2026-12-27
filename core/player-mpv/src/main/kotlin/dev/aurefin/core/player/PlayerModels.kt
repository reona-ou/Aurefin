@file:JvmName("MpvPlayerModelsKt")

package dev.aurefin.core.player

/**
 * Maps platform-neutral [HardwareDecodeMode] options to Windows `libmpv` `hwdec` values.
 */
fun HardwareDecodeMode.toMpvHwdecValue(): String = when (this) {
    HardwareDecodeMode.HARDWARE_DIRECT -> "d3d11va"
    HardwareDecodeMode.HARDWARE_COPY -> "d3d11va-copy"
    HardwareDecodeMode.AUTO_SAFE -> "auto-safe"
    HardwareDecodeMode.SOFTWARE -> "no"
}

fun hardwareDecodeModeFromMpvValue(raw: String?): HardwareDecodeMode = when (raw?.trim()?.lowercase()) {
    "d3d11va" -> HardwareDecodeMode.HARDWARE_DIRECT
    "d3d11va-copy" -> HardwareDecodeMode.HARDWARE_COPY
    "auto-safe" -> HardwareDecodeMode.AUTO_SAFE
    "no" -> HardwareDecodeMode.SOFTWARE
    else -> HardwareDecodeMode.HARDWARE_DIRECT
}
