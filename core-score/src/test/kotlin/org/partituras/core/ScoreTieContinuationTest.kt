package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

/** Regression coverage for the shortcut that writes and joins a continuation atomically. */
class ScoreTieContinuationTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)
    private fun notes(score: ScoreDocument, staffId: String? = null, voiceNumber: Int = 1): List<ScoreEvent.Note> =
        ScoreStaffTargets.staff(score, staffId).measures.flatMap { measure ->
            measure.voices.firstOrNull { it.number == voiceNumber }?.events.orEmpty()
                .filterIsInstance<ScoreEvent.Note>()
        }

    @Test fun oneTouchContinuationIsTiedAndUndoRedoAreSingleSteps() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1)
        score = AppendMusic(listOf(c), Fraction.of(3), 2).apply(score)
        val id = notes(score).single().id
        assertTrue(ScoreTieEditing.canAppendContinuation(score, id))
        val history = ScoreHistory(score)
        history.execute(AppendTiedContinuation(id, Fraction.of(2), 3))
        val tied = notes(history.current)
        assertEquals(2, tied.size)
        assertEquals(c, tied.last().pitches.single().written)
        assertEquals(Fraction.of(2), tied.last().duration)
        assertTrue(tied.first().tiedToNext && tied.last().tiedFromPrevious)
        assertEquals(1, ScorePlayback.plan(history.current).notes.size)
        assertEquals(5.0 * .5, ScorePlayback.plan(history.current).notes.single().durationSeconds, .00001)
        ScoreValidator.requireValid(history.current)
        history.undo()
        assertEquals(score, history.current)
        history.redo()
        assertEquals(tied, notes(history.current))
    }

    @Test fun crossingBarlineCreatesValidChainWithoutRepeatedAttacks() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1)
        score = AppendMusic(listOf(c), Fraction.of(4), 2).apply(score)
        val id = notes(score).single().id
        score = AppendTiedContinuation(id, Fraction.of(3), 3).apply(score)
        val tied = notes(score)
        assertEquals(3, tied.size)
        assertEquals(listOf(Fraction.of(4), Fraction.ONE, Fraction.of(2)), tied.map { it.duration })
        assertEquals(listOf(false, true, true), tied.map { it.tiedFromPrevious })
        assertEquals(listOf(true, true, false), tied.map { it.tiedToNext })
        assertEquals(2, score.parts.single().staves.single().measures.size)
        assertEquals(1, ScorePlayback.plan(score).notes.size)
        assertEquals(3.5, ScorePlayback.plan(score).notes.single().durationSeconds, .00001)
        ScoreValidator.requireValid(score)
    }

    @Test fun extendsAlreadyTiedChainAndCanContinueAgainFromLastFragment() {
        var score = ScoreFactory.empty(meter = Meter(4, 4), nowMs = 1)
        score = AppendMusic(listOf(c), Fraction.of(3), 2).apply(score)
        score = AppendTiedContinuation(notes(score).last().id, Fraction.of(2), 3).apply(score)
        val end = notes(score).last()
        assertTrue(end.tiedFromPrevious && !end.tiedToNext)
        assertTrue(!ScoreTieEditing.canAppendContinuation(score, notes(score).first().id))
        assertTrue(ScoreTieEditing.canAppendContinuation(score, end.id))
        score = AppendTiedContinuation(end.id, Fraction.ONE, 4).apply(score)
        assertEquals(4, notes(score).size)
        assertEquals(1, ScorePlayback.plan(score).notes.size)
        ScoreValidator.requireValid(score)
    }

    @Test fun rejectsMiddleOfPhraseAndDoesNotMutateHistory() {
        var score = ScoreFactory.empty(nowMs = 1)
        score = AppendMusic(listOf(c), Fraction.ONE, 2).apply(score)
        val firstId = notes(score).first().id
        score = AppendMusic(listOf(e), Fraction.ONE, 3).apply(score)
        assertTrue(!ScoreTieEditing.canAppendContinuation(score, firstId))
        val history = ScoreHistory(score)
        assertTrue(runCatching { history.execute(AppendTiedContinuation(firstId, Fraction.ONE, 4)) }.isFailure)
        assertEquals(score, history.current)
        assertTrue(!history.canUndo)
        assertTrue(!ScoreTieEditing.canAppendContinuation(score, "non-existent-id"))
    }

    @Test fun transposedChordInSecondVoiceOfSecondPartPreservesAllOtherStaves() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1)
        score = AppendMusic(listOf(c), Fraction.ONE, 2).apply(score)
        val initialStaff = score.parts.first().staves.first()
        score = AddPart("Clarinete", Clef.TREBLE, 3).apply(score)
        val otherPart = score.parts.last()
        val otherStaffId = otherPart.staves.first().id
        score = SetPartTimbre(otherPart.id, "Clarinete", 71, 4).apply(score)
        // Assign the transposition independently; SetPartTimbre only changes sound.
        score = score.copy(parts = score.parts.map { part ->
            if (part.id == otherPart.id) part.copy(instrument = InstrumentAssignment("Clarinete", 71,
                InstrumentTransposition(-2))) else part
        })
        score = EnableSecondVoice(5, staffId = otherStaffId).apply(score)
        score = AppendToVoice(2, listOf(c, e), Fraction.of(4), 6, staffId = otherStaffId).apply(score)
        val id = notes(score, otherStaffId, 2).single().id
        score = AppendTiedContinuation(id, Fraction.of(3), 7).apply(score)
        val after = notes(score, otherStaffId, 2)
        assertEquals(3, after.size)
        assertEquals(listOf(c, e), after.last().pitches.map { it.written })
        assertEquals(listOf(58, 62), after.last().pitches.map { it.concert.midi })
        assertEquals(initialStaff, score.parts.first().staves.first())
        assertTrue(after[0].tiedToNext && after[1].tiedToNext && after[2].tiedFromPrevious)
        ScoreValidator.requireValid(score)
    }

    @Test fun cannotAttachContinuationToRestOrAlreadyTiedHead() {
        var score = ScoreFactory.empty(nowMs = 1)
        score = AppendMusic(emptyList(), Fraction.ONE, 2).apply(score)
        val restId = score.parts.first().staves.first().measures.first().voices.first().events.first().id
        assertTrue(!ScoreTieEditing.canAppendContinuation(score, restId))
        score = AppendMusic(listOf(c), Fraction.ONE, 3).apply(score)
        val id = notes(score).last().id
        score = AppendTiedContinuation(id, Fraction.ONE, 4).apply(score)
        assertTrue(!ScoreTieEditing.canAppendContinuation(score, id))
    }
}
