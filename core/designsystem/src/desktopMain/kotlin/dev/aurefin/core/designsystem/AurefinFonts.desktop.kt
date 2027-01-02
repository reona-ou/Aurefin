package dev.aurefin.core.designsystem

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.FontHinting
import androidx.compose.ui.text.FontRasterizationSettings
import androidx.compose.ui.text.FontSmoothing
import androidx.compose.ui.text.PlatformParagraphStyle
import androidx.compose.ui.text.PlatformSpanStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font as PlatformFontFactory
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * Windows Skia Direct3D text sharpness profile:
 * By default Compose Desktop sets `subpixelPositioning = true`, which places glyph origins at
 * fractional pixel positions; on variable fonts (Google Sans / Noto Sans) at 12–14px sizes this makes
 * stems render with soft gray shoulders. Snapping glyph positions to integer pixels while keeping
 * grayscale AntiAlias + Normal hinting keeps stroke cores solid and avoids LCD subpixel color fringes.
 */
@OptIn(ExperimentalTextApi::class)
private val AurefinCrispFontRasterization = FontRasterizationSettings(
    smoothing = FontSmoothing.AntiAlias,
    hinting = FontHinting.Normal,
    subpixelPositioning = false,
    autoHintingForced = false,
)

// Lazy on purpose: constructing PlatformParagraphStyle initializes Skiko's text registry hooks,
// which are only registered once a Compose scene / Skiko runtime is active. Keeping this out of
// class-init lets font extraction (`loadPlatformFontSet`) run before any Compose scene exists.
@OptIn(ExperimentalTextApi::class)
private val AurefinCrispPlatformStyle: PlatformTextStyle by lazy {
    PlatformTextStyle(
        spanStyle = PlatformSpanStyle(),
        paragraphStyle = PlatformParagraphStyle(fontRasterizationSettings = AurefinCrispFontRasterization),
    )
}

/** Rebuilds a TextStyle with our crisp rasterization settings while preserving every other field. */
@OptIn(ExperimentalTextApi::class)
internal actual fun TextStyle.withAurefinCrispRaster(): TextStyle = TextStyle(
    color = color,
    fontSize = fontSize,
    fontWeight = fontWeight,
    fontStyle = fontStyle,
    fontSynthesis = fontSynthesis,
    fontFamily = fontFamily,
    fontFeatureSettings = fontFeatureSettings,
    letterSpacing = letterSpacing,
    baselineShift = baselineShift,
    textGeometricTransform = textGeometricTransform,
    localeList = localeList,
    background = background,
    textDecoration = textDecoration,
    shadow = shadow,
    textAlign = textAlign,
    textDirection = textDirection,
    lineHeight = lineHeight,
    textIndent = textIndent,
    platformStyle = PlatformTextStyle(
        spanStyle = platformStyle?.spanStyle ?: PlatformSpanStyle(),
        paragraphStyle = AurefinCrispPlatformStyle.paragraphStyle,
    ),
    lineHeightStyle = lineHeightStyle,
    lineBreak = lineBreak,
    hyphens = hyphens,
)

private data class BundledFontFile(
    val fileName: String,
    val expectedSizeBytes: Long,
    val sha256: String,
    val licenseResource: String,
)

private val GoogleSansSpec = BundledFontFile(
    fileName = "GoogleSans-Variable.ttf",
    expectedSizeBytes = 4_974_940L,
    sha256 = "d0a87d835a944b8b40d0e82a5651bb59ab97b936a2aeed5946eb57e7b2a3a90a",
    licenseResource = "fonts/LICENSE-GoogleSans-OFL.txt",
)
private val NotoScSpec = BundledFontFile(
    fileName = "NotoSansSC-Variable.ttf",
    expectedSizeBytes = 17_772_300L,
    sha256 = "a3041811a78c361b1de50f953c805e0244951c21c5bd412f7232ef0d899af0da",
    licenseResource = "fonts/LICENSE-NotoSansSC-OFL.txt",
)
private val NotoTcSpec = BundledFontFile(
    fileName = "NotoSansTC-Variable.ttf",
    expectedSizeBytes = 11_941_968L,
    sha256 = "864727d210d54f2537bbe23b3a839436c3992af72de9322af5270897246bd44f",
    licenseResource = "fonts/LICENSE-NotoSansTC-OFL.txt",
)
private val NotoJpSpec = BundledFontFile(
    fileName = "NotoSansJP-Variable.ttf",
    expectedSizeBytes = 9_589_900L,
    sha256 = "c2f3b4d463500a2ddcd3849cded1fceeb9fd6d1c32e6cbecd568453ba50fc68f",
    licenseResource = "fonts/LICENSE-NotoSansJP-OFL.txt",
)

// Google Sans fvar: wght 400..700 (opsz 17..18 left at default 18).
// Four distinct weights avoid duplicating ExtraBold onto wght=700 as a fifth SkTypeface.
private val GoogleSansWeightMap = listOf(
    FontWeight.Normal to 400,
    FontWeight.Medium to 500,
    FontWeight.SemiBold to 600,
    FontWeight.Bold to 700,
)

// Noto Sans fvar default value in google/fonts build is 100, so ALWAYS pass explicit variation wght.
// Three core weights (Normal/Medium/Bold) cut native Skia SkTypeface/SkData copies for the 10–18 MB
// CJK variable fonts by 40% while Compose maps SemiBold/ExtraBold cleanly to the nearest weight.
private val NotoWeightMap = listOf(
    FontWeight.Normal to 400,
    FontWeight.Medium to 500,
    FontWeight.Bold to 700,
)

internal actual fun platformDefaultFontCacheDir(): File {
    val os = System.getProperty("os.name").lowercase(Locale.ROOT)
    val userHome = System.getProperty("user.home") ?: "."
    val isWindows = os.contains("win")
    val base = when {
        isWindows -> System.getenv("LOCALAPPDATA")?.let { File(it) } ?: File(userHome, "AppData/Local")
        os.contains("mac") -> File(userHome, "Library/Caches")
        else -> System.getenv("XDG_CACHE_HOME")?.let { File(it) } ?: File(userHome, ".cache")
    }
    // Keep Windows cache outside `%LOCALAPPDATA%\Aurefin` (the per-user MSI install directory).
    return File(base, if (isWindows) "AurefinCache/fonts" else "Aurefin/fonts")
}

internal actual fun loadPlatformFontSet(
    locale: Locale,
    targetDir: File,
): AurefinFonts.BundledFontSet? {
    targetDir.mkdirs()
    val primaryScript = AurefinFonts.cjkScriptOrder(locale).first()
    // Only materialize Google Sans + the active locale's primary CJK variable font at startup.
    // On Simplified/Traditional Chinese locales, NotoSansJP-Variable.ttf (9.15 MB) is deferred
    // until Japanese kana text is actually rendered via loadPlatformJpFontFamily().
    val requiredSpecs = buildList {
        add(GoogleSansSpec)
        when (primaryScript) {
            CjkFontScript.SIMPLIFIED -> add(NotoScSpec)
            CjkFontScript.TRADITIONAL -> add(NotoTcSpec)
            CjkFontScript.JAPANESE -> add(NotoJpSpec)
        }
    }
    val localFiles = requiredSpecs.associateBy { it.fileName }.mapValues { (_, spec) ->
        materializeFontFile(spec, targetDir)
    }
    val gsFamily = FontFamily(
        GoogleSansWeightMap.map { (cw, aw) ->
            variableFont(localFiles.getValue(GoogleSansSpec.fileName), cw, aw)
        },
    )
    val primaryCjk = when (primaryScript) {
        CjkFontScript.SIMPLIFIED -> FontFamily(
            NotoWeightMap.map { (cw, aw) ->
                variableFont(localFiles.getValue(NotoScSpec.fileName), cw, aw)
            },
        )
        CjkFontScript.TRADITIONAL -> FontFamily(
            NotoWeightMap.map { (cw, aw) ->
                variableFont(localFiles.getValue(NotoTcSpec.fileName), cw, aw)
            },
        )
        CjkFontScript.JAPANESE -> FontFamily(
            NotoWeightMap.map { (cw, aw) ->
                variableFont(localFiles.getValue(NotoJpSpec.fileName), cw, aw)
            },
        )
    }
    val scFamily = primaryCjk
    val tcFamily = primaryCjk
    val jpFamily = primaryCjk
    return AurefinFonts.BundledFontSet(
        googleSansFamily = gsFamily,
        scFamily = scFamily,
        tcFamily = tcFamily,
        jpFamily = jpFamily,
        primaryCjkFamily = primaryCjk,
        hasDedicatedJpFont = primaryScript == CjkFontScript.JAPANESE,
    )
}

internal actual fun loadPlatformJpFontFamily(targetDir: File): FontFamily? {
    targetDir.mkdirs()
    val jpFile = materializeFontFile(NotoJpSpec, targetDir)
    return FontFamily(
        NotoWeightMap.map { (cw, aw) ->
            variableFont(jpFile, cw, aw)
        },
    )
}

internal actual fun platformReadBundledFontLicenseText(which: String): String {
    val resourcePath = when (which) {
        "googleSans" -> GoogleSansSpec.licenseResource
        else -> NotoScSpec.licenseResource
    }
    return AurefinFonts::class.java.classLoader
        ?.getResourceAsStream(resourcePath)
        ?.bufferedReader(Charsets.UTF_8)
        ?.use { it.readText() }
        ?: "Copyright holders and SIL Open Font License 1.1: https://openfontlicense.org"
}

private fun variableFont(file: File, composeWeight: FontWeight, axisWght: Int): androidx.compose.ui.text.font.Font =
    PlatformFontFactory(
        file = file,
        weight = composeWeight,
        style = FontStyle.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(axisWght)),
    )

private fun materializeFontFile(spec: BundledFontFile, targetDir: File): File {
    val target = File(targetDir, spec.fileName)
    if (target.isFile && target.length() == spec.expectedSizeBytes) {
        return target
    }
    val part = File(targetDir, "${spec.fileName}.part")
    val classLoader = AurefinFonts::class.java.classLoader ?: ClassLoader.getSystemClassLoader()
    val input = classLoader.getResourceAsStream("fonts/${spec.fileName}")
        ?: throw IllegalStateException("Bundled font resource missing: fonts/${spec.fileName}")
    input.use { src -> part.outputStream().use { dst -> src.copyTo(dst) } }
    val digest = sha256Hex(part)
    if (digest != spec.sha256) {
        part.delete()
        throw IllegalStateException("Font SHA-256 mismatch for ${spec.fileName}: $digest")
    }
    if (target.exists() && !target.delete()) {
        part.delete()
        error("Unable to replace cached font file ${target.absolutePath}")
    }
    if (!part.renameTo(target)) {
        part.copyTo(target, overwrite = true)
        part.delete()
    }
    return target
}

private fun sha256Hex(file: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            md.update(buffer, 0, read)
        }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}
