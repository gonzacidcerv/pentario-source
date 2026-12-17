package org.partituras.app.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit

/** Translates existing Compose text without changing musical model or serialized strings.
 * Spanish is the canonical source; resource-backed labels are available in six languages.
 */
@Composable
fun Text(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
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
    style: TextStyle = LocalTextStyle.current
) {
    val ctx = LocalContext.current
    // Only the literal UI labels are translated; user titles and musical pitches remain untouched.
    val localized = UiTranslations.ids[text]?.let { ctx.getString(it) } ?: when {
        text.startsWith("Timbre de ") -> ctx.getString(UiTranslations.ids.getValue("Timbre de")) + " " + text.removePrefix("Timbre de ")
        text.startsWith("Timbre: ") -> ctx.getString(UiTranslations.ids.getValue("Timbre:")) + " " + text.removePrefix("Timbre: ")
        text.startsWith("▶ Desde ") -> ctx.getString(UiTranslations.ids.getValue("▶ Desde")) + " " + text.removePrefix("▶ Desde ")
        text.startsWith("COMPÁS ") -> ctx.getString(UiTranslations.ids.getValue("Compás")).uppercase() + " " + text.removePrefix("COMPÁS ")
        else -> text
    }
    // Explicit names prevent Compose API additions (e.g. autoSize) from shifting
    // positional arguments into incompatible parameters during Kotlin compilation.
    androidx.compose.material3.Text(
        text = localized,
        modifier = modifier,
        color = color,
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
        style = style
    )
}
