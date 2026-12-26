package dev.aurefin.core.designsystem

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.materialkolor.material3.dynamicColorScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

enum class AppearanceMode(val storageValue: String, val label: String) {
    SYSTEM("system", "跟随系统"),
    DARK("dark", "深色模式"),
    LIGHT("light", "浅色模式");

    companion object {
        fun fromStorage(raw: String?): AppearanceMode =
            entries.firstOrNull { it.storageValue == raw } ?: SYSTEM
    }
}

@Immutable
object AurefinSeedColors {
    /** Single fixed brand accent seed; appearance only switches between dark and light schemes. */
    val AureliaBlue = Color(0xFF5B7CFA)
}

private fun Typography.withCrispRaster(): Typography = Typography(
    displayLarge = displayLarge.withAurefinCrispRaster(),
    displayMedium = displayMedium.withAurefinCrispRaster(),
    displaySmall = displaySmall.withAurefinCrispRaster(),
    headlineLarge = headlineLarge.withAurefinCrispRaster(),
    headlineMedium = headlineMedium.withAurefinCrispRaster(),
    headlineSmall = headlineSmall.withAurefinCrispRaster(),
    titleLarge = titleLarge.withAurefinCrispRaster(),
    titleMedium = titleMedium.withAurefinCrispRaster(),
    titleSmall = titleSmall.withAurefinCrispRaster(),
    bodyLarge = bodyLarge.withAurefinCrispRaster(),
    bodyMedium = bodyMedium.withAurefinCrispRaster(),
    bodySmall = bodySmall.withAurefinCrispRaster(),
    labelLarge = labelLarge.withAurefinCrispRaster(),
    labelMedium = labelMedium.withAurefinCrispRaster(),
    labelSmall = labelSmall.withAurefinCrispRaster(),
)

private fun buildAurefinTypography(fontFamily: FontFamily): Typography =
    Typography(
        displaySmall = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 36.sp,
            lineHeight = 44.sp,
            letterSpacing = (-0.5).sp,
        ),
        headlineLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 30.sp,
            lineHeight = 38.sp,
            letterSpacing = (-0.3).sp,
        ),
        headlineMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 24.sp,
            lineHeight = 32.sp,
        ),
        titleLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            lineHeight = 28.sp,
        ),
        titleMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 22.sp,
        ),
        bodyLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 15.sp,
            lineHeight = 22.sp,
        ),
        bodyMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
            lineHeight = 19.sp,
        ),
        labelLarge = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            lineHeight = 18.sp,
        ),
        labelMedium = TextStyle(
            fontFamily = fontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            lineHeight = 16.sp,
        ),
    ).withCrispRaster()


/**
 * Extracts bundled fonts, verifies SHA-256 and publishes the loaded FontFamily on the background
 * warmup thread so the first Compose frame on EDT never blocks on multi-MB CJK font I/O.
 */
fun warmUpAurefinTypography() {
    AurefinFonts.loadAndPublishBlocking()
}

val AurefinShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * Process-wide LRU cache for MaterialKolor DynamicColorSchemes.
 *
 * Computing a MaterialKolor ColorSpec2025/2026 ColorScheme runs HctSolver (~140-186ms on ARM64).
 * Caching globally and computing exclusively on Dispatchers.Default ensures 0ms EDT stalls when
 * opening Detail pages or switching seed themes.
 */
object AurefinColorSchemeCache {
    private const val MAX_ENTRIES = 64
    private val lock = Any()
    private val cache = object : LinkedHashMap<Long, ColorScheme>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ColorScheme>?): Boolean {
            return size > MAX_ENTRIES
        }
    }

    private fun cacheKey(seedColor: Color, darkTheme: Boolean): Long {
        val rgb = (seedColor.value shr 32).toLong() and 0xFFFFFFFFL
        return if (darkTheme) rgb or (1L shl 33) else rgb
    }

    fun peek(seedColor: Color, darkTheme: Boolean): ColorScheme? {
        val key = cacheKey(seedColor, darkTheme)
        return synchronized(lock) { cache[key] }
    }

    fun getOrCompute(seedColor: Color, darkTheme: Boolean): ColorScheme {
        val key = cacheKey(seedColor, darkTheme)
        synchronized(lock) { cache[key] }?.let { return it }
        val computed = dynamicColorScheme(seedColor = seedColor, isDark = darkTheme)
        synchronized(lock) { cache[key] = computed }
        return computed
    }

    suspend fun resolveAsync(seedColor: Color, darkTheme: Boolean): ColorScheme {
        peek(seedColor, darkTheme)?.let { return it }
        return withContext(Dispatchers.Default) {
            getOrCompute(seedColor, darkTheme)
        }
    }

    /**
     * Pre-computes ONLY the default AureliaBlue scheme at startup (~100ms) so background
     * HctSolver work never saturates ARM64 CPU cores or competes with JVM JIT during launch.
     * Per-item Detail schemes are computed lazily on Dispatchers.Default when opened.
     */
    fun warmUp() {
        getOrCompute(AurefinSeedColors.AureliaBlue, darkTheme = true)
        getOrCompute(AurefinSeedColors.AureliaBlue, darkTheme = false)
    }
}

/**
 * Pre-built M3 dark fallback matching AureliaBlue so Frame 0 NEVER invokes synchronous
 * MaterialKolor HctSolver on EDT even if background warmup is still running on ARM64.
 */
private val AurefinInstantDarkFallbackScheme: ColorScheme = darkColorScheme(
    primary = Color(0xFFB5C4FF),
    onPrimary = Color(0xFF152C6D),
    primaryContainer = Color(0xFF2F4587),
    onPrimaryContainer = Color(0xFFDCE1FF),
    secondary = Color(0xFFC1C5DD),
    onSecondary = Color(0xFF2B3042),
    secondaryContainer = Color(0xFF414659),
    onSecondaryContainer = Color(0xFFDEE1F9),
    tertiary = Color(0xFFE3BADA),
    onTertiary = Color(0xFF432740),
    tertiaryContainer = Color(0xFF5B3D57),
    onTertiaryContainer = Color(0xFFFFD7F6),
    background = Color(0xFF121318),
    onBackground = Color(0xFFE3E2E9),
    surface = Color(0xFF121318),
    onSurface = Color(0xFFE3E2E9),
    surfaceVariant = Color(0xFF45464F),
    onSurfaceVariant = Color(0xFFC6C6D0),
    outline = Color(0xFF8F909A),
    outlineVariant = Color(0xFF45464F),
    surfaceContainerLowest = Color(0xFF0D0E13),
    surfaceContainerLow = Color(0xFF1A1B21),
    surfaceContainer = Color(0xFF1E1F25),
    surfaceContainerHigh = Color(0xFF292A2F),
    surfaceContainerHighest = Color(0xFF34343A),
)

private val AurefinInstantLightFallbackScheme: ColorScheme = lightColorScheme(
    primary = Color(0xFF3558D6),
    background = Color(0xFFF8F9FE),
    surface = Color(0xFFF8F9FE),
)

/**
 * Single-source Material 3 MotionScheme backed directly by [AurefinMotion] channel springs.
 * Built-in Switch / Slider / TextField specs therefore match custom Aurefin buttons and chips exactly,
 * and the 6 SpringSpec instances are cached per runtime motion revision (zero per-call allocation).
 */
@Suppress("UNCHECKED_CAST")
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
private val AurefinSlowedMotionScheme: MotionScheme = object : MotionScheme {
    override fun <T> defaultSpatialSpec(): FiniteAnimationSpec<T> =
        AurefinMotion.channelSpecs().defaultSpatial as FiniteAnimationSpec<T>

    override fun <T> fastSpatialSpec(): FiniteAnimationSpec<T> =
        AurefinMotion.channelSpecs().fastSpatial as FiniteAnimationSpec<T>

    override fun <T> slowSpatialSpec(): FiniteAnimationSpec<T> =
        AurefinMotion.channelSpecs().slowSpatial as FiniteAnimationSpec<T>

    override fun <T> defaultEffectsSpec(): FiniteAnimationSpec<T> =
        AurefinMotion.channelSpecs().defaultEffects as FiniteAnimationSpec<T>

    override fun <T> fastEffectsSpec(): FiniteAnimationSpec<T> =
        AurefinMotion.channelSpecs().fastEffects as FiniteAnimationSpec<T>

    override fun <T> slowEffectsSpec(): FiniteAnimationSpec<T> =
        AurefinMotion.channelSpecs().slowEffects as FiniteAnimationSpec<T>
}

/**
 * Off-EDT HCT ColorScheme wrapper:
 * - Cache hit resolves in <0.01ms on Frame 0 (zero HctSolver work on EDT).
 * - Cache miss renders immediately with [AurefinInstantDarkFallbackScheme] and computes the target
 *   ColorScheme on Dispatchers.Default without blocking the opening transition.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AurefinTheme(
    darkTheme: Boolean = true,
    appLanguage: AppLanguage = AppLanguage.ZH_CN,
    content: @Composable () -> Unit,
) {
    val seedColor = AurefinSeedColors.AureliaBlue
    val cached = AurefinColorSchemeCache.peek(seedColor, darkTheme)
    var resolvedScheme by remember(darkTheme) {
        mutableStateOf(
            cached
                ?: if (darkTheme) AurefinInstantDarkFallbackScheme else AurefinInstantLightFallbackScheme,
        )
    }

    if (cached != null && resolvedScheme !== cached) {
        resolvedScheme = cached
    }

    LaunchedEffect(seedColor, darkTheme) {
        val existing = AurefinColorSchemeCache.peek(seedColor, darkTheme)
        if (existing != null) {
            resolvedScheme = existing
        } else {
            resolvedScheme = AurefinColorSchemeCache.resolveAsync(seedColor, darkTheme)
        }
    }

    val aurefinFontFamily by AurefinFonts.fontFamilyState
    LaunchedEffect(appLanguage) { AurefinFonts.ensureLoadedAsync(locale = appLanguage.locale) }
    val typography = remember(aurefinFontFamily) { buildAurefinTypography(aurefinFontFamily) }

    CompositionLocalProvider(LocalAurefinStrings provides appLanguage.strings) {
        MaterialExpressiveTheme(
            colorScheme = resolvedScheme,
            motionScheme = AurefinSlowedMotionScheme,
            shapes = AurefinShapes,
            typography = typography,
            content = content,
        )
    }
}
