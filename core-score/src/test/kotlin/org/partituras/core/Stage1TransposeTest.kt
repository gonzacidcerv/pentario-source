package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class Stage1TransposeTest {
    private fun note(step: NoteStep, octave: Int = 4, alteration: Int = 0) =
        WrittenPitch(SpelledPitchClass(step, alteration), octave)
    private fun pitches(score: ScoreDocument) = score.parts.first().staves.first().measures
        .flatMap { it.voices.first().events.filterIsInstance<ScoreEvent.Note>() }
        .flatMap { it.pitches }
    private fun request(up: Boolean, amount: Int, preference: EnharmonicPreference = EnharmonicPreference.AUTOMATIC) =
        TransposeRequest(if (up) TransposeDirection.UP else TransposeDirection.DOWN,
            TransposeUnit.SEMITONES, amount, enharmonicPreference = preference)

    @Test fun t19CMajorPlusTwoBecomesDMajorAndCorrectSpelling() {
        val original = AppendMusic(listOf(note(NoteStep.C), note(NoteStep.D), note(NoteStep.E)),
            Fraction.ONE, 100L).apply(ScoreFactory.empty(nowMs = 100L))
        val shifted = ScoreTransposer.apply(original, request(true, 2), 101L)
        assertEquals("Re mayor", KeyCatalog.name(shifted.initialKey))
        assertEquals(2, shifted.initialKey.fifths)
        assertEquals(listOf("Re", "Mi", "Fa♯"), pitches(shifted).map { it.written.pitchClass.spanishName })
        assertEquals(listOf(62, 64, 66), pitches(shifted).map { it.concert.midi })
    }

    @Test fun t20SemitonePrefersDbButCanPickCSharp() {
        val original = AppendMusic(listOf(note(NoteStep.C)), Fraction.ONE, 100L)
            .apply(ScoreFactory.empty(nowMs = 100L))
        val flat = ScoreTransposer.apply(original, request(true, 1), 101L)
        val sharp = ScoreTransposer.apply(original,
            request(true, 1, EnharmonicPreference.SHARPS), 101L)
        assertEquals("Re♭ mayor", KeyCatalog.name(flat.initialKey))
        assertEquals("Do♯ mayor", KeyCatalog.name(sharp.initialKey))
        assertEquals(61, pitches(flat).single().concert.midi)
        assertEquals(pitches(flat).single().concert.midi, pitches(sharp).single().concert.midi)
        assertEquals("Re♭", pitches(flat).single().written.pitchClass.spanishName)
        assertEquals("Do♯", pitches(sharp).single().written.pitchClass.spanishName)
    }

    @Test fun t21AMinorDownTwoBecomesGMinor() {
        val original = AppendMusic(listOf(note(NoteStep.A)), Fraction.ONE, 100L)
            .apply(ScoreFactory.empty(key = KeySignature(0, Mode.MINOR), nowMs = 100L))
        val shifted = ScoreTransposer.apply(original, request(false, 2), 101L)
        assertEquals("Sol menor", KeyCatalog.name(shifted.initialKey))
        assertEquals(-2, shifted.initialKey.fifths)
        assertEquals("Sol", pitches(shifted).single().written.pitchClass.spanishName)
    }

    @Test fun t22ChangeOnlyKeyPreservesBothPitches() {
        val original = AppendMusic(listOf(note(NoteStep.C)), Fraction.ONE, 100L)
            .apply(ScoreFactory.empty(nowMs = 100L))
        val changed = ChangeKeyOnly(KeySignature(3, Mode.MAJOR), 101L).apply(original)
        assertEquals(pitches(original), pitches(changed))
        assertEquals(3, changed.initialKey.fifths)
        assertEquals(original.initialMeter, changed.initialMeter)
    }

    @Test fun t25OctavesHaveAtomicUndoRedo() {
        val original = AppendMusic(listOf(note(NoteStep.C)), Fraction.ONE, 100L)
            .apply(ScoreFactory.empty(nowMs = 100L))
        val history = ScoreHistory(original)
        history.execute(TransposeScore(request(true, 12), 101L))
        assertEquals(72, pitches(history.current).single().concert.midi)
        assertEquals(0, history.current.initialKey.fifths)
        history.undo()
        assertEquals(original, history.current)
        history.redo()
        assertEquals(72, pitches(history.current).single().concert.midi)
        history.execute(TransposeScore(request(false, 12), 102L))
        assertEquals(60, pitches(history.current).single().concert.midi)
    }

    @Test fun t26KeyChangesAlsoTranspose() {
        var original = ScoreFactory.empty(nowMs = 100L)
        original = AppendMusic(listOf(note(NoteStep.C)), Fraction.of(4), 100L).apply(original)
        original = AppendMusic(listOf(note(NoteStep.G)), Fraction.ONE, 100L).apply(original)
        original = original.copy(keyChanges = listOf(KeyChange(MusicalMoment(2), KeySignature(1, Mode.MAJOR))))
        val shifted = ScoreTransposer.apply(original, request(true, 2), 101L)
        assertEquals("Re mayor", KeyCatalog.name(shifted.initialKey))
        assertEquals("La mayor", KeyCatalog.name(shifted.keyChanges.single().key))
        assertEquals(listOf(62, 69), pitches(shifted).map { it.concert.midi })
    }

    @Test fun t27OutOfRangeRejectsWithoutMutation() {
        val original = AppendMusic(listOf(note(NoteStep.B, 8)), Fraction.ONE, 100L)
            .apply(ScoreFactory.empty(nowMs = 100L))
        val history = ScoreHistory(original)
        try {
            history.execute(TransposeScore(request(true, 12), 101L))
            fail("Expected range failure")
        } catch (_: IllegalArgumentException) { }
        assertEquals(original, history.current)
        assertEquals(false, history.canUndo)
    }

    @Test fun transposingBbClarinetMovesSoundExactlyOnce() {
        val bb = InstrumentAssignment("Clarinete Si♭", 71, InstrumentTransposition(-2))
        val original = AppendMusic(listOf(note(NoteStep.C)), Fraction.ONE, 100L)
            .apply(ScoreFactory.empty(instrument = bb, nowMs = 100L))
        val shifted = ScoreTransposer.apply(original, request(true, 2), 101L)
        assertEquals(58, pitches(original).single().concert.midi)
        assertEquals(60, pitches(shifted).single().concert.midi)
        assertEquals(62, pitches(shifted).single().written.chromaticMidi)
    }
}
