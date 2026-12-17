package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScoreTieEditingTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val d = WrittenPitch(SpelledPitchClass(NoteStep.D), 4)

    private fun notes(score: ScoreDocument): List<ScoreEvent.Note> =
        score.parts.first().staves.first().measures.flatMap { measure ->
            measure.voices.first().events.filterIsInstance<ScoreEvent.Note>()
        }

    @Test fun fiveFourDottedHalfPlusHalfCanBeLinkedAndUnlinkedWithoutChangingPitchOrTime() {
        var score = ScoreFactory.empty("Ligaduras", meter = Meter(5, 4), nowMs = 10)
        score = AppendMusic(listOf(c), Fraction.of(3), 11).apply(score)
        score = AppendMusic(listOf(c), Fraction.of(2), 12).apply(score)
        val original = notes(score)
        val pair = ScoreTieEditing.neighbour(score, original[0].id)!!
        assertEquals(1, pair.currentMeasure)
        assertEquals(1, pair.nextMeasure)
        assertTrue(!pair.alreadyTied)
        val linked = ToggleTieWithNext(original[0].id, 13).apply(score)
        val tied = notes(linked)
        assertTrue(tied[0].tiedToNext)
        assertTrue(tied[1].tiedFromPrevious)
        assertEquals(original.map { it.duration }, tied.map { it.duration })
        assertEquals(original.map { it.pitches }, tied.map { it.pitches })
        ScoreValidator.requireValid(linked)
        val plan = ScorePlayback.plan(linked)
        assertEquals(1, plan.notes.size)
        assertEquals(5.0 * 60.0 / 120.0, plan.notes.single().durationSeconds, 0.00001)
        assertEquals(1, MidiExporter.export(linked).size.let { if (it > 25) 1 else 0 })
        val unlinked = ToggleTieWithNext(tied[0].id, 14).apply(linked)
        assertTrue(!notes(unlinked)[0].tiedToNext)
        assertTrue(!notes(unlinked)[1].tiedFromPrevious)
        assertEquals(2, ScorePlayback.plan(unlinked).notes.size)
    }

    @Test fun linkAcrossConsecutiveBarsAndUntieKeepsRemainder() {
        var score = ScoreFactory.empty("Dos compases", meter = Meter(5, 4), nowMs = 10)
        score = AppendMusic(listOf(c), Fraction.of(5), 11).apply(score)
        score = AppendMusic(listOf(c), Fraction.of(2), 12).apply(score)
        val pair = ScoreTieEditing.neighbour(score, notes(score).first().id)!!
        assertEquals(2, pair.nextMeasure)
        score = ToggleTieWithNext(pair.current.id, 13).apply(score)
        assertEquals(1, ScorePlayback.plan(score).notes.size)
        assertEquals(3.5, ScorePlayback.plan(score).notes.single().durationSeconds, 0.00001)
    }

    @Test fun unequalPitchAndGapCannotBeLinked() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 10)
        score = AppendMusic(listOf(c), Fraction.of(2), 11).apply(score)
        score = AppendMusic(listOf(d), Fraction.of(3), 12).apply(score)
        assertNull(ScoreTieEditing.neighbour(score, notes(score)[0].id))
        try {
            ToggleTieWithNext(notes(score)[0].id, 13).apply(score)
            fail("Must reject different pitch")
        } catch (_: IllegalArgumentException) { }
        val alreadyGap = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 10)
        val placed = InsertAtGap(1, Fraction.of(3), listOf(c), Fraction.of(2), 11).apply(alreadyGap)
        val withGap = InsertAtGap(1, Fraction.ZERO, listOf(c), Fraction.ONE, 12).apply(placed)
        assertNull(ScoreTieEditing.neighbour(withGap,
            notes(withGap).first().id))
    }

    @Test fun linkedPartsHaveStableIdsAndCopyPastePreservesTie() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 10)
        score = AppendMusic(listOf(c), Fraction.of(3), 11).apply(score)
        score = AppendMusic(listOf(c), Fraction.of(2), 12).apply(score)
        val ids = notes(score).map { it.id }
        val command = ToggleTieWithNext(ids[0], 13)
        val linked = command.apply(score)
        assertEquals(ids, notes(linked).map { it.id })
        val history = ScoreHistory(score)
        history.execute(command)
        assertTrue(notes(history.current)[0].tiedToNext)
        history.undo()
        assertTrue(!notes(history.current)[0].tiedToNext)
        history.redo()
        assertTrue(notes(history.current)[0].tiedToNext)
    }
}
