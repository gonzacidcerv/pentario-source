package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class NotationChordEngravingTest {
    private fun pitch(step: NoteStep, octave: Int = 4, alteration: Int = 0): NotatedPitch =
        NotatedPitch.fromWritten(WrittenPitch(SpelledPitchClass(step, alteration), octave),
            InstrumentTransposition())

    @Test fun secondsAreSeparatedRegardlessOfInputOrder() {
        val pitches = listOf(pitch(NoteStep.D), pitch(NoteStep.C), pitch(NoteStep.E))
        val up = NotationChordEngraving.layout(pitches, stemUp = true)
        assertEquals(listOf(-1, 0, 0), up.map { it.headColumn })
        val down = NotationChordEngraving.layout(pitches, stemUp = false)
        assertEquals(listOf(1, 0, 0), down.map { it.headColumn })
        assertEquals(listOf(0, 0, -1), NotationChordEngraving.layout(pitches.reversed(), true).map { it.headColumn })
    }

    @Test fun isolatedThirdsNeverNeedDisplacement() {
        val plan = NotationChordEngraving.layout(
            listOf(pitch(NoteStep.C), pitch(NoteStep.E), pitch(NoteStep.G)), true)
        assertEquals(listOf(0, 0, 0), plan.map { it.headColumn })
        assertTrue(plan.all { it.accidentalColumn == null })
    }

    @Test fun accidentalColumnsAvoidCollisionAndReuseDistantRows() {
        val pitches = listOf(pitch(NoteStep.C), pitch(NoteStep.D), pitch(NoteStep.G), pitch(NoteStep.A))
        val plan = NotationChordEngraving.layout(pitches, true, setOf(0, 1, 2, 3))
        assertEquals(plan[3].accidentalColumn, plan[1].accidentalColumn)
        assertNotEquals(plan[0].accidentalColumn, plan[1].accidentalColumn)
        assertNotEquals(plan[2].accidentalColumn, plan[3].accidentalColumn)
        assertEquals(plan[0].accidentalColumn, plan[2].accidentalColumn)
    }

    @Test fun anAccidentalMayBeAbsentWithoutAffectingOtherLanes() {
        val pitches = listOf(pitch(NoteStep.C), pitch(NoteStep.D), pitch(NoteStep.E))
        val plan = NotationChordEngraving.layout(pitches, false, setOf(0, 2))
        assertEquals(null, plan[1].accidentalColumn)
        assertEquals(2, plan.count { it.accidentalColumn != null })
    }

    @Test fun unisonsOnlySeparateDifferentVoicesAtIdenticalOnsets() {
        val a = ScoreEvent.Note("a", Fraction.ZERO, Fraction.ONE, listOf(pitch(NoteStep.C)))
        val b = ScoreEvent.Note("b", Fraction.ZERO, Fraction.ONE, listOf(pitch(NoteStep.C)))
        val c = ScoreEvent.Note("c", Fraction.ONE, Fraction.ONE, listOf(pitch(NoteStep.C)))
        val v1 = Voice("v1", 1, listOf(a, c))
        val v2 = Voice("v2", 2, listOf(b))
        assertEquals(setOf("a", "b"), NotationChordEngraving.sharedUnisonIds(listOf(v1, v2)))
        val other = Voice("other", 2, listOf(b.copy(pitches = listOf(pitch(NoteStep.G)))))
        assertTrue(NotationChordEngraving.sharedUnisonIds(listOf(v1, other)).isEmpty())
    }

    @Test fun accidentalWidthReserveIsConservativeAndDoesNotMutateMeasure() {
        val chord = ScoreEvent.Note("notes", Fraction.ZERO, Fraction.ONE,
            listOf(pitch(NoteStep.C, alteration = 1), pitch(NoteStep.D, alteration = 1),
                pitch(NoteStep.E, alteration = 1), pitch(NoteStep.F, alteration = 1)))
        val measure = Measure("measure", 1, listOf(Voice("voice", 1, listOf(chord))))
        val key = KeySignature(0, Mode.MAJOR)
        assertEquals(4, NotationChordEngraving.accidentalColumnsNeeded(measure, key))
        assertEquals(listOf(chord), measure.voices.single().events)
        val natural = chord.copy(pitches = listOf(pitch(NoteStep.C), pitch(NoteStep.E)))
        assertEquals(0, NotationChordEngraving.accidentalColumnsNeeded(
            measure.copy(voices = listOf(Voice("v", 1, listOf(natural)))), key))
    }

    @Test fun voiceOffsetsOpenUnisonsButDoNotMoveOtherEvents() {
        assertEquals(0.0, NotationChordEngraving.voiceOffset(1, false, 7f, 6f).toDouble(), 0.001)
        assertEquals(7.0, NotationChordEngraving.voiceOffset(2, false, 7f, 6f).toDouble(), 0.001)
        assertEquals(-6.0, NotationChordEngraving.voiceOffset(1, true, 7f, 6f).toDouble(), 0.001)
        assertEquals(13.0, NotationChordEngraving.voiceOffset(2, true, 7f, 6f).toDouble(), 0.001)
    }
}
