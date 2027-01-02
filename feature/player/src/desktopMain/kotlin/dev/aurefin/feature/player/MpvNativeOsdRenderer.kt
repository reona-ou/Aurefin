package dev.aurefin.feature.player

import dev.aurefin.core.designsystem.AurefinStringsRuntime
import dev.aurefin.core.designsystem.LocalAurefinStrings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import dev.aurefin.core.jellyfin.JellyfinPlaybackPlan
import dev.aurefin.core.player.DesktopHwndPlayerController
import dev.aurefin.core.player.PlayerEngineState
import dev.aurefin.core.player.PlayerStatsState
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Formats and pushes passive desktop player overlays (Stats for Nerds, action Toast, gesture HUD)
 * directly into libmpv's `osd-overlay` (`ass-events`) pipeline so the transparent Compose window
 * stays hidden during steady playback and Windows DirectFlip / MPO remains unbroken.
 */
internal object MpvNativeOsdRenderer {
    const val OVERLAY_ID_STATS = 1
    const val OVERLAY_ID_TOAST = 2
    const val OVERLAY_ID_GESTURE_HUD = 3

    private const val FONT_FAMILY = "Microsoft YaHei UI"

    /**
     * Computes an aspect-matched virtual ASS canvas (`resX x 1080`) from the physical/logical
     * video surface bounds so text and rounded cards never stretch or clip on 21:9 or split windows.
     */
    fun computeVirtualResolution(boundsWidth: Int, boundsHeight: Int): Pair<Int, Int> {
        val resY = 1080
        val resX = if (boundsWidth > 0 && boundsHeight > 0) {
            ((resY.toDouble() * boundsWidth) / boundsHeight).roundToInt().coerceIn(720, 3840)
        } else {
            1920
        }
        return resX to resY
    }

    /**
     * Escapes text for libass `ass-events`:
     * - Strips `\r` and flattens `\n` into spaces (in `ass-events`, raw `\n` starts a new event line).
     * - Inserts a word-joiner (`\u2060`) after `\` so libass never treats `\N`, `\n`, `\h` as tags.
     * - Escapes `{` and `}` so literal braces never open override blocks.
     */
    fun escapeAssText(raw: String): String = raw
        .replace("\r", "")
        .replace("\n", " ")
        .replace("\\", "\\\u2060")
        .replace("{", "\\{")
        .replace("}", "\\}")

    /**
     * Generates an ASS `\p1` vector drawing path for a rounded rectangle of size [width] x [height]
     * with corner radius [radius] using cubic Beziers.
     */
    fun buildRoundedRectAssPath(width: Int, height: Int, radius: Int): String {
        val w = width.coerceAtLeast(2)
        val h = height.coerceAtLeast(2)
        val r = radius.coerceIn(0, minOf(w, h) / 2)
        if (r == 0) {
            return "m 0 0 l $w 0 $w $h 0 $h"
        }
        // Standard cubic Bezier circle approximation k ~= 0.5523
        val c = (r * 0.4477).roundToInt()
        return buildString {
            append("m ").append(r).append(' ').append(0)
            append(" l ").append(w - r).append(' ').append(0)
            append(" b ").append(w - c).append(' ').append(0).append(' ')
                .append(w).append(' ').append(c).append(' ')
                .append(w).append(' ').append(r)
            append(" l ").append(w).append(' ').append(h - r)
            append(" b ").append(w).append(' ').append(h - c).append(' ')
                .append(w - c).append(' ').append(h).append(' ')
                .append(w - r).append(' ').append(h)
            append(" l ").append(r).append(' ').append(h)
            append(" b ").append(c).append(' ').append(h).append(' ')
                .append(0).append(' ').append(h - c).append(' ')
                .append(0).append(' ').append(h - r)
            append(" l ").append(0).append(' ').append(r)
            append(" b ").append(0).append(' ').append(c).append(' ')
                .append(c).append(' ').append(0).append(' ')
                .append(r).append(' ').append(0)
        }
    }

    fun buildStatsAssEvents(
        stats: PlayerStatsState,
        bufferedTenths: Int,
        plan: JellyfinPlaybackPlan?,
        mpvState: PlayerEngineState,
        startX: Int,
        topY: Int,
        isTouch: Boolean,
    ): String {
        val resolutionText = when {
            stats.videoWidth > 0 && stats.videoHeight > 0 -> "${stats.videoWidth}×${stats.videoHeight}"
            !plan?.videoResolution.isNullOrBlank() -> plan.videoResolution.orEmpty()
            else -> "-"
        }
        val codecText = listOfNotNull(
            stats.videoFormat?.uppercase() ?: stats.videoCodec ?: plan?.videoCodec,
            stats.hwPixelFormat ?: stats.pixelFormat,
        ).joinToString(" / ").ifBlank { "-" }

        val colorText = listOfNotNull(
            plan?.videoRange,
            stats.colorPrimaries?.uppercase(),
            stats.colorGamma?.uppercase(),
        ).distinct().joinToString(" · ").ifBlank { "SDR" }

        val fpsText = buildString {
            val activeFps = if (stats.estimatedFps > 0.5) stats.estimatedFps else stats.containerFps
            if (activeFps > 0.5) {
                append(String.format(Locale.US, "%.2f fps", activeFps))
            } else {
                append("-")
            }
            if (stats.displayFps > 1.0) {
                append(String.format(Locale.US, AurefinStringsRuntime.current.player.displayHzFormat, stats.displayFps))
            }
        }

        val fallbackSourceVideoBps = plan?.sourceVideoBitrateBps?.takeIf { it > 0L } ?: 0L
        val videoBitrateLabel: String
        val videoBitrateText: String
        when {
            stats.videoBitrateBps > 0L -> {
                videoBitrateLabel = if (stats.videoBitrateIsMuxed) AurefinStringsRuntime.current.player.bitrateMuxedHls else AurefinStringsRuntime.current.player.bitrateLiveVideo
                videoBitrateText = String.format(Locale.US, "%.2f Mbps", stats.videoBitrateBps / 1_000_000.0)
            }
            fallbackSourceVideoBps > 0L -> {
                videoBitrateLabel = AurefinStringsRuntime.current.player.bitrateSourceVideo
                videoBitrateText = String.format(Locale.US, "%.2f Mbps", fallbackSourceVideoBps / 1_000_000.0)
            }
            else -> {
                videoBitrateLabel = AurefinStringsRuntime.current.player.bitrateLiveVideo
                videoBitrateText = "-"
            }
        }

        val audioText = buildList {
            stats.audioCodec?.uppercase()?.let { add(it) }
            if (stats.audioChannels > 0) {
                val chLabel = when (stats.audioChannels) {
                    2 -> "2.0"
                    6 -> "5.1"
                    8 -> "7.1"
                    else -> "${stats.audioChannels}ch"
                }
                add(chLabel)
            }
            if (stats.audioSampleRate > 0) {
                add(String.format(Locale.US, "%.1f kHz", stats.audioSampleRate / 1000.0))
            }
            val effectiveAudioBps = stats.audioBitrateBps.takeIf { it > 0L }
            val fallbackAudioBps = plan?.sourceAudioBitrateBps()
            when {
                effectiveAudioBps != null -> add("${effectiveAudioBps / 1000} kbps")
                fallbackAudioBps != null -> add("${fallbackAudioBps / 1000} kbps${AurefinStringsRuntime.current.player.sourceSuffix}")
            }
        }.joinToString(" · ").ifBlank { "-" }

        val ps = AurefinStringsRuntime.current.player
        val rows = listOf(
            ps.statsTransportContainer to (plan?.transportContainerLabel ?: "-"),
            ps.statsRenderHwdec to "${mpvState.backendName} · ${stats.hwdecCurrent}",
            ps.statsVideoSpecs to "$resolutionText ($codecText)",
            ps.statsColorRange to colorText,
            ps.statsFpsRefresh to fpsText,
            videoBitrateLabel to videoBitrateText,
            ps.statsAudioStream to audioText,
            ps.statsDroppedFrames to "${stats.droppedFramesVo} / ${stats.droppedFramesDecoder}",
            ps.statsBuffer to String.format(Locale.US, ps.secondsFormat, bufferedTenths / 10.0),
        )

        val cardWidth = 520
        val padX = 22
        val padY = 18
        val headerHeight = 32
        val rowHeight = 27
        val cardHeight = padY * 2 + headerHeight + rows.size * rowHeight
        val path = buildRoundedRectAssPath(cardWidth, cardHeight, radius = 20)

        val lines = ArrayList<String>(rows.size * 2 + 3)
        // Translucent dark card (#E614171E -> ASS BBGGRR: 1E1714, alpha 1A) with subtle white border
        lines.add(
            "{\\an7\\pos($startX,$topY)\\p1\\bord1.5\\shad0\\1c&H1E1714&\\1a&H1A&\\3c&HFFFFFF&\\3a&HDB&}$path{\\p0}",
        )
        val headerY = topY + padY
        lines.add(
            "{\\an7\\pos(${startX + padX},$headerY)\\fn$FONT_FAMILY\\fs22\\b1\\bord0\\shad0\\1c&HFFFFFF&\\q2}${ps.statsTitle}",
        )
        if (!isTouch) {
            lines.add(
                "{\\an9\\pos(${startX + cardWidth - padX},${headerY + 3})\\fn$FONT_FAMILY\\fs17\\b0\\bord0\\shad0\\1c&HFFB48F&\\q2}${ps.statsPressIToClose}",
            )
        }

        val firstRowY = headerY + headerHeight
        rows.forEachIndexed { index, (label, rawValue) ->
            val y = firstRowY + index * rowHeight
            val clippedValue = if (rawValue.length > 36) rawValue.take(35) + "…" else rawValue
            lines.add(
                "{\\an7\\pos(${startX + padX},$y)\\fn$FONT_FAMILY\\fs18\\b0\\bord0\\shad0\\1c&HB8B8B8&\\q2}${escapeAssText(label)}",
            )
            lines.add(
                "{\\an9\\pos(${startX + cardWidth - padX},$y)\\fn$FONT_FAMILY\\fs18\\b0\\bord0\\shad0\\1c&HF5F5F5&\\q2}${escapeAssText(clippedValue)}",
            )
        }
        return lines.joinToString("\n")
    }

    fun buildToastAssEvents(
        message: String,
        resX: Int,
        topY: Int,
    ): String {
        val text = escapeAssText(message.trim())
        val estWidth = estimateTextWidthPx(message, fontSize = 24)
        val pillWidth = (estWidth + 56).coerceIn(140, (resX - 80).coerceAtLeast(180))
        val pillHeight = 50
        val left = (resX - pillWidth) / 2
        val centerX = resX / 2
        val centerY = topY + pillHeight / 2
        val path = buildRoundedRectAssPath(pillWidth, pillHeight, radius = 25)
        return buildString {
            append("{\\an7\\pos($left,$topY)\\p1\\bord1\\shad0\\1c&H201D1A&\\1a&H16&\\3c&HFFFFFF&\\3a&HD8&}")
            append(path)
            append("{\\p0}\n")
            append("{\\an5\\pos($centerX,$centerY)\\fn$FONT_FAMILY\\fs24\\b1\\bord0\\shad0\\1c&HFFFFFF&\\q2}")
            append(text)
        }
    }

    fun buildGestureHudAssEvents(
        hud: PlayerGestureHud,
        resX: Int,
        resY: Int,
    ): String {
        return when (hud) {
            is PlayerGestureHud.SpeedBoost -> {
                val label = String.format(Locale.US, "▶▶ ${AurefinStringsRuntime.current.player.speedHoldFormat}", hud.speed)
                val pillWidth = (estimateTextWidthPx(label, fontSize = 24) + 56).coerceIn(180, resX - 80)
                val pillHeight = 48
                val left = (resX - pillWidth) / 2
                val topY = 32
                val path = buildRoundedRectAssPath(pillWidth, pillHeight, radius = 24)
                buildString {
                    // Primary-container inspired blue-tinted dark pill (BBGGRR: 603D22)
                    append("{\\an7\\pos($left,$topY)\\p1\\bord1\\shad0\\1c&H603D22&\\1a&H12&\\3c&HFFD4A8&\\3a&HB0&}")
                    append(path)
                    append("{\\p0}\n")
                    append("{\\an5\\pos(${resX / 2},${topY + pillHeight / 2})\\fn$FONT_FAMILY\\fs24\\b1\\bord0\\shad0\\1c&HFFFFFF&\\q2}")
                    append(escapeAssText(label))
                }
            }

            else -> {
                val label = when (hud) {
                    is PlayerGestureHud.SeekPreview -> {
                        val sign = if (hud.deltaSeconds >= 0) "+" else ""
                        "${formatPlaybackTime(hud.targetSeconds)} (${sign}${hud.deltaSeconds}s)"
                    }
                    is PlayerGestureHud.DoubleTapSeek -> {
                        if (hud.accumulatedSeconds >= 0) AurefinStringsRuntime.current.player.nativeSeekFwdFormat.format(hud.accumulatedSeconds) else AurefinStringsRuntime.current.player.nativeSeekBackFormat.format(hud.accumulatedSeconds)
                    }
                    is PlayerGestureHud.Volume -> AurefinStringsRuntime.current.player.toastVolumeFormat.format(hud.percent)
                    is PlayerGestureHud.Brightness -> AurefinStringsRuntime.current.player.brightnessHudFormat.format(hud.percent)
                    is PlayerGestureHud.PlayPausePulse -> if (hud.isNowPlaying) AurefinStringsRuntime.current.player.nativePlaying else AurefinStringsRuntime.current.player.nativePaused
                    is PlayerGestureHud.SpeedBoost -> ""
                }
                val pillWidth = (estimateTextWidthPx(label, fontSize = 28) + 68).coerceIn(180, resX - 80)
                val pillHeight = 62
                val left = (resX - pillWidth) / 2
                val topY = (resY - pillHeight) / 2
                val path = buildRoundedRectAssPath(pillWidth, pillHeight, radius = 28)
                buildString {
                    append("{\\an7\\pos($left,$topY)\\p1\\bord1\\shad0\\1c&H201D1A&\\1a&H16&\\3c&HFFFFFF&\\3a&HD4&}")
                    append(path)
                    append("{\\p0}\n")
                    append("{\\an5\\pos(${resX / 2},${resY / 2})\\fn$FONT_FAMILY\\fs28\\b1\\bord0\\shad0\\1c&HFFFFFF&\\q2}")
                    append(escapeAssText(label))
                }
            }
        }
    }

    private fun estimateTextWidthPx(text: String, fontSize: Int): Int {
        var units = 0.0
        for (ch in text) {
            units += if (ch.code > 0x7F) 1.02 else 0.58
        }
        return (units * fontSize).roundToInt()
    }
}

@Composable
internal fun MpvNativePassiveOsdEffect(
    controller: PlayerSessionController,
    desktopMpv: DesktopHwndPlayerController,
    bounds: OverlayHostBounds,
    isTouch: Boolean,
) {
    val strings = LocalAurefinStrings.current
    val (resX, resY) = remember(bounds.width, bounds.height) {
        MpvNativeOsdRenderer.computeVirtualResolution(bounds.width, bounds.height)
    }

    val showStats by remember(controller) {
        controller.uiState.map { it.showStatsOverlay }.distinctUntilChanged()
    }.collectAsState(initial = controller.uiState.value.showStatsOverlay)

    val showControls by remember(controller) {
        combine(controller.mpvState, controller.uiState) { mpv, ui ->
            controller.shouldShowOsdControls(mpv, ui)
        }.distinctUntilChanged()
    }.collectAsState(initial = controller.shouldShowOsdControls(controller.mpvState.value, controller.uiState.value))

    val showLockBtn by remember(controller, isTouch, showControls) {
        combine(controller.mpvState, controller.uiState) { mpv, ui ->
            mpv.isNativeAvailable &&
                ((isTouch && showControls && ui.activeDrawer == null) ||
                    (ui.isScreenLocked && ui.lockUnlockButtonVisible))
        }.distinctUntilChanged()
    }.collectAsState(initial = false)

    val toastMessage by remember(controller) {
        controller.uiState.map { it.toastMessage }.distinctUntilChanged()
    }.collectAsState(initial = controller.uiState.value.toastMessage)

    val gestureHud by remember(controller) {
        controller.uiState.map { it.gestureHud }.distinctUntilChanged()
    }.collectAsState(initial = controller.uiState.value.gestureHud)

    // 1. Real-time Stats overlay (1Hz throttled inside LibMpvPlayerController)
    LaunchedEffect(desktopMpv, showStats, showControls, showLockBtn, resX, resY, isTouch, strings) {
        if (!showStats) {
            desktopMpv.clearAssOverlay(MpvNativeOsdRenderer.OVERLAY_ID_STATS)
            return@LaunchedEffect
        }
        val bufferedTenthsFlow = controller.timeState
            .map { (it.bufferedSeconds * 10.0).toInt() }
            .distinctUntilChanged()
        combine(
            controller.statsState,
            bufferedTenthsFlow,
            controller.mpvState,
            controller.uiState.map { it.plan }.distinctUntilChanged(),
        ) { stats, bufferedTenths, mpv, plan ->
            MpvNativeOsdRenderer.buildStatsAssEvents(
                stats = stats,
                bufferedTenths = bufferedTenths,
                plan = plan,
                mpvState = mpv,
                startX = if (showLockBtn) 96 else 28,
                topY = if (showControls) 112 else 28,
                isTouch = isTouch,
            )
        }.distinctUntilChanged().collect { ass ->
            desktopMpv.setAssOverlay(
                id = MpvNativeOsdRenderer.OVERLAY_ID_STATS,
                assData = ass,
                resX = resX,
                resY = resY,
                zOrder = 10,
            )
        }
    }

    // 2. Action Toast pill
    LaunchedEffect(desktopMpv, toastMessage, showControls, resX, resY, strings) {
        val msg = toastMessage
        if (msg.isNullOrBlank()) {
            desktopMpv.clearAssOverlay(MpvNativeOsdRenderer.OVERLAY_ID_TOAST)
        } else {
            val ass = MpvNativeOsdRenderer.buildToastAssEvents(
                message = msg,
                resX = resX,
                topY = if (showControls) 128 else 72,
            )
            desktopMpv.setAssOverlay(
                id = MpvNativeOsdRenderer.OVERLAY_ID_TOAST,
                assData = ass,
                resX = resX,
                resY = resY,
                zOrder = 20,
            )
        }
    }

    // 3. Passive Gesture HUD
    LaunchedEffect(desktopMpv, gestureHud, resX, resY, strings) {
        val hud = gestureHud
        if (hud == null) {
            desktopMpv.clearAssOverlay(MpvNativeOsdRenderer.OVERLAY_ID_GESTURE_HUD)
        } else {
            val ass = MpvNativeOsdRenderer.buildGestureHudAssEvents(
                hud = hud,
                resX = resX,
                resY = resY,
            )
            desktopMpv.setAssOverlay(
                id = MpvNativeOsdRenderer.OVERLAY_ID_GESTURE_HUD,
                assData = ass,
                resX = resX,
                resY = resY,
                zOrder = 25,
            )
        }
    }

    DisposableEffect(desktopMpv) {
        onDispose {
            desktopMpv.clearAssOverlay(MpvNativeOsdRenderer.OVERLAY_ID_STATS)
            desktopMpv.clearAssOverlay(MpvNativeOsdRenderer.OVERLAY_ID_TOAST)
            desktopMpv.clearAssOverlay(MpvNativeOsdRenderer.OVERLAY_ID_GESTURE_HUD)
        }
    }
}
