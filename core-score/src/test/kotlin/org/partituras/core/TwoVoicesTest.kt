package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class TwoVoicesTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val d = WrittenPitch(SpelledPitchClass(NoteStep.D), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)

    private fun events(score: ScoreDocument, measure: Int, voiceNumber: Int): List<ScoreEvent> =
        score.parts.first().staves.first().measures[measure - 1].voices
            .first { it.number == voiceNumber }.events

    @Test fun secondVoiceIsUndoableAndDoesNotChangeFirstVoiceOrSchema() {
        val original = AppendMusic(listOf(c), Fraction.ONE, 11L)
            .apply(ScoreFactory.empty(meter = Meter(5, 4), nowMs = 10L))
        val originalVoice = original.parts.first().staves.first().measures.first().voices.first()
        val history = ScoreHistory(original)
        history.execute(EnableSecondVoice(12L))
        val firstMeasure = history.current.parts.first().staves.first().measures.first()
        assertEquals(2, firstMeasure.voices.size)
        assertEquals(originalVoice, firstMeasure.voices.first())
        assertEquals(2, firstMeasure.voices.last().number)
        assertTrue(firstMeasure.voices.last().events.isEmpty())
        assertEquals(1, history.current.schemaVersion)
        history.undo()
        assertEquals(original, history.current)
        history.redo()
        assertEquals(2, history.current.parts.first().staves.first().measures.first().voices.size)
        ScoreValidator.requireValid(history.current)
    }

    @Test fun independentVoicesPlayOnSameBeatsAndExportToSamePart() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), bpm = 120, nowMs = 10L)
        score = AppendToVoice(1, listOf(c), Fraction.of(5), 11L).apply(score)
        score = AppendToVoice(2, listOf(e), Fraction.of(2), 12L).apply(score)
        score = AppendToVoice(2, listOf(d), Fraction.of(3), 13L).apply(score)
        assertEquals(listOf(Fraction.ZERO), events(score, 1, 1).map { it.at })
        assertEquals(listOf(Fraction.ZERO, Fraction.of(2)), events(score, 1, 2).map { it.at })
        assertEquals(EntryCursor(2, Fraction.ZERO), ScoreEditing.nextCursor(score, 1))
        assertEquals(EntryCursor(2, Fraction.ZERO), ScoreEditing.nextCursor(score, 2))
        val notes = ScorePlayback.plan(score).notes
        assertEquals(listOf(0.0, 0.0, 1.0), notes.map { it.startSeconds })
        assertEquals(listOf(60, 64, 62), notes.map { it.midi })
        val midi = MidiExporter.export(score)
        assertEquals("MThd", midi.copyOfRange(0, 4).toString(Charsets.US_ASCII))
        assertEquals(2, ((midi[10].toInt() and 0xff) shl 8) or (midi[11].toInt() and 0xff))
        ScoreValidator.requireValid(score)
    }

    @Test fun longerSecondVoiceCreatesMeasureButFirstVoiceKeepsItsOwnCursor() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 10L)
        score = AppendToVoice(1, listOf(c), Fraction.of(2), 11L).apply(score)
        val firstId = events(score, 1, 1).single().id
        score = AppendToVoice(2, listOf(e), Fraction.of(7), 12L).apply(score)
        assertEquals(2, score.parts.first().staves.first().measures.size)
        assertEquals(EntryCursor(1, Fraction.of(2)), ScoreEditing.nextCursor(score, 1))
        assertEquals(EntryCursor(2, Fraction.of(2)), ScoreEditing.nextCursor(score, 2))
        score = AppendToVoice(1, listOf(d), Fraction.of(3), 13L).apply(score)
        assertEquals(EntryCursor(2, Fraction.ZERO), ScoreEditing.nextCursor(score, 1))
        assertEquals(firstId, events(score, 1, 1).first().id)
        assertEquals(2, events(score, 1, 1).size)
        assertEquals(emptyList<ScoreEvent>(), events(score, 2, 1))
        assertEquals(2, events(score, 1, 2).size + events(score, 2, 2).size)
        val tied = events(score, 1, 2).single() as ScoreEvent.Note
        assertTrue(tied.tiedToNext)
        assertTrue((events(score, 2, 2).single() as ScoreEvent.Note).tiedFromPrevious)
        ScoreValidator.requireValid(score)
    }

    @Test fun editingSecondVoiceDoesNotOverwriteFirstAndRespectsOverlap() {
        var score = ScoreFactory.empty(meter = Meter(4, 4), nowMs = 10L)
        score = AppendToVoice(1, listOf(c), Fraction.of(2), 11L).apply(score)
        score = EnableSecondVoice(12L).apply(score)
        assertEquals(EntryGap(1, Fraction.ZERO, Fraction.of(4), 2),
            PositionEditing.gaps(score, 1, 2).single())
        score = InsertAtGap(1, Fraction.ONE, listOf(e), Fraction.ONE, 13L,
            voiceNumber = 2).apply(score)
        assertEquals(listOf(Fraction.ZERO, Fraction.of(2)),
            PositionEditing.gaps(score, 1, 2).map { it.start })
        assertTrue(runCatching { InsertAtGap(1, Fraction.ONE, listOf(d), Fraction.ONE, 14L,
            voiceNumber = 2).apply(score) }.isFailure)
        val firstEvent = events(score, 1, 1).single()
        val secondId = events(score, 1, 2).single().id
        score = ReplaceMusic(secondId, listOf(d), 15L).apply(score)
        assertEquals(62, ((events(score, 1, 2).single()) as ScoreEvent.Note).pitches.single().concert.midi)
        score = EraseMusic(secondId, 16L).apply(score)
        assertTrue(events(score, 1, 2).single() is ScoreEvent.Rest)
        assertEquals(firstEvent, events(score, 1, 1).single())
        ScoreValidator.requireValid(score)
    }

    @Test fun deletingTiedNotesOnlyErasesTargetVoice() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 10L)
        score = AppendToVoice(1, listOf(c), Fraction.of(5), 11L).apply(score)
        score = AppendToVoice(2, listOf(d), Fraction.of(6), 12L).apply(score)
        val id = events(score, 2, 2).single().id
        score = EraseMusic(id, 13L).apply(score)
        assertTrue(events(score, 1, 2).single() is ScoreEvent.Rest)
        assertTrue(events(score, 2, 2).single() is ScoreEvent.Rest)
        assertTrue(events(score, 1, 1).single() is ScoreEvent.Note)
        ScoreValidator.requireValid(score)
    }

    @Test fun secondVoiceTonalAndRhythmicEditsKeepUndoHistory() {
        val original = ScoreFactory.empty(nowMs = 10L)
        val history = ScoreHistory(original)
        val sharpC = WrittenPitch(SpelledPitchClass(NoteStep.C, 1), 4)
        val flatD = WrittenPitch(SpelledPitchClass(NoteStep.D, -1), 4)
        history.execute(AppendToVoice(2, listOf(sharpC), Fraction.ONE, 11L))
        val eventId = events(history.current, 1, 2).single().id
        history.execute(ChangeEventDuration(eventId, Fraction.of(2), 12L))
        history.execute(RespellNote(eventId, 0, flatD, 13L))
        assertEquals(Fraction.of(2), events(history.current, 1, 2).single().duration)
        history.undo()
        history.undo()
        assertEquals(Fraction.ONE, events(history.current, 1, 2).single().duration)
        history.redo()
        assertEquals(Fraction.of(2), events(history.current, 1, 2).single().duration)
    }
}
