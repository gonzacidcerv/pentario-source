package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class Stage1AdvancedEditingTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val d = WrittenPitch(SpelledPitchClass(NoteStep.D), 4)
    private fun events(s: ScoreDocument) = s.parts.first().staves.first().measures.first().voices.first().events

    @Test fun durationEditsDoNotMoveLaterNotes() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 100L)
        score = AppendMusic(listOf(c), Fraction.ONE, 100L).apply(score)
        score = AppendMusic(listOf(d), Fraction.ONE, 100L).apply(score)
        val first = events(score)[0]
        val second = events(score)[1]
        val history = ScoreHistory(score)
        // Cannot expand into a note starting at beat 2.
        assertTrue(runCatching { history.execute(ChangeEventDuration(first.id, Fraction.of(2), 101L)) }.isFailure)
        assertEquals(score, history.current)
        history.execute(ChangeEventDuration(second.id, Fraction.of(3), 101L))
        assertEquals(Fraction.of(3), events(history.current)[1].duration)
        assertEquals(Fraction.ONE, events(history.current)[1].at)
        assertEquals(EntryCursor(1, Fraction.of(4)), ScoreEditing.nextCursor(history.current))
        history.undo()
        assertEquals(score, history.current)
        history.redo()
        assertEquals(Fraction.of(3), events(history.current)[1].duration)
    }

    @Test fun fillRestKeepsAbsolutePositionsAndRemainder() {
        var score = ScoreFactory.empty(nowMs = 100L)
        score = AppendMusic(emptyList(), Fraction.of(2), 101L).apply(score)
        score = AppendMusic(listOf(d), Fraction.ONE, 102L).apply(score)
        val rest = events(score)[0]
        val later = events(score)[1]
        score = FillRestWithNote(rest.id, listOf(c), Fraction.ONE, 103L).apply(score)
        val events = events(score)
        assertEquals(3, events.size)
        assertTrue(events[0] is ScoreEvent.Note)
        assertEquals(rest.id, events[0].id)
        assertTrue(events[1] is ScoreEvent.Rest)
        assertEquals(Fraction.ONE, events[1].at)
        assertEquals(Fraction.ONE, events[1].duration)
        assertEquals(later, events[2])
        ScoreValidator.requireValid(score)
        assertTrue(runCatching { FillRestWithNote(events[1].id, listOf(c), Fraction.of(2), 104L).apply(score) }.isFailure)
    }

    @Test fun enarmoniaPreservesConcertPitchAndIsUndoable() {
        val original = WrittenPitch(SpelledPitchClass(NoteStep.C, 1), 4)
        var score = AppendMusic(listOf(original), Fraction.ONE, 101L).apply(ScoreFactory.empty(nowMs = 100L))
        val event = events(score).single() as ScoreEvent.Note
        val alternative = Enharmonics.alternatives(original).first { it.pitchClass.step == NoteStep.D && it.pitchClass.alteration == -1 }
        val history = ScoreHistory(score)
        history.execute(RespellNote(event.id, 0, alternative, 102L))
        val rewritten = (events(history.current).single() as ScoreEvent.Note).pitches.single()
        assertEquals(alternative, rewritten.written)
        assertEquals(61, rewritten.concert.midi)
        assertTrue(runCatching { history.execute(RespellNote(event.id, 0, d, 103L)) }.isFailure)
        history.undo()
        assertEquals(original, (events(history.current).single() as ScoreEvent.Note).pitches.single().written)
    }

    @Test fun importedDuplicateKeepsMusicTitleButChangesAllIds() {
        val source = AppendMusic(listOf(c), Fraction.ONE, 101L).apply(ScoreFactory.empty("Original", nowMs = 100L))
        val imported = source.duplicate(nowMs = 200L, addCopySuffix = false)
        assertEquals("Original", imported.title)
        assertNotEquals(source.id, imported.id)
        assertEquals(ScorePlayback.plan(source).notes.map { it.midi }, ScorePlayback.plan(imported).notes.map { it.midi })
        assertNotEquals(events(source).first().id, events(imported).first().id)
    }
}
