package dev.aurefin.core.designsystem

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.FontHinting
import androidx.compose.ui.text.FontRasterizationSettings
import androidx.compose.ui.text.FontSmoothing
import androidx.compose.ui.text.PlatformParagraphStyle
import androidx.compose.ui.text.PlatformSpanStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font as PlatformFontFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/** Simplified / Traditional / Japanese Noto Sans script variants. */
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

@OptIn(ExperimentalTextApi::class)
internal val AurefinCrispPlatformStyle: PlatformTextStyle = PlatformTextStyle(
    spanStyle = PlatformSpanStyle(),
    paragraphStyle = PlatformParagraphStyle(fontRasterizationSettings = AurefinCrispFontRasterization),
)

/** Rebuilds a TextStyle with our crisp rasterization settings while preserving every other field. */
@OptIn(ExperimentalTextApi::class)
internal fun TextStyle.withAurefinCrispRaster(): TextStyle = TextStyle(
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

enum class CjkFontScript {
    SIMPLIFIED,
    TRADITIONAL,
    JAPANESE,
}

/** Font routing bucket for Unicode characters in mixed Latin + CJK strings. */
internal enum class ScriptFontBucket {
    GOOGLE_SANS,
    NOTO_KANA,
    NOTO_HAN,
}

/**
 * Bundled open-source typography:
 * - Latin/UI primary: Google Sans (SIL Open Font License 1.1; open-sourced by Google in Nov 2025).
 * - CJK scripts: Noto Sans SC / TC / JP (SIL Open Font License 1.1).
 *
 * All four TTF files are byte-identical Original Versions from google/fonts (unmodified; no subsetting
 * or re-encoding, no internal font name changes). Their official OFL.txt files (containing copyright
 * notices and Reserved Font Name declarations) ship alongside each font copy inside application
 * resources (`fonts/LICENSE-*-OFL.txt`), inside `licenses/fonts/` in the repo, and are readable from
 * Settings -> About -> Open Source Font Licenses at runtime.
 */
object AurefinFonts {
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

    private val allSpecs = listOf(GoogleSansSpec, NotoScSpec, NotoTcSpec, NotoJpSpec)

    // Google Sans fvar: wght 400..700 (opsz 17..18 left at default 18).
    private val GoogleSansWeightMap = listOf(
        FontWeight.Normal to 400,
        FontWeight.Medium to 500,
        FontWeight.SemiBold to 600,
        FontWeight.Bold to 700,
        FontWeight.ExtraBold to 700, // ExtraBold UI tokens clamp cleanly onto wght=700
    )
    // Noto Sans fvar default value in google/fonts build is 100, so ALWAYS pass explicit variation wght.
    private val NotoWeightMap = listOf(
        FontWeight.Normal to 400,
        FontWeight.Medium to 500,
        FontWeight.SemiBold to 600,
        FontWeight.Bold to 700,
        FontWeight.ExtraBold to 800,
    )

    private val loaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _fontFamilyState = mutableStateOf<FontFamily>(FontFamily.SansSerif)

    /** FontFamily used as base fontFamily of Typography and Text defaults (pure Google Sans). */
    val fontFamilyState: State<FontFamily> get() = _fontFamilyState

    @Volatile
    private var cachedSet: BundledFontSet? = null

    @Volatile
    private var loadStarted = false

    internal class BundledFontSet(
        val googleSansFamily: FontFamily,
        val scFamily: FontFamily,
        val tcFamily: FontFamily,
        val jpFamily: FontFamily,
        val primaryCjkFamily: FontFamily,
    )

    fun cjkScriptOrder(locale: Locale = Locale.getDefault()): List<CjkFontScript> {
        val lang = locale.language.lowercase(Locale.ROOT)
        val country = locale.country.uppercase(Locale.ROOT)
        val script = locale.script
        return when {
            lang == "ja" -> listOf(CjkFontScript.JAPANESE, CjkFontScript.SIMPLIFIED, CjkFontScript.TRADITIONAL)
            lang == "zh" && (country in setOf("TW", "HK", "MO") || script.equals("Hant", ignoreCase = true)) ->
                listOf(CjkFontScript.TRADITIONAL, CjkFontScript.SIMPLIFIED, CjkFontScript.JAPANESE)
            else -> listOf(CjkFontScript.SIMPLIFIED, CjkFontScript.TRADITIONAL, CjkFontScript.JAPANESE)
        }
    }

    fun defaultFontCacheDir(): File {
        val os = System.getProperty("os.name").lowercase(Locale.ROOT)
        val userHome = System.getProperty("user.home") ?: "."
        val base = when {
            os.contains("win") -> System.getenv("LOCALAPPDATA")?.let { File(it) } ?: File(userHome, "AppData/Local")
            os.contains("mac") -> File(userHome, "Library/Caches")
            else -> System.getenv("XDG_CACHE_HOME")?.let { File(it) } ?: File(userHome, ".cache")
        }
        return File(base, "Aurefin/fonts")
    }

    fun ensureLoadedAsync(locale: Locale = Locale.getDefault()) {
        synchronized(this) {
            if (loadStarted) return
            loadStarted = true
        }
        loaderScope.launch {
            runCatching { loadAndPublishBlocking(locale = locale) }
        }
    }

    /** Blocking load on background thread: extracts Original TTFs once, verifies SHA-256, publishes state. */
    fun loadAndPublishBlocking(
        locale: Locale = Locale.getDefault(),
        targetDir: File = defaultFontCacheDir(),
    ) {
        val set = ensureLoadedSetBlocking(targetDir, locale)
        _fontFamilyState.value = set.googleSansFamily
    }

    internal fun currentSet(): BundledFontSet? = cachedSet

    internal fun ensureLoadedSetBlocking(
        targetDir: File,
        locale: Locale = Locale.getDefault(),
    ): BundledFontSet {
        cachedSet?.let { return it }
        synchronized(this) {
            cachedSet?.let { return it }
            targetDir.mkdirs()
            val localFiles = allSpecs.associateBy { it.fileName }.mapValues { (_, spec) ->
                materializeFontFile(spec, targetDir)
            }
            val gsFamily = FontFamily(
                GoogleSansWeightMap.map { (cw, aw) ->
                    variableFont(localFiles.getValue(GoogleSansSpec.fileName), cw, aw)
                },
            )
            val scFamily = FontFamily(
                NotoWeightMap.map { (cw, aw) ->
                    variableFont(localFiles.getValue(NotoScSpec.fileName), cw, aw)
                },
            )
            val tcFamily = FontFamily(
                NotoWeightMap.map { (cw, aw) ->
                    variableFont(localFiles.getValue(NotoTcSpec.fileName), cw, aw)
                },
            )
            val jpFamily = FontFamily(
                NotoWeightMap.map { (cw, aw) ->
                    variableFont(localFiles.getValue(NotoJpSpec.fileName), cw, aw)
                },
            )
            val primaryCjk = when (cjkScriptOrder(locale).first()) {
                CjkFontScript.SIMPLIFIED -> scFamily
                CjkFontScript.TRADITIONAL -> tcFamily
                CjkFontScript.JAPANESE -> jpFamily
            }
            val set = BundledFontSet(
                googleSansFamily = gsFamily,
                scFamily = scFamily,
                tcFamily = tcFamily,
                jpFamily = jpFamily,
                primaryCjkFamily = primaryCjk,
            )
            cachedSet = set
            return set
        }
    }

    internal fun bucketForCodePoint(codePoint: Int): ScriptFontBucket {
        // Japanese kana blocks
        if (codePoint in 0x3040..0x30FF || codePoint in 0x31F0..0x31FF || codePoint in 0xFF66..0xFF9F) {
            return ScriptFontBucket.NOTO_KANA
        }
        val script = Character.UnicodeScript.of(codePoint)
        if (script == Character.UnicodeScript.HAN) {
            return ScriptFontBucket.NOTO_HAN
        }
        // CJK punctuation, compatibility forms, vertical forms, fullwidth CJK signs (except halfwidth katakana handled above)
        if (codePoint in 0x3000..0x303F || codePoint in 0xFE10..0xFE1F ||
            codePoint in 0xFE30..0xFE4F || codePoint in 0xFF00..0xFF0F || codePoint in 0xFFE0..0xFFE6
        ) {
            return ScriptFontBucket.NOTO_HAN
        }
        return ScriptFontBucket.GOOGLE_SANS
    }

    internal fun scriptSpanRanges(text: CharSequence): List<Triple<Int, Int, ScriptFontBucket>> {
        val result = ArrayList<Triple<Int, Int, ScriptFontBucket>>()
        if (text.isEmpty()) return result
        var runStart = 0
        var runBucket = bucketForCodePoint(Character.codePointAt(text, 0))
        var i = 0
        while (i < text.length) {
            val cp = Character.codePointAt(text, i)
            val b = bucketForCodePoint(cp)
            if (b != runBucket) {
                result.add(Triple(runStart, i, runBucket))
                runStart = i
                runBucket = b
            }
            i += Character.charCount(cp)
        }
        result.add(Triple(runStart, text.length, runBucket))
        return result
    }

    private fun variableFont(file: File, composeWeight: FontWeight, axisWght: Int): Font =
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

    fun readBundledLicenseText(which: String): String {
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
}
