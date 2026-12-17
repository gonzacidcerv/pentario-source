package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class PositionEditingTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val d = WrittenPitch(SpelledPitchClass(NoteStep.D), 4)

    @Test fun insertsIntoFreeSpaceWithoutMovingOtherEvents() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 10L)
        score = AppendMusic(listOf(c), Fraction.ONE, 11L).apply(score)
        score = AppendMusic(listOf(d), Fraction.ONE, 12L).apply(score)
        val secondId = score.parts.first().staves.first().measures.first().voices.first().events[1].id
        score = EraseMusic(score.parts.first().staves.first().measures.first().voices.first().events[0].id, 13L).apply(score)
        // Erase produces a rest, so its slot is not a gap.
        assertEquals(EntryGap(1, Fraction.of(2), Fraction.of(3)), PositionEditing.gaps(score, 1).single())
        assertTrue(runCatching { InsertAtGap(1, Fraction.ZERO, listOf(c), Fraction.ONE, 14L).apply(score) }.isFailure)
        val history = ScoreHistory(score)
        history.execute(InsertAtGap(1, Fraction.of(2), listOf(c), Fraction.ONE, 14L))
        val events = history.current.parts.first().staves.first().measures.first().voices.first().events
        assertEquals(3, events.size)
        assertEquals(secondId, events[1].id)
        assertEquals(Fraction.ONE, events[1].at)
        assertEquals(Fraction.of(2), events[2].at)
        ScoreValidator.requireValid(history.current)
        history.undo()
        assertEquals(score, history.current)
    }

    @Test fun refusesOverrunAndNonexistentMeasure() {
        val score = ScoreFactory.empty(meter = Meter(3, 4), nowMs = 10L)
        assertEquals(EntryGap(1, Fraction.ZERO, Fraction.of(3)), PositionEditing.gaps(score, 1).single())
        assertTrue(runCatching { InsertAtGap(1, Fraction.of(2), listOf(c), Fraction.of(2), 11L).apply(score) }.isFailure)
        assertTrue(runCatching { InsertAtGap(2, Fraction.ZERO, listOf(c), Fraction.ONE, 11L).apply(score) }.isFailure)
        val changed = InsertAtGap(1, Fraction.ONE, emptyList(), Fraction.ONE, 11L).apply(score)
        assertEquals(2, PositionEditing.gaps(changed, 1).size)
    }
}
