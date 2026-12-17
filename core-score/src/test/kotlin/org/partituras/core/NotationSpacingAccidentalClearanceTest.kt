package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class NotationSpacingAccidentalClearanceTest {
    @Test fun accidentalLeftMarginIsProtectedAtLaterOnsets() {
        val times = listOf(Fraction.ZERO, Fraction.ONE, Fraction.of(2), Fraction.of(3))
        val axis = NotationSpacing.positions(times, Meter(5, 4), 0f, 280f,
            24f, mapOf(Fraction.ONE to 55f, Fraction.of(2) to 43f))
        assertTrue(axis.getValue(Fraction.ONE) - axis.getValue(Fraction.ZERO) >= 55f)
        assertTrue(axis.getValue(Fraction.of(2)) - axis.getValue(Fraction.ONE) >= 43f)
        assertTrue(axis.getValue(Fraction.of(3)) > axis.getValue(Fraction.of(2)))
    }

    @Test fun closeAccidentalsReserveMultipleColumnsAndLayoutDoesNotChangeNotes() {
        val pitches = listOf(NoteStep.C, NoteStep.D, NoteStep.E, NoteStep.F).map {
            NotatedPitch.fromWritten(WrittenPitch(SpelledPitchClass(it, 1), 5), InstrumentTransposition())
        }
        val note = ScoreEvent.Note("accidentals", Fraction.ONE, Fraction.ONE, pitches)
        val measure = Measure("measure", 1, listOf(Voice("voice", 1, listOf(note))))
        val plan = NotationAccidentalEngraving.plan(measure, KeySignature(0, Mode.MAJOR))
        assertTrue(plan.maxColumns >= 2)
        assertEquals(plan.maxColumns, plan.columnsAtOnset[Fraction.ONE])
        assertEquals(listOf(note), measure.voices.first().events)
    }
}
