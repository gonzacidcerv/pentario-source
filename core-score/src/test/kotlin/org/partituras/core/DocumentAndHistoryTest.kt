package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class DocumentAndHistoryTest {
    @Test fun newScoreIsRealEmptyDocumentWithOptionalInstrument() {
        val doc = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 100L)
        assertNull(doc.parts.single().instrument)
        assertEquals(1, doc.parts.single().staves.single().measures.size)
        assertEquals(0, doc.parts.single().staves.single().measures.single().voices.single().events.size)
        assertEquals(Meter(5, 4), doc.initialMeter)
        ScoreValidator.requireValid(doc)
    }

    @Test fun atomicRenameCanUndoAndRedoWithoutTouchingNotes() {
        val original = ScoreFactory.empty(title = "Uno", nowMs = 100L)
        val staff = original.parts.single().staves.single()
        val event = ScoreEvent.Note(
            id = "note-1", at = Fraction.ZERO, duration = Fraction.ONE,
            pitches = listOf(NotatedPitch.fromWritten(
                WrittenPitch(SpelledPitchClass(NoteStep.C), 4), InstrumentTransposition()
            ))
        )
        val withNote = original.copy(parts = listOf(original.parts.single().copy(staves = listOf(
            staff.copy(measures = listOf(staff.measures.single().copy(voices = listOf(
                staff.measures.single().voices.single().copy(events = listOf(event))
            ))))
        ))))
        val history = ScoreHistory(withNote)
        history.execute(RenameScore("Dos", 200L))
        assertEquals("Dos", history.current.title)
        assertEquals(event, history.current.parts.single().staves.single().measures.single().voices.single().events.single())
        history.undo()
        assertEquals(withNote, history.current)
        history.redo()
        assertEquals("Dos", history.current.title)
        assertEquals(event, history.current.parts.single().staves.single().measures.single().voices.single().events.single())
    }

    @Test fun rejectOverlappingEventsInsteadOfDiscardingAnything() {
        val doc = ScoreFactory.empty(nowMs = 100L)
        val staff = doc.parts.single().staves.single()
        val voice = staff.measures.single().voices.single()
        val events = listOf(
            ScoreEvent.Rest("rest-1", Fraction.ZERO, Fraction.of(3)),
            ScoreEvent.Rest("rest-2", Fraction.of(2), Fraction.ONE)
        )
        val broken = doc.copy(parts = listOf(doc.parts.single().copy(staves = listOf(
            staff.copy(measures = listOf(staff.measures.single().copy(voices = listOf(voice.copy(events = events)))))
        ))))
        try {
            ScoreValidator.requireValid(broken)
            fail("Expected a validation failure")
        } catch (_: IllegalArgumentException) {
            // Correct: never truncate or overwrite silently.
        }
    }

    @Test fun transpositionContractUsesCorrectUnits() {
        assertEquals(6, TransposeRequest(TransposeDirection.UP, TransposeUnit.TONES, 3).signedSemitones)
        assertEquals(-12, TransposeRequest(TransposeDirection.DOWN, TransposeUnit.SEMITONES, 12).signedSemitones)
        assertEquals(-2, TransposeRequest(TransposeDirection.DOWN, TransposeUnit.TONES, 1).signedSemitones)
    }
}
