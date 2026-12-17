package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScoreRangeSelectionTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)

    private fun voice(score: ScoreDocument, measure: Int, number: Int = 1): List<ScoreEvent> =
        score.parts.first().staves.first().measures[measure - 1].voices.first { it.number == number }.events

    @Test fun reverseRangeSelectsAllIntermediateEventsWithGaps() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1)
        score = InsertAtGap(1, Fraction.ZERO, listOf(c), Fraction.ONE, 2).apply(score)
        score = InsertAtGap(1, Fraction.of(2), emptyList(), Fraction.ONE, 3).apply(score)
        score = InsertAtGap(1, Fraction.of(4), listOf(e), Fraction.ONE, 4).apply(score)
        val events = voice(score, 1)
        val ids = ScoreSelection.range(score, events.last().id, events.first().id)
        assertEquals(events.map { it.id }.toSet(), ids)
        assertEquals(3, ScoreSelection.copy(score, ids).events.size)
    }

    @Test fun rangeIncludingJustEndOfTieAutoIncludesBeginningAndMakesCopyable() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1)
        score = AppendMusic(listOf(c), Fraction.of(7), 2).apply(score)
        score = AppendMusic(listOf(e), Fraction.ONE, 3).apply(score)
        val middle = voice(score, 2).first().id
        val end = voice(score, 2).last().id
        val ids = ScoreSelection.range(score, middle, end)
        assertEquals(3, ids.size)
        val excerpt = ScoreSelection.copy(score, ids)
        assertEquals(2, excerpt.events.size) // complete tied note and following note
        assertEquals(Fraction.of(7), excerpt.events.first().duration)
    }

    @Test fun measureSelectionIncludesCompleteTieAcrossBoundary() {
        val score = AppendMusic(listOf(c), Fraction.of(7), 2).apply(
            ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1))
        val staffId = score.parts.first().staves.first().id
        val ids = ScoreSelection.measure(score, staffId, 1, 2)
        assertEquals(2, ids.size)
        assertEquals(1, ScoreSelection.copy(score, ids).events.size)
    }

    @Test fun rangeCannotCrossDifferentVoicesOrStaves() {
        var score = ScoreFactory.empty(nowMs = 1)
        val upper = score.parts.first().staves.first().id
        score = AppendMusic(listOf(c), Fraction.ONE, 2).apply(score)
        score = EnableSecondVoice(3).apply(score)
        score = AppendToVoice(2, listOf(e), Fraction.ONE, 4).apply(score)
        val a = voice(score, 1, 1).first().id
        val b = voice(score, 1, 2).first().id
        assertTrue(runCatching { ScoreSelection.range(score, a, b) }.isFailure)
        score = AddStaff(score.parts.first().id, Clef.BASS, 5).apply(score)
        val lower = score.parts.first().staves.last().id
        score = AppendToVoice(1, listOf(c), Fraction.ONE, 6, staffId = lower).apply(score)
        val cId = score.parts.first().staves.last().measures.first().voices.first().events.first().id
        assertTrue(runCatching { ScoreSelection.range(score, a, cId) }.isFailure)
        assertEquals(emptySet<String>(), ScoreSelection.measure(score, lower, 2, 1))
        assertTrue(upper != lower)
    }
}
