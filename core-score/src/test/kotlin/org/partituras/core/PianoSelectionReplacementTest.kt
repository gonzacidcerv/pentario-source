package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

/** Same immutable editing command used when the piano replaces a selected note head. */
class PianoSelectionReplacementTest {
    private val bb = KeySignature(-2, Mode.MAJOR)
    private val a4 = WrittenPitch(SpelledPitchClass(NoteStep.A, 0), 4)
    private val c5 = WrittenPitch(SpelledPitchClass(NoteStep.C, 0), 5)

    @Test fun repeatedPianoKeysReplaceTheSameSelectedNoteWithoutAppendingNewMeasures() {
        var score = ScoreFactory.empty(meter = Meter(4, 4), key = bb, nowMs = 1L)
        score = AppendToVoice(1, listOf(a4), Fraction.ONE, 2L).apply(score)
        score = AppendToVoice(1, listOf(c5), Fraction.ONE, 3L).apply(score)
        val first = score.parts.first().staves.first().measures.first().voices.first().events.first() as ScoreEvent.Note
        val other = score.parts.first().staves.first().measures.first().voices.first().events.last()
        val history = ScoreHistory(score)
        val siBemol = ContextualSpelling.forMidi(70, bb)
        assertEquals("Si\u266d", siBemol.pitchClass.spanishName)
        history.execute(ChangeSinglePitch(first.id, 0, siBemol, 4L))
        val nextPitch = ContextualSpelling.forMidi(69, bb)
        history.execute(ChangeSinglePitch(first.id, 0, nextPitch, 5L))
        val after = history.current.parts.first().staves.first().measures
        assertEquals(1, after.size)
        val events = after.first().voices.first().events
        assertEquals(2, events.size)
        val changed = events.first() as ScoreEvent.Note
        assertEquals(first.id, changed.id)
        assertEquals(first.at, changed.at)
        assertEquals(first.duration, changed.duration)
        assertEquals(nextPitch, changed.pitches.single().written)
        assertEquals(other, events.last())
        history.undo()
        assertEquals(siBemol, (history.current.parts.first().staves.first().measures.first()
            .voices.first().events.first() as ScoreEvent.Note).pitches.single().written)
        history.undo()
        assertEquals(score, history.current)
        ScoreValidator.requireValid(history.current)
    }

    @Test fun pianoReplacingOneChordHeadPreservesOtherHeadsAndDynamic() {
        var score = ScoreFactory.empty(meter = Meter(4, 4), key = bb, nowMs = 1L)
        score = AppendToVoice(1, listOf(a4, c5), Fraction.of(2), 2L).apply(score)
        val first = score.parts.first().staves.first().measures.first().voices.first().events.first() as ScoreEvent.Note
        val written = ContextualSpelling.forMidi(70, bb)
        score = ChangeSinglePitch(first.id, 0, written, 3L).apply(score)
        val changed = score.parts.first().staves.first().measures.first().voices.first().events.first() as ScoreEvent.Note
        assertEquals(listOf(written, c5), changed.pitches.map { it.written })
        assertEquals(first.at, changed.at)
        assertEquals(first.duration, changed.duration)
        assertEquals(first.articulations, changed.articulations)
        assertEquals(first.dynamic, changed.dynamic)
        ScoreValidator.requireValid(score)
    }
}
