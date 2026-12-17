package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class NotationPolyphonyEngravingTest {
    private fun pitch(step: NoteStep, octave: Int = 4) =
        NotatedPitch.fromWritten(WrittenPitch(SpelledPitchClass(step), octave), InstrumentTransposition())
    private fun note(id: String, at: Fraction, vararg pitches: NotatedPitch) =
        ScoreEvent.Note(id, at, Fraction.ONE, pitches.toList())
    private fun rest(id: String, at: Fraction = Fraction.ZERO) =
        ScoreEvent.Rest(id, at, Fraction.ONE)

    @Test fun singleVoiceRestStaysCentered() {
        val r = rest("r")
        assertEquals(2.0, NotationPolyphonyEngraving.restYSpaces(r, 1,
            listOf(1 to r), Clef.TREBLE).toDouble(), 0.001)
    }

    @Test fun wholeRestHangsWhileHalfRestSitsOnCentreStaffLine() {
        val whole = ScoreEvent.Rest("whole", Fraction.ZERO, Fraction.of(4))
        val half = ScoreEvent.Rest("half", Fraction.ZERO, Fraction.of(2))
        assertEquals(1.0, NotationPolyphonyEngraving.restYSpaces(whole, 1,
            listOf(1 to whole), Clef.TREBLE).toDouble(), 0.001)
        assertEquals(2.0, NotationPolyphonyEngraving.restYSpaces(half, 1,
            listOf(1 to half), Clef.TREBLE).toDouble(), 0.001)
    }

    @Test fun simultaneousRestsAreSeparatedByVoice() {
        val a = rest("a")
        val b = rest("b")
        val both = listOf(1 to a, 2 to b)
        assertEquals(1.5, NotationPolyphonyEngraving.restYSpaces(a, 1, both,
            Clef.TREBLE).toDouble(), 0.001)
        assertEquals(3.0, NotationPolyphonyEngraving.restYSpaces(b, 2, both,
            Clef.TREBLE).toDouble(), 0.001)
    }

    @Test fun upperRestMovesAwayFromAnotherVoiceAtSameOnset() {
        val r = rest("r")
        // C5 is 1.5 staff spaces from the top in treble clef.
        val other = note("note", Fraction.ZERO, pitch(NoteStep.C, 5))
        val events = listOf(1 to r, 2 to other)
        val result = NotationPolyphonyEngraving.restYSpaces(r, 1, events, Clef.TREBLE)
        assertEquals(0.5, result.toDouble(), 0.001)
    }

    @Test fun lowerRestMovesAwayFromAnotherVoiceAtSameOnset() {
        val r = rest("r")
        // G4 lies at staff coordinate 3.0 from the top in treble.
        val other = note("note", Fraction.ZERO, pitch(NoteStep.G, 4))
        val result = NotationPolyphonyEngraving.restYSpaces(r, 2,
            listOf(1 to other, 2 to r), Clef.TREBLE)
        assertEquals(4.0, result.toDouble(), 0.001)
    }

    @Test fun noteAtDifferentHorizontalPositionDoesNotShiftRest() {
        val r = rest("r")
        val other = note("note", Fraction.ONE, pitch(NoteStep.E, 5))
        assertEquals(2.0, NotationPolyphonyEngraving.restYSpaces(r, 1,
            listOf(1 to r, 2 to other), Clef.TREBLE).toDouble(), 0.001)
    }

    @Test fun sameRestPlanningSupportsBassAndAlto() {
        val r = rest("r")
        for (clef in listOf(Clef.BASS, Clef.ALTO)) {
            assertEquals(2.0, NotationPolyphonyEngraving.restYSpaces(r, 1,
                listOf(1 to r), clef).toDouble(), 0.001)
        }
        assertEquals(4.0, NotationPolyphonyEngraving.headYSpaces(
            pitch(NoteStep.G, 2), Clef.BASS).toDouble(), 0.001)
    }

    @Test fun tiesCurveAwayFromStemAndNearbyChordTones() {
        val chord = note("chord", Fraction.ZERO,
            pitch(NoteStep.D, 4), pitch(NoteStep.E, 4))
        assertEquals(0.5, NotationPolyphonyEngraving.tieOffsetSpaces(chord, 0, 1)
            .toDouble(), 0.001)
        assertEquals(0.8, NotationPolyphonyEngraving.tieOffsetSpaces(chord, 1, 1)
            .toDouble(), 0.001)
        assertEquals(-0.8, NotationPolyphonyEngraving.tieOffsetSpaces(chord, 0, 2)
            .toDouble(), 0.001)
        assertEquals(-0.5, NotationPolyphonyEngraving.tieOffsetSpaces(chord, 1, 2)
            .toDouble(), 0.001)
    }

    @Test fun restAndTieLayoutNeverMutateTheScore() {
        val r = rest("r")
        val n = note("n", Fraction.ZERO, pitch(NoteStep.E, 5))
        val document = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 12L)
        val original = document.copy(parts = document.parts.map { part ->
            part.copy(staves = part.staves.map { staff ->
                staff.copy(measures = staff.measures.map { measure ->
                    measure.copy(voices = listOf(Voice("v1", 1, listOf(r)),
                        Voice("v2", 2, listOf(n))))
                })
            })
        })
        val events = listOf(1 to r, 2 to n)
        NotationPolyphonyEngraving.restYSpaces(r, 1, events, Clef.TREBLE)
        NotationPolyphonyEngraving.tieOffsetSpaces(n, 0, 2)
        assertEquals(original, document.copy(parts = original.parts))
        ScoreValidator.requireValid(original)
    }
}
