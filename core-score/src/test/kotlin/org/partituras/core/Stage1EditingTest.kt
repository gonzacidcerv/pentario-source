package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class Stage1EditingTest {
    private fun pitch(step: NoteStep, octave: Int = 4) = WrittenPitch(SpelledPitchClass(step), octave)
    private fun events(score: ScoreDocument) = score.parts.first().staves.first().measures.flatMap { it.voices.first().events }

    @Test fun eightFiveFourMeasuresAreExact() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 10)
        repeat(40) { score = AppendMusic(listOf(pitch(NoteStep.C)), Fraction.ONE, 20L).apply(score) }
        assertEquals(8, score.parts.single().staves.single().measures.size)
        assertEquals(40, events(score).size)
        assertEquals(EntryCursor(9, Fraction.ZERO), ScoreEditing.nextCursor(score))
        ScoreValidator.requireValid(score)
    }

    @Test fun threeQuarterNotesAdvanceOneBeatEach() {
        var score = ScoreFactory.empty(nowMs = 100L)
        listOf(NoteStep.C, NoteStep.D, NoteStep.E).forEach { step ->
            score = AppendMusic(listOf(pitch(step)), Fraction.ONE, 100L).apply(score)
        }
        assertEquals(listOf(Fraction.ZERO, Fraction.ONE, Fraction.of(2)), events(score).map { it.at })
        assertEquals(EntryCursor(1, Fraction.of(3)), ScoreEditing.nextCursor(score))
    }

    @Test fun triadIsOneEventAndPlaysThreePitchesTogether() {
        val score = AppendMusic(listOf(pitch(NoteStep.C), pitch(NoteStep.E), pitch(NoteStep.G)),
            Fraction.ONE, 100L).apply(ScoreFactory.empty(nowMs = 100L))
        val notes = events(score).single() as ScoreEvent.Note
        assertEquals(3, notes.pitches.size)
        assertEquals(listOf(60, 64, 67), ScorePlayback.plan(score).notes.map { it.midi })
        assertEquals(listOf(0.0, 0.0, 0.0), ScorePlayback.plan(score).notes.map { it.startSeconds })
    }

    @Test fun crossBarIsSplitAndTiedThenSoundsUninterrupted() {
        val score = AppendMusic(listOf(pitch(NoteStep.C)), Fraction.of(6), 100L)
            .apply(ScoreFactory.empty(meter = Meter(5, 4), nowMs = 100L))
        val notes = events(score).map { it as ScoreEvent.Note }
        assertEquals(2, notes.size)
        assertEquals(Fraction.of(5), notes[0].duration)
        assertEquals(Fraction.ONE, notes[1].duration)
        assertEquals(true, notes[0].tiedToNext && notes[1].tiedFromPrevious)
        val plan = ScorePlayback.plan(score)
        assertEquals(1, plan.notes.size)
        assertEquals(3.0, plan.notes.single().durationSeconds, 1e-9)
    }

    @Test fun eraseReplacementUndoRedoAndDuplicatingStayIndependent() {
        val initial = ScoreFactory.empty(nowMs = 100L)
        val history = ScoreHistory(initial)
        history.execute(AppendMusic(listOf(pitch(NoteStep.C)), Fraction.ONE, 101L))
        val id = events(history.current).single().id
        history.execute(ReplaceMusic(id, listOf(pitch(NoteStep.D)), 102L))
        assertEquals(62, (events(history.current).single() as ScoreEvent.Note).pitches.single().concert.midi)
        history.undo()
        assertEquals(60, (events(history.current).single() as ScoreEvent.Note).pitches.single().concert.midi)
        history.redo()
        assertEquals(62, (events(history.current).single() as ScoreEvent.Note).pitches.single().concert.midi)
        history.execute(EraseMusic(id, 103L))
        assertEquals(true, events(history.current).single() is ScoreEvent.Rest)
        val copy = history.current.duplicate(nowMs = 200L)
        assertNotEquals(history.current.id, copy.id)
        assertNotEquals(events(history.current).single().id, events(copy).single().id)
        assertEquals(ScorePlayback.plan(history.current).notes, ScorePlayback.plan(copy).notes)
        ScoreValidator.requireValid(copy)
    }
}
