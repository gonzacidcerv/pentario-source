package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScorePitchEditingTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val d = WrittenPitch(SpelledPitchClass(NoteStep.D), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)
    private val f = WrittenPitch(SpelledPitchClass(NoteStep.F), 4)
    private fun events(s: ScoreDocument, m: Int = 1, v: Int = 1): List<ScoreEvent> =
        s.parts.first().staves.first().measures[m - 1].voices.first { it.number == v }.events

    @Test fun changingOneChordNoteInEarlyMeasureDoesNotModifyLaterNotes() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1L)
        score = AppendToVoice(1, listOf(c, e), Fraction.ONE, 2L).apply(score)
        score = AppendToVoice(1, listOf(d), Fraction.of(5), 3L).apply(score)
        val chord = events(score, 1).first() as ScoreEvent.Note
        val later = events(score, 1).last()
        val history = ScoreHistory(score)
        history.execute(ChangeSinglePitch(chord.id, 0, f, 4L))
        val changed = events(history.current, 1).first() as ScoreEvent.Note
        assertEquals(chord.id, changed.id)
        assertEquals(listOf(f, e), changed.pitches.map { it.written })
        assertEquals(chord.duration, changed.duration)
        assertEquals(later, events(history.current, 1).last())
        history.undo()
        assertEquals(chord, events(history.current, 1).first())
        history.redo()
        assertEquals(f, (events(history.current, 1).first() as ScoreEvent.Note).pitches[0].written)
        ScoreValidator.requireValid(history.current)
    }

    @Test fun pitchEditOnSecondVoiceInLaterMeasureKeepsFirstVoice() {
        var score = ScoreFactory.empty(meter = Meter(4, 4), nowMs = 1L)
        score = AppendToVoice(1, listOf(c), Fraction.of(4), 2L).apply(score)
        score = AppendToVoice(2, listOf(e), Fraction.of(5), 3L).apply(score)
        val otherVoice = events(score, 1, 1)
        val target = events(score, 2, 2).single() as ScoreEvent.Note
        score = ChangeSinglePitch(target.id, 0, f, 4L).apply(score)
        assertEquals(f, (events(score, 2, 2).single() as ScoreEvent.Note).pitches.single().written)
        assertEquals(otherVoice, events(score, 1, 1))
        ScoreValidator.requireValid(score)
    }

    @Test fun erasingOneChordHeadPreservesOtherHeadAndUndo() {
        val original = AppendToVoice(1, listOf(c, e), Fraction.of(3, 2), 2L)
            .apply(ScoreFactory.empty(nowMs = 1L))
        val chord = events(original).single() as ScoreEvent.Note
        val history = ScoreHistory(original)
        history.execute(EraseSinglePitch(chord.id, 1, 3L))
        val remaining = events(history.current).single() as ScoreEvent.Note
        assertEquals(listOf(c), remaining.pitches.map { it.written })
        assertEquals(Fraction.of(3, 2), remaining.duration)
        assertEquals(chord.id, remaining.id)
        history.undo()
        assertEquals(chord, events(history.current).single())
        ScoreValidator.requireValid(history.current)
    }

    @Test fun duplicateChordPitchIsRejectedAtomically() {
        val original = AppendToVoice(1, listOf(c, e), Fraction.ONE, 2L)
            .apply(ScoreFactory.empty(nowMs = 1L))
        val chordId = events(original).single().id
        val history = ScoreHistory(original)
        assertTrue(runCatching { history.execute(ChangeSinglePitch(chordId, 0, e, 3L)) }.isFailure)
        assertEquals(original, history.current)
    }

    @Test fun changingPitchInsideCrossBarTieUpdatesAllLinkedFragments() {
        var original = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1L)
        original = AppendToVoice(2, listOf(c, e), Fraction.of(6), 2L).apply(original)
        val first = events(original, 1, 2).single() as ScoreEvent.Note
        val second = events(original, 2, 2).single() as ScoreEvent.Note
        val history = ScoreHistory(original)
        history.execute(ChangeSinglePitch(second.id, 1, f, 3L))
        val changedFirst = events(history.current, 1, 2).single() as ScoreEvent.Note
        val changedSecond = events(history.current, 2, 2).single() as ScoreEvent.Note
        assertEquals(listOf(c, f), changedFirst.pitches.map { it.written })
        assertEquals(changedFirst.pitches, changedSecond.pitches)
        assertTrue(changedFirst.tiedToNext)
        assertTrue(changedSecond.tiedFromPrevious)
        history.undo()
        assertEquals(first, events(history.current, 1, 2).single())
        assertEquals(second, events(history.current, 2, 2).single())
        ScoreValidator.requireValid(history.current)
    }

    @Test fun deletingPitchInsideCrossBarChordKeepsOtherTiedPitch() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1L)
        score = AppendToVoice(1, listOf(c, e), Fraction.of(6), 2L).apply(score)
        val secondId = events(score, 2).single().id
        score = EraseSinglePitch(secondId, 0, 3L).apply(score)
        val first = events(score, 1).single() as ScoreEvent.Note
        val second = events(score, 2).single() as ScoreEvent.Note
        assertEquals(listOf(e), first.pitches.map { it.written })
        assertEquals(first.pitches, second.pitches)
        assertTrue(first.tiedToNext && second.tiedFromPrevious)
        ScoreValidator.requireValid(score)
    }

    @Test fun deletingLastHeadInTieLeavesRestsAndPreservesNeighborVoice() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1L)
        score = AppendToVoice(1, listOf(c), Fraction.of(6), 2L).apply(score)
        score = AppendToVoice(2, listOf(e), Fraction.ONE, 3L).apply(score)
        val other = events(score, 1, 2).single()
        val fragmentId = events(score, 2).single().id
        score = EraseSinglePitch(fragmentId, 0, 4L).apply(score)
        assertTrue(events(score, 1).single() is ScoreEvent.Rest)
        assertTrue(events(score, 2).single() is ScoreEvent.Rest)
        assertEquals(other, events(score, 1, 2).single())
        ScoreValidator.requireValid(score)
    }

    @Test fun removeRestCreatesEditableGapWithoutMovingLaterNote() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1L)
        score = AppendToVoice(1, emptyList(), Fraction.ONE, 2L).apply(score)
        score = AppendToVoice(1, listOf(c), Fraction.ONE, 3L).apply(score)
        val rest = events(score).first()
        val later = events(score).last()
        val history = ScoreHistory(score)
        history.execute(RemoveRest(rest.id, 4L))
        assertEquals(listOf(later), events(history.current))
        assertEquals(Fraction.ONE, PositionEditing.gaps(history.current, 1).first().length)
        history.undo()
        assertEquals(listOf(rest, later), events(history.current))
        ScoreValidator.requireValid(history.current)
    }
}
