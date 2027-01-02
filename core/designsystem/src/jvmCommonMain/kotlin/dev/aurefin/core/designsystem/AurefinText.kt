package dev.aurefin.core.designsystem

import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit

/**
 * Drop-in replacement for Material3 [androidx.compose.material3.Text] with identical parameter names
 * and defaults. Injects script-specific font spans so Latin renders in bundled Google Sans and
 * CJK renders in bundled Noto Sans SC/TC/JP on Compose Desktop (where a multi-family FontFamily list
 * would otherwise only apply its first typeface and route CJK to OS system fallback fonts).
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    autoSize: TextAutoSize? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) {
    val set = AurefinFonts.currentSet()
    if (set == null || fontFamily != null) {
        MaterialText(
            text = text,
            modifier = modifier,
            color = color,
            autoSize = autoSize,
            fontSize = fontSize,
            fontStyle = fontStyle,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            letterSpacing = letterSpacing,
            textDecoration = textDecoration,
            textAlign = textAlign,
            lineHeight = lineHeight,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines,
            onTextLayout = onTextLayout,
            style = style.withAurefinCrispRaster(),
        )
        return
    }

    val runs = remember(text) { AurefinFonts.scriptSpanRanges(text) }
    if (runs.size == 1) {
        // Single script bucket: pass fontFamily directly (plain String overload) to avoid
        // conflicting base-style fontFamily vs full-string SpanStyle overrides.
        val singleFamily = familyForBucket(runs[0].third, set)
        MaterialText(
            text = text,
            modifier = modifier,
            color = color,
            autoSize = autoSize,
            fontSize = fontSize,
            fontStyle = fontStyle,
            fontWeight = fontWeight,
            fontFamily = singleFamily,
            letterSpacing = letterSpacing,
            textDecoration = textDecoration,
            textAlign = textAlign,
            lineHeight = lineHeight,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines,
            onTextLayout = onTextLayout,
            style = style.withAurefinCrispRaster(),
        )
        return
    }

    val annotated = remember(text, set) {
        buildScriptAnnotatedString(text, set)
    }
    MaterialText(
        text = annotated,
        modifier = modifier,
        color = color,
        autoSize = autoSize,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = set.googleSansFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        textAlign = textAlign,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        inlineContent = emptyMap(),
        onTextLayout = onTextLayout,
        style = style.withAurefinCrispRaster(),
    )
}

@Composable
fun Text(
    text: AnnotatedString,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    autoSize: TextAutoSize? = null,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontStyle: FontStyle? = null,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    textDecoration: TextDecoration? = null,
    textAlign: TextAlign? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    overflow: TextOverflow = TextOverflow.Clip,
    softWrap: Boolean = true,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    inlineContent: Map<String, InlineTextContent> = emptyMap(),
    onTextLayout: (TextLayoutResult) -> Unit = {},
    style: TextStyle = LocalTextStyle.current,
) {
    val set = AurefinFonts.currentSet()
    if (set == null || fontFamily != null) {
        MaterialText(
            text = text,
            modifier = modifier,
            color = color,
            autoSize = autoSize,
            fontSize = fontSize,
            fontStyle = fontStyle,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            letterSpacing = letterSpacing,
            textDecoration = textDecoration,
            textAlign = textAlign,
            lineHeight = lineHeight,
            overflow = overflow,
            softWrap = softWrap,
            maxLines = maxLines,
            minLines = minLines,
            inlineContent = inlineContent,
            onTextLayout = onTextLayout,
            style = style.withAurefinCrispRaster(),
        )
        return
    }

    val annotated = remember(text, set) {
        val builder = AnnotatedString.Builder(text)
        applyScriptSpans(builder, text.text, set)
        builder.toAnnotatedString()
    }
    MaterialText(
        text = annotated,
        modifier = modifier,
        color = color,
        autoSize = autoSize,
        fontSize = fontSize,
        fontStyle = fontStyle,
        fontWeight = fontWeight,
        fontFamily = set.googleSansFamily,
        letterSpacing = letterSpacing,
        textDecoration = textDecoration,
        textAlign = textAlign,
        lineHeight = lineHeight,
        overflow = overflow,
        softWrap = softWrap,
        maxLines = maxLines,
        minLines = minLines,
        inlineContent = inlineContent,
        onTextLayout = onTextLayout,
        style = style.withAurefinCrispRaster(),
    )
}

internal fun buildScriptAnnotatedString(text: String, set: AurefinFonts.BundledFontSet): AnnotatedString {
    val builder = AnnotatedString.Builder(text)
    applyScriptSpans(builder, text, set)
    return builder.toAnnotatedString()
}

private fun familyForBucket(bucket: ScriptFontBucket, set: AurefinFonts.BundledFontSet): FontFamily =
    when (bucket) {
        ScriptFontBucket.GOOGLE_SANS -> set.googleSansFamily
        ScriptFontBucket.NOTO_KANA -> {
            if (!set.hasDedicatedJpFont) {
                AurefinFonts.ensureJpFontLoadedAsync()
            }
            set.jpFamily
        }
        ScriptFontBucket.NOTO_HAN -> set.primaryCjkFamily
    }

internal fun applyScriptSpans(
    builder: AnnotatedString.Builder,
    text: CharSequence,
    set: AurefinFonts.BundledFontSet,
) {
    for ((start, end, bucket) in AurefinFonts.scriptSpanRanges(text)) {
        builder.addStyle(SpanStyle(fontFamily = familyForBucket(bucket, set)), start, end)
    }
}
