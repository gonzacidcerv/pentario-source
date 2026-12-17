package org.partituras.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Compact, vector-drawn musical duration. The *touch target* is at least
 * 54 x 48 dp regardless of symbol size; no music font or Unicode fallback.
 * TalkBack gets the complete figure name from the FilterChip semantics.
 */
@Composable
internal fun DurationFigureChip(
    figureIndex: Int,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    require(figureIndex in 0..5)
    FilterChip(
        selected = selected,
        onClick = onClick,
        modifier = Modifier.defaultMinSize(minWidth = 54.dp, minHeight = 48.dp)
            .semantics { contentDescription = label },
        label = { DurationNoteGlyph(figureIndex, LocalContentColor.current) }
    )
}

@Composable
private fun DurationNoteGlyph(figure: Int, color: Color) {
    Canvas(modifier = Modifier.size(width = 28.dp, height = 31.dp)) {
        val unit = size.width / 28f
        val cx = 10.1f * unit
        val cy = 20.5f * unit
        val headWidth = if (figure == 0) 16.3f * unit else 14.4f * unit
        val headHeight = if (figure == 0) 9.2f * unit else 8.6f * unit
        rotate(-21f, Offset(cx, cy)) {
            drawOval(
                color = color,
                topLeft = Offset(cx - headWidth / 2f, cy - headHeight / 2f),
                size = Size(headWidth, headHeight),
                style = if (figure <= 1) Stroke(width = 2.2f * unit)
                    else androidx.compose.ui.graphics.drawscope.Fill
            )
        }
        if (figure >= 1) {
            val stemX = cx + headWidth * 0.43f
            val stemTop = 2.7f * unit
            drawLine(color, Offset(stemX, cy), Offset(stemX, stemTop),
                strokeWidth = 2f * unit)
            val flags = (figure - 2).coerceIn(0, 3)
            repeat(flags) { flag ->
                val top = stemTop + flag * 5.2f * unit
                val curve = Path().apply {
                    moveTo(stemX, top)
                    cubicTo(stemX + 10.2f * unit, top + 0.5f * unit,
                        stemX + 9.4f * unit, top + 9f * unit,
                        stemX + 7.6f * unit, top + 12.7f * unit)
                }
                drawPath(curve, color, style = Stroke(width = 2.25f * unit))
            }
        }
    }
}
