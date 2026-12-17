package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScoreMeasureTargetsTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val d = WrittenPitch(SpelledPitchClass(NoteStep.D), 4)

    @Test fun selectedRestGetsFilledWithoutAppendingToScoreEnd() {
        val base = ScoreFactory.empty(meter = Meter(4,4), nowMs = 1L)
        val full = AppendMusic(emptyList(), Fraction.of(4), 2L).apply(base)
        val id = full.parts.single().staves.single().id
        val target = ScoreMeasureTargets.firstAvailable(full, id, 1, 1, Fraction.ONE)
        assertTrue(target is MeasureWritingTarget.ReplaceRest)
        val rest = target as MeasureWritingTarget.ReplaceRest
        val filled = FillRestWithNote(rest.eventId, listOf(c), Fraction.ONE, 3L).apply(full)
        assertEquals(1, filled.parts.single().staves.single().measures.size)
        val next = ScoreMeasureTargets.firstAvailable(filled, id, 1, 1, Fraction.ONE)
        assertTrue(next is MeasureWritingTarget.ReplaceRest)
        assertEquals(Fraction.ONE, (next as MeasureWritingTarget.ReplaceRest).at)
    }

    @Test fun occupiedMeasureDoesNotAppendAndGapPrecedesLaterRest() {
        val base = ScoreFactory.empty(nowMs = 1L)
        val quarter = AppendMusic(listOf(c), Fraction.ONE, 2L).apply(base)
        val id = quarter.parts.single().staves.single().id
        val gaps = ScoreMeasureTargets.firstAvailable(quarter, id, 1, 1, Fraction.ONE)
        assertEquals(MeasureWritingTarget.InsertGap(Fraction.ONE), gaps)
        val entire = AppendMusic(listOf(c), Fraction.of(4), 3L).apply(base)
        assertEquals(null, ScoreMeasureTargets.firstAvailable(entire, id, 1, 1, Fraction.ONE))
    }

    @Test fun selectedMeasureLookupNeverTargetsOtherMeasure() {
        val base = ScoreFactory.empty(nowMs = 1L)
        val score = AppendMusic(listOf(d), Fraction.of(5), 2L).apply(base)
        val id = score.parts.single().staves.single().id
        assertEquals(null, ScoreMeasureTargets.firstAvailable(score, id, 1, 3, Fraction.ONE))
        assertEquals(MeasureWritingTarget.InsertGap(Fraction.ONE),
            ScoreMeasureTargets.firstAvailable(score, id, 1, 2, Fraction.ONE))
    }
}
