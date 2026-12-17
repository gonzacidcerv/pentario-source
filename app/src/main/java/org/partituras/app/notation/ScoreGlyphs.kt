package org.partituras.app.notation

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import org.partituras.core.Clef
import org.partituras.core.Fraction
import org.partituras.core.NotationDurations
import org.partituras.core.NotationBeams

/**
 * A real, filled treble clef glyph, shared by the interactive score and PDF.
 * Path outline adapted from Noto Music U+1D11E (Google, SIL Open Font License 1.1).
 * It is expressed as vectors; no font file is bundled in the project.
 * Coordinates are in the source glyph's 1000-unit em space (Y positive upwards).
 */
object ScoreGlyphs {
    private val gClef = Path().apply {
            moveTo(314f, 801f)
            quadTo(300f, 854f, 291f, 906f)
            quadTo(282f, 958f, 282f, 1012f)
            quadTo(282f, 1059f, 288.5f, 1100.5f)
            quadTo(295f, 1142f, 307f, 1177f)
            quadTo(320f, 1217f, 341f, 1252.5f)
            quadTo(362f, 1288f, 385.5f, 1311f)
            quadTo(409f, 1334f, 427f, 1334f)
            quadTo(451f, 1334f, 493f, 1249f)
            quadTo(514f, 1206f, 524f, 1156f)
            quadTo(534f, 1106f, 534f, 1049f)
            quadTo(534f, 978f, 515f, 907.5f)
            quadTo(496f, 837f, 459.5f, 775f)
            quadTo(423f, 713f, 372f, 666f)
            lineTo(407f, 498f)
            quadTo(422f, 500f, 432f, 501f)
            quadTo(442f, 502f, 447f, 502f)
            quadTo(508f, 502f, 556f, 467.5f)
            quadTo(604f, 433f, 632.5f, 377f)
            quadTo(661f, 321f, 661f, 254f)
            quadTo(661f, 177f, 621.5f, 115.5f)
            quadTo(582f, 54f, 503f, 25f)
            quadTo(508f, 8f, 532f, -117f)
            quadTo(538f, -147f, 541f, -164.5f)
            quadTo(544f, -182f, 545f, -195f)
            quadTo(546f, -208f, 546f, -225f)
            quadTo(546f, -275f, 521.5f, -314.5f)
            quadTo(497f, -354f, 455.5f, -376f)
            quadTo(414f, -398f, 363f, -398f)
            quadTo(311f, -398f, 271f, -378.5f)
            quadTo(231f, -359f, 208f, -324.5f)
            quadTo(185f, -290f, 185f, -245f)
            quadTo(185f, -197f, 211.5f, -165f)
            quadTo(238f, -133f, 287f, -133f)
            quadTo(329f, -133f, 355.5f, -163.5f)
            quadTo(382f, -194f, 382f, -236f)
            quadTo(382f, -272f, 357f, -299f)
            quadTo(332f, -326f, 292f, -326f)
            lineTo(282f, -326f)
            quadTo(308f, -365f, 364f, -365f)
            quadTo(433f, -365f, 472f, -320f)
            quadTo(511f, -275f, 511f, -205f)
            quadTo(511f, -188f, 507f, -159.5f)
            quadTo(503f, -131f, 493f, -91f)
            quadTo(483f, -51f, 477.5f, -25f)
            quadTo(472f, 1f, 470f, 12f)
            quadTo(436f, 2f, 390f, 2f)
            quadTo(304f, 2f, 222f, 52f)
            quadTo(142f, 102f, 96f, 184f)
            quadTo(50f, 266f, 50f, 361f)
            quadTo(50f, 451f, 91f, 530f)
            quadTo(132f, 609f, 192.5f, 675f)
            quadTo(253f, 741f, 314f, 801f)
            close()
            moveTo(341f, 826f)
            quadTo(364f, 838f, 390f, 870.5f)
            quadTo(416f, 903f, 440f, 945f)
            quadTo(464f, 987f, 479f, 1029.5f)
            quadTo(494f, 1072f, 494f, 1106f)
            quadTo(494f, 1142f, 483f, 1163f)
            quadTo(472f, 1184f, 445f, 1184f)
            quadTo(421f, 1184f, 398.5f, 1162f)
            quadTo(376f, 1140f, 358.5f, 1103.5f)
            quadTo(341f, 1067f, 331f, 1022f)
            quadTo(321f, 977f, 321f, 930f)
            quadTo(321f, 898f, 327.5f, 872f)
            quadTo(334f, 846f, 341f, 826f)
            close()
            moveTo(398f, 379f)
            quadTo(371f, 373f, 347f, 353.5f)
            quadTo(323f, 334f, 308.5f, 306.5f)
            quadTo(294f, 279f, 294f, 248f)
            quadTo(294f, 223f, 307f, 196.5f)
            quadTo(320f, 170f, 339f, 154f)
            quadTo(352f, 142f, 365f, 136f)
            quadTo(380f, 129f, 380f, 123f)
            quadTo(380f, 120f, 370f, 117f)
            quadTo(332f, 126f, 301.5f, 151f)
            quadTo(271f, 176f, 253.5f, 211.5f)
            quadTo(236f, 247f, 236f, 287f)
            quadTo(236f, 330f, 253.5f, 370f)
            quadTo(271f, 410f, 302.5f, 442f)
            quadTo(334f, 474f, 374f, 490f)
            lineTo(345f, 641f)
            quadTo(229f, 547f, 174.5f, 456.5f)
            quadTo(120f, 366f, 120f, 277f)
            quadTo(120f, 212f, 154f, 156f)
            quadTo(188f, 100f, 247f, 65.5f)
            quadTo(306f, 31f, 380f, 31f)
            quadTo(400f, 31f, 420.5f, 35f)
            quadTo(441f, 39f, 464f, 45f)
            close()
            moveTo(495f, 55f)
            quadTo(593f, 97f, 593f, 227f)
            quadTo(593f, 270f, 571f, 305.5f)
            quadTo(549f, 341f, 512f, 362f)
            quadTo(475f, 383f, 429f, 383f)
            close()
    }

    /**
     * Align the clef's interior curl around the G line (second line from below).
     * The same proportional mapping is used on Compose Canvas and PdfDocument.
     * centerX and staffTop are given in the caller's coordinate system (px or pt).
     */
    fun drawTrebleClef(canvas: Canvas, centerX: Float, staffTop: Float,
                       staffSpace: Float, color: Int) {
        require(staffSpace > 0f)
        val scale = staffSpace / 265f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        canvas.save()
        try {
            canvas.translate(centerX - 355.5f * scale, staffTop + 4f * staffSpace)
            canvas.scale(scale, -scale)
            canvas.drawPath(gClef, paint)
        } finally {
            canvas.restore()
        }
    }
    /** Single set of properly notated clefs for both screen and PDF. */
    fun drawClef(canvas: Canvas, clef: Clef, centerX: Float,
                 staffTop: Float, staffSpace: Float, color: Int) {
        require(staffSpace > 0f)
        if (clef == Clef.TREBLE) {
            drawTrebleClef(canvas, centerX, staffTop, staffSpace, color)
            return
        }
        val unit = staffSpace / 9f
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 2f * unit
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        when (clef) {
            Clef.BASS -> {
                // The two dots straddle the fourth line (F) from the bottom.
                val y = staffTop + staffSpace
                val comma = Path().apply {
                    moveTo(centerX - 6f * unit, y + 13f * unit)
                    cubicTo(centerX + 8f * unit, y + 11f * unit,
                        centerX + 12f * unit, y - 12f * unit,
                        centerX, y - 13f * unit)
                    cubicTo(centerX - 8f * unit, y - 13f * unit,
                        centerX - 6f * unit, y - 4f * unit,
                        centerX - 1f * unit, y - 5f * unit)
                }
                canvas.drawPath(comma, stroke)
                canvas.drawCircle(centerX - 0.5f * unit, y - 7f * unit,
                    2.3f * unit, fill)
                canvas.drawCircle(centerX + 12f * unit, staffTop + 0.5f * staffSpace,
                    2f * unit, fill)
                canvas.drawCircle(centerX + 12f * unit, staffTop + 1.5f * staffSpace,
                    2f * unit, fill)
            }
            Clef.ALTO -> {
                // The notch points to the middle (C4) staff line.
                val y = staffTop + 2f * staffSpace
                val upright = Paint(stroke.flags).apply {
                    this.color = color
                    style = Paint.Style.STROKE
                    strokeCap = Paint.Cap.ROUND
                    strokeWidth = 2.7f * unit
                }
                canvas.drawLine(centerX - 6f * unit, y - 18f * unit,
                    centerX - 6f * unit, y + 18f * unit, upright)
                upright.strokeWidth = 1.35f * unit
                canvas.drawLine(centerX, y - 18f * unit,
                    centerX, y + 18f * unit, upright)
                val brackets = Path().apply {
                    moveTo(centerX + 6f * unit, y - 13f * unit)
                    cubicTo(centerX + 18f * unit, y - 17f * unit,
                        centerX + 18f * unit, y - 2f * unit,
                        centerX + 7f * unit, y)
                    cubicTo(centerX + 18f * unit, y + 2f * unit,
                        centerX + 18f * unit, y + 17f * unit,
                        centerX + 6f * unit, y + 13f * unit)
                }
                canvas.drawPath(brackets, stroke)
                canvas.drawCircle(centerX + 7f * unit, y, 1.6f * unit, fill)
            }
            Clef.TREBLE -> Unit
        }
    }

    /**
     * Unified vector rest engraving used by the interactive staff AND Android
     * PdfDocument. The anchor is the rest centre chosen by the polyphony planner.
     * Unlike the old placeholder, whole/half, quarter and flagged rests differ.
     * Only exact notatable dotted values get printed as dotted glyphs.
     */
    fun drawRest(canvas: Canvas, centerX: Float, anchorY: Float,
                 staffSpace: Float, duration: Fraction, color: Int) {
        require(staffSpace > 0f)
        val unit = staffSpace / 9f
        val notation = NotationDurations.ofLength(duration)
        val base = notation?.base ?: duration
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 2.3f * unit
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        when {
            base >= Fraction.of(4) -> { // whole rest: block HANGS from the line
                canvas.drawRect(centerX - 5f * unit, anchorY,
                    centerX + 5f * unit, anchorY + 4f * unit, ink)
            }
            base >= Fraction.of(2) -> { // half rest: block SITS above the line
                canvas.drawRect(centerX - 5f * unit, anchorY - 4f * unit,
                    centerX + 5f * unit, anchorY, ink)
            }
            base >= Fraction.ONE -> { // recognizable angular quarter-rest zig-zag
                val zigzag = Path().apply {
                    moveTo(centerX - 1f * unit, anchorY - 10f * unit)
                    lineTo(centerX + 3f * unit, anchorY - 4f * unit)
                    lineTo(centerX - 1f * unit, anchorY + 1f * unit)
                    lineTo(centerX + 3f * unit, anchorY + 6f * unit)
                    lineTo(centerX - 1.7f * unit, anchorY + 11f * unit)
                    cubicTo(centerX - 6f * unit, anchorY + 6.3f * unit,
                        centerX - 6f * unit, anchorY + 2.6f * unit,
                        centerX - 1f * unit, anchorY + 2f * unit)
                }
                canvas.drawPath(zigzag, stroke)
            }
            else -> { // eighth / sixteenth / thirty-second rest
                val levels = NotationBeams.beamLevel(base).coerceIn(1, 3)
                canvas.drawLine(centerX + 2f * unit, anchorY - 11f * unit,
                    centerX - 1.5f * unit, anchorY + 11f * unit, stroke)
                repeat(levels) { index ->
                    val cy = anchorY - (8f - index * 6f) * unit
                    canvas.drawCircle(centerX - 2f * unit, cy, 2.1f * unit, ink)
                    val hook = Path().apply {
                        moveTo(centerX - 2f * unit, cy)
                        cubicTo(centerX + 8.2f * unit, cy + 2f * unit,
                            centerX + 7f * unit, cy + 7f * unit,
                            centerX + 2f * unit, cy + 8f * unit)
                    }
                    canvas.drawPath(hook, stroke)
                }
            }
        }
        repeat(notation?.dots ?: 0) { index ->
            canvas.drawCircle(centerX + (12f + index * 5f) * unit,
                anchorY - 3.5f * unit, 1.4f * unit, ink)
        }
    }

    /**
     * Consistent vector accidentals on screen and PDF. The supplied scale is
     * proportional to staff height: 1.0 at a 9-point print staff. These strokes
     * do not depend on Unicode glyph metrics or the Android default font.
     */
    fun drawAccidental(canvas: Canvas, alteration: Int, x: Float, y: Float,
                       scale: Float, color: Int) {
        require(alteration in -2..2 && scale > 0f)
        if (kotlin.math.abs(alteration) == 2) {
            drawAccidental(canvas, alteration / 2, x - 5.2f * scale, y, scale, color)
            drawAccidental(canvas, alteration / 2, x + 5.2f * scale, y, scale, color)
            return
        }
        val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.SQUARE
            strokeJoin = Paint.Join.ROUND
        }
        fun line(x0: Float, y0: Float, x1: Float, y1: Float, thickness: Float) {
            pen.strokeWidth = thickness * scale
            canvas.drawLine(x + x0 * scale, y + y0 * scale,
                x + x1 * scale, y + y1 * scale, pen)
        }
        when (alteration) {
            1 -> {
                line(-2.7f, -11f, -2.7f, 9f, 1.25f)
                line(3.2f, -12f, 3.2f, 8f, 1.25f)
                line(-6f, -2.1f, 6.5f, -4.8f, 2.25f)
                line(-6f, 4.9f, 6.5f, 2.2f, 2.25f)
            }
            -1 -> {
                line(-3f, -13.5f, -3f, 5f, 1.65f)
                pen.strokeWidth = 1.8f * scale
                val bowl = Path().apply {
                    moveTo(x - 3f * scale, y - 2.3f * scale)
                    cubicTo(x + 5.7f * scale, y - 7.5f * scale,
                        x + 8.5f * scale, y - 0.2f * scale,
                        x + 3.5f * scale, y + 4.2f * scale)
                    cubicTo(x + 0.9f * scale, y + 7.2f * scale,
                        x - 1.9f * scale, y + 7.3f * scale,
                        x - 3f * scale, y + 4.8f * scale)
                }
                canvas.drawPath(bowl, pen)
            }
            0 -> {
                line(-3.6f, -12f, -3.6f, 5.5f, 1.4f)
                line(3.2f, -6f, 3.2f, 11f, 1.4f)
                line(-3.6f, -1.1f, 3.2f, -3.2f, 2.1f)
                line(-3.6f, 5.5f, 3.2f, 3.5f, 2.1f)
            }
        }
    }

}
