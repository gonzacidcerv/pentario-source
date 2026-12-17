package org.partituras.core

import kotlin.math.abs

/**
 * Print-only horizontal reservations for clef, key and meter. Shared by the
 * pagination engine and PdfScoreExporter so that symbols never steal the
 * first note's space. Coordinates are relative to the left barline, in pt.
 */
data class PrintContextGeometry(
    val clefCenter: Float?, val firstAccidentalX: Float?, val meterCenter: Float?,
    val noteStart: Float, val accidentalStep: Float
)

data class PrintKeyGlyph(val step: NoteStep, val octave: Int, val alteration: Int)

object ScorePrintContext {
    fun geometry(firstBarInSystem: Boolean, changeKey: Boolean,
                 changeMeter: Boolean, fifths: Int, scale: Float,
                 changeClef: Boolean = false): PrintContextGeometry {
        require(fifths in -7..7) { "Armadura fuera de rango." }
        require(scale > 0f) { "Escala no válida." }
        var cursor = 5f * scale
        val clefX = if (firstBarInSystem || changeClef) cursor + 14f * scale else null
        if (firstBarInSystem || changeClef) cursor += 35f * scale
        val keyX = if (firstBarInSystem || changeKey) cursor else null
        val keyStep = 10f * scale
        if (keyX != null) cursor += abs(fifths) * keyStep + 5f * scale
        val meterX = if (firstBarInSystem || changeMeter) cursor + 11f * scale else null
        if (meterX != null) cursor += 27f * scale
        return PrintContextGeometry(clefX, keyX, meterX, cursor + 10f * scale, keyStep)
    }

    /** Standard placement of the circle of fifths in G, F and C clefs. */
    fun keyGlyphs(clef: Clef, fifths: Int): List<PrintKeyGlyph> {
        require(fifths in -7..7) { "Armadura fuera de rango." }
        if (fifths == 0) return emptyList()
        val sharp = fifths > 0
        val steps = if (sharp) listOf(NoteStep.F, NoteStep.C, NoteStep.G,
            NoteStep.D, NoteStep.A, NoteStep.E, NoteStep.B)
        else listOf(NoteStep.B, NoteStep.E, NoteStep.A,
            NoteStep.D, NoteStep.G, NoteStep.C, NoteStep.F)
        val octaves = when (clef) {
            Clef.TREBLE -> if (sharp) listOf(5, 5, 5, 5, 4, 5, 4)
                else listOf(4, 5, 4, 5, 4, 5, 4)
            // In the bass clef, flats are in the upper half of the staff,
            // not below it (the older code mistakenly put B2 at the bottom).
            Clef.BASS -> if (sharp) listOf(3, 3, 3, 3, 2, 3, 2)
                else listOf(3, 3, 3, 3, 3, 3, 3)
            Clef.ALTO -> if (sharp) listOf(4, 4, 4, 4, 3, 4, 3)
                else listOf(3, 4, 3, 4, 3, 4, 3)
        }
        return (0 until abs(fifths)).map { i ->
            PrintKeyGlyph(steps[i], octaves[i], if (sharp) 1 else -1)
        }
    }
}
