package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScorePrintContextTest {
    @Test fun noNewContextInMiddleOfSystem() {
        val g = ScorePrintContext.geometry(false, false, false, -1, 1f)
        assertEquals(null, g.clefCenter)
        assertEquals(null, g.firstAccidentalX)
        assertEquals(null, g.meterCenter)
        assertEquals(15.0, g.noteStart.toDouble(), 0.001)
    }
    @Test fun sevenFlatsHaveNonOverlappingHorizontalSlots() {
        val one = ScorePrintContext.geometry(true, true, true, -1, 1f)
        val seven = ScorePrintContext.geometry(true, true, true, -7, 1f)
        assertTrue(seven.noteStart - one.noteStart >= 6f * seven.accidentalStep)
        assertTrue(seven.noteStart > (seven.firstAccidentalX ?: 0f) + 6f * seven.accidentalStep + 21f)
    }
    @Test fun noteOffsetAndGeometryScaleTogether() {
        val one = ScorePrintContext.geometry(true, true, true, 3, 1f)
        val large = ScorePrintContext.geometry(true, true, true, 3, 1.25f)
        assertEquals((one.noteStart * 1.25f).toDouble(), large.noteStart.toDouble(), 0.01)
    }
    @Test fun flatsInBassClefUseCorrectRegister() {
        val glyphs = ScorePrintContext.keyGlyphs(Clef.BASS, -7)
        assertEquals(listOf(NoteStep.B, NoteStep.E, NoteStep.A, NoteStep.D,
            NoteStep.G, NoteStep.C, NoteStep.F), glyphs.map { it.step })
        assertTrue(glyphs.all { it.octave == 3 })
    }
    @Test fun trebleKeySignatureIsCorrectForBbMajor() {
        val glyphs = ScorePrintContext.keyGlyphs(Clef.TREBLE, -2)
        assertEquals(listOf(PrintKeyGlyph(NoteStep.B, 4, -1),
            PrintKeyGlyph(NoteStep.E, 5, -1)), glyphs)
    }
    @Test fun keySignatureSupportsMajorAndMinorWithoutChangingSource() {
        for (clef in Clef.values()) {
            for (fifths in -7..7) {
                val glyphs = ScorePrintContext.keyGlyphs(clef, fifths)
                assertEquals(kotlin.math.abs(fifths), glyphs.size)
                assertTrue(glyphs.all { it.alteration == if (fifths > 0) 1 else -1 })
            }
        }
    }
}
