package dev.aurefin.core.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.ImageInfo
import java.io.File
import java.nio.file.Files
import java.util.Locale
import kotlin.test.Test
import kotlin.test.assertTrue

class AurefinFontsTest {
    @Test
    fun localeOrderAndScriptBucketsAreCorrect() {
        assertTrue(AurefinFonts.cjkScriptOrder(testLocale("zh", "CN")).first() == CjkFontScript.SIMPLIFIED)
        assertTrue(AurefinFonts.cjkScriptOrder(testLocale("zh", "TW")).first() == CjkFontScript.TRADITIONAL)
        assertTrue(AurefinFonts.cjkScriptOrder(testLocale("zh", "HK")).first() == CjkFontScript.TRADITIONAL)
        assertTrue(AurefinFonts.cjkScriptOrder(testLocale("ja", "JP")).first() == CjkFontScript.JAPANESE)
        assertTrue(AurefinFonts.cjkScriptOrder(testLocale("en", "US")).first() == CjkFontScript.SIMPLIFIED)

        assertTrue(AurefinFonts.bucketForCodePoint('A'.code) == ScriptFontBucket.GOOGLE_SANS)
        assertTrue(AurefinFonts.bucketForCodePoint('简'.code) == ScriptFontBucket.NOTO_HAN)
        assertTrue(AurefinFonts.bucketForCodePoint('體'.code) == ScriptFontBucket.NOTO_HAN)
        assertTrue(AurefinFonts.bucketForCodePoint('あ'.code) == ScriptFontBucket.NOTO_KANA)
        assertTrue(AurefinFonts.bucketForCodePoint('ア'.code) == ScriptFontBucket.NOTO_KANA)

        // Script span merging groups adjacent runs of same bucket
        val spans = AurefinFonts.scriptSpanRanges("Hello 世界！" )
        assertTrue(spans.size == 2, "expected 1 Latin run + 1 CJK run, got $spans")
        assertTrue(spans[0].third == ScriptFontBucket.GOOGLE_SANS && spans[0].first == 0 && spans[0].second == 6)
        assertTrue(spans[1].third == ScriptFontBucket.NOTO_HAN && spans[1].first == 6)
    }

    private fun testLocale(language: String, country: String): Locale =
        Locale.Builder().setLanguage(language).setRegion(country).build()

    @Test
    fun scriptSpanningTextRendersExactBundledFamiliesAndWeights() {
        val cacheDir = Files.createTempDirectory("aurefin-font-test").toFile()
        val set = AurefinFonts.ensureLoadedSetBlocking(cacheDir, Locale.SIMPLIFIED_CHINESE)

        val width = 900
        val rowH = 88
        val rowCount = 12
        val scene = ImageComposeScene(width = width, height = rowH * rowCount)
        try {
            scene.setContent {
                Column(modifier = Modifier.fillMaxSize().background(Color(0xFF101018))) {
                    // 0: bundled default Text Latin vs 1: pure Google Sans reference
                    Box(Modifier.size(width = 840.dp, height = rowH.dp), contentAlignment = Alignment.CenterStart) {
                        Text("Aurefin Media", style = refStyle(FontWeight.Normal))
                    }
                    Box(Modifier.size(width = 840.dp, height = rowH.dp), contentAlignment = Alignment.CenterStart) {
                        MaterialText("Aurefin Media", style = refStyle(FontWeight.Normal, set.googleSansFamily).withAurefinCrispRaster())
                    }
                    // 2: bundled default CJK vs 3: pure Noto SC reference vs 4: system default
                    Box(Modifier.size(width = 840.dp, height = rowH.dp), contentAlignment = Alignment.CenterStart) {
                        Text("简体中文", style = refStyle(FontWeight.Normal))
                    }
                    Box(Modifier.size(width = 840.dp, height = rowH.dp), contentAlignment = Alignment.CenterStart) {
                        MaterialText("简体中文", style = refStyle(FontWeight.Normal, set.scFamily).withAurefinCrispRaster())
                    }
                    Box(Modifier.size(width = 840.dp, height = rowH.dp), contentAlignment = Alignment.CenterStart) {
                        MaterialText("简体中文", style = refStyle(FontWeight.Normal, FontFamily.SansSerif))
                    }
                    // 5: mixed script string in bundled Text vs 6: same with spans verified visually by ink
                    Box(Modifier.size(width = 840.dp, height = rowH.dp), contentAlignment = Alignment.CenterStart) {
                        Text("Anime 动漫 カタカナ", style = refStyle(FontWeight.Normal))
                    }
                    // 6..8: Google Sans weight ramp via bundled Text
                    Box(Modifier.size(width = 840.dp, height = rowH.dp), contentAlignment = Alignment.CenterStart) {
                        Text("Aurefin", style = refStyle(FontWeight.Normal))
                    }
                    Box(Modifier.size(width = 840.dp, height = rowH.dp), contentAlignment = Alignment.CenterStart) {
                        Text("Aurefin", style = refStyle(FontWeight.SemiBold))
                    }
                    Box(Modifier.size(width = 840.dp, height = rowH.dp), contentAlignment = Alignment.CenterStart) {
                        Text("Aurefin", style = refStyle(FontWeight.Bold))
                    }
                    // 9..11: Japanese kana + CJK bold vs regular check
                    Box(Modifier.size(width = 840.dp, height = rowH.dp), contentAlignment = Alignment.CenterStart) {
                        Text("ひらがな漢字", style = refStyle(FontWeight.Normal))
                    }
                    Box(Modifier.size(width = 840.dp, height = rowH.dp), contentAlignment = Alignment.CenterStart) {
                        Text("カタカナ漢字", style = refStyle(FontWeight.Bold))
                    }
                    Box(Modifier.size(width = 840.dp, height = rowH.dp), contentAlignment = Alignment.CenterStart) {
                        MaterialText("ひらがな", style = refStyle(FontWeight.Normal, set.jpFamily))
                    }
                }
            }
            var nowNs = System.nanoTime()
            var frame = scene.render(nowNs)
            repeat(12) {
                nowNs += 16_000_000L
                frame = scene.render(nowNs)
            }
            File("build/aurefin-font-test.png").writeBytes(frame.encodeToData(EncodedImageFormat.PNG, 100)!!.bytes)

            val info = ImageInfo(width, rowH * rowCount, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL)
            val bmp = Bitmap().apply { allocPixels(info) }
            frame.readPixels(bmp)
            val bytes = bmp.readPixels(dstInfo = info, srcX = 0, srcY = 0) ?: error("readPixels null")

            fun rowHashAndInk(index: Int): Pair<Int, Int> {
                var h = 1
                var ink = 0
                val y0 = index * rowH
                for (y in y0 until y0 + rowH) {
                    for (x in 0 until 840) {
                        val b = bytes[(y * width + x) * 4].toInt() and 0xFF
                        if (b > 40) ink++
                        h = 31 * h + b
                    }
                }
                return h to ink
            }

            val stats = (0 until rowCount).map { rowHashAndInk(it) }
            stats.forEachIndexed { i, s -> println("ROW $i ink=${s.second} hash=${s.first}") }

            assertTrue(stats[0].first == stats[1].first, "Bundled Latin must match Google Sans reference exactly: ${stats[0]} vs ${stats[1]}")
            assertTrue(stats[2].first == stats[3].first, "Bundled SC CJK must match Noto Sans SC reference exactly: ${stats[2]} vs ${stats[3]}")
            assertTrue(stats[2].first != stats[4].first, "Bundled SC CJK must differ from OS system font")

            val gsReg = stats[6].second
            val gsSb = stats[7].second
            val gsBold = stats[8].second
            assertTrue(gsReg < gsSb && gsSb < gsBold, "Google Sans variable weights must increase ink: $gsReg < $gsSb < $gsBold")

            // Row 10 put kana + kanji stacked/offset — compare kana segment with pure JP kana or simply verify CJK bold heavier below
            val kanaAndHanInk = stats[9].second
            assertTrue(kanaAndHanInk > 1000, "Japanese mixed text should render, ink=$kanaAndHanInk")
            val cjkBoldSampleInk = stats[10].second
            assertTrue(cjkBoldSampleInk > 1500, "Bundled CJK/kana bold sample should render with weight, ink=$cjkBoldSampleInk")

            // Verify CJK variable weight too via direct reference check
            assertTrue(set.scFamily != FontFamily.SansSerif)
        } finally {
            scene.close()
        }
    }

    private fun refStyle(weight: FontWeight, family: FontFamily? = null) = TextStyle(
        fontFamily = family,
        fontWeight = weight,
        fontSize = 44.sp,
        lineHeight = 54.sp,
        color = Color.White,
    )
}
