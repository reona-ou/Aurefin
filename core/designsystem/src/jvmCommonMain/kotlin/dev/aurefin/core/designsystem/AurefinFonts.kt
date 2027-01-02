package dev.aurefin.core.designsystem

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

/** Simplified / Traditional / Japanese Noto Sans script variants. */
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
 * Bundled open-source typography (JVM + Android shared state machine):
 * - Latin/UI primary: Google Sans (SIL Open Font License 1.1; open-sourced by Google in Nov 2025).
 * - CJK scripts: Noto Sans SC / TC / JP (SIL Open Font License 1.1).
 *
 * The actual font extraction / platform `Font(...)` creation is provided per platform via
 * `loadPlatformFontSet`:
 * - `desktopMain`: extracts the Original TTFs from resources, verifies SHA-256, builds variable
 *   `FontFamily`s (Skia / `androidx.compose.ui.text.platform.Font`).
 * - `androidMain`: currently returns `null` so [fontFamilyState] stays `FontFamily.SansSerif`;
 *   bundled/`res/font` loading is wired in a later step.
 */
object AurefinFonts {
    internal data class BundledFontSet(
        val googleSansFamily: FontFamily,
        val scFamily: FontFamily,
        val tcFamily: FontFamily,
        val jpFamily: FontFamily,
        val primaryCjkFamily: FontFamily,
        val hasDedicatedJpFont: Boolean = true,
    )

    private val loaderScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _fontFamilyState = mutableStateOf<FontFamily>(FontFamily.SansSerif)
    private val _fontSetState = mutableStateOf<BundledFontSet?>(null)

    /** FontFamily used as base fontFamily of Typography and Text defaults (pure Google Sans). */
    val fontFamilyState: State<FontFamily> get() = _fontFamilyState

    @Volatile
    private var cachedSet: BundledFontSet? = null
    @Volatile
    private var lastTargetDir: File? = null
    private var loadStarted = false
    private var jpLoadStarted = false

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

    fun defaultFontCacheDir(): File = platformDefaultFontCacheDir()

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
    fun loadAndPublishBlocking(locale: Locale = Locale.getDefault()) {
        val set = ensureLoadedSetBlocking(targetDir = defaultFontCacheDir(), locale = locale)
        _fontFamilyState.value = set.googleSansFamily
    }

    internal fun currentSet(): BundledFontSet? = _fontSetState.value ?: cachedSet

    /**
     * Lazily materializes and loads NotoSansJP-Variable.ttf (9.15 MB) on IO only when kana text
     * is actually encountered under a non-Japanese locale, saving 9.15 MB extraction + 3 SkTypefaces
     * from cold startup.
     */
    fun ensureJpFontLoadedAsync() {
        val current = cachedSet ?: return
        if (current.hasDedicatedJpFont) return
        synchronized(this) {
            if (jpLoadStarted || cachedSet?.hasDedicatedJpFont == true) return
            jpLoadStarted = true
        }
        val targetDir = lastTargetDir ?: defaultFontCacheDir()
        loaderScope.launch {
            runCatching {
                val jpFamily = loadPlatformJpFontFamily(targetDir = targetDir) ?: return@runCatching
                synchronized(this@AurefinFonts) {
                    val latest = cachedSet ?: return@synchronized
                    val upgraded = latest.copy(jpFamily = jpFamily, hasDedicatedJpFont = true)
                    cachedSet = upgraded
                    _fontSetState.value = upgraded
                }
            }
        }
    }

    internal fun ensureLoadedSetBlocking(
        targetDir: File,
        locale: Locale = Locale.getDefault(),
    ): BundledFontSet {
        cachedSet?.let { return it }
        synchronized(this) {
            cachedSet?.let { return it }
            lastTargetDir = targetDir
            val loaded = loadPlatformFontSet(locale = locale, targetDir = targetDir)
            if (loaded != null) {
                cachedSet = loaded
                _fontSetState.value = loaded
            }
            return loaded ?: fallbackFontSet()
        }
    }

    private fun fallbackFontSet(): BundledFontSet = BundledFontSet(
        googleSansFamily = FontFamily.SansSerif,
        scFamily = FontFamily.SansSerif,
        tcFamily = FontFamily.SansSerif,
        jpFamily = FontFamily.SansSerif,
        primaryCjkFamily = FontFamily.SansSerif,
    )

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

    fun readBundledLicenseText(which: String): String = platformReadBundledFontLicenseText(which)
}

internal expect fun platformDefaultFontCacheDir(): File

/** Returns `null` when the platform has no bundled font pipeline (Android for now). */
internal expect fun loadPlatformFontSet(locale: Locale, targetDir: File): AurefinFonts.BundledFontSet?

/** Lazily loads the dedicated Japanese Noto Sans JP font family on demand (non-Japanese locales). */
internal expect fun loadPlatformJpFontFamily(targetDir: File): FontFamily?

internal expect fun platformReadBundledFontLicenseText(which: String): String
