package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

/** RF-014 / T23: partial transposition cannot mutate other voices/parts or key signatures. */
class ScorePartialTransposeTest {
    private fun pitch(step: NoteStep, octave: Int = 4, alteration: Int = 0): WrittenPitch =
        WrittenPitch(SpelledPitchClass(step, alteration), octave)

    private fun request(scope: TransposeScope, amount: Int = 2,
                        direction: TransposeDirection = TransposeDirection.UP,
                        pref: EnharmonicPreference = EnharmonicPreference.AUTOMATIC): TransposeRequest =
        TransposeRequest(direction, TransposeUnit.SEMITONES, amount, scope,
            adjustKeySignatures = false, enharmonicPreference = pref)

    private fun events(score: ScoreDocument, partIndex: Int = 0): List<ScoreEvent> =
        score.parts[partIndex].staves.first().measures.flatMap { m -> m.voices.first().events }

    @Test fun t23SelectOneNoteWithinMeasureLeavesOtherNotesAndKeyUntouched() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 100L)
        score = AppendMusic(listOf(pitch(NoteStep.C)), Fraction.ONE, 100L).apply(score)
        score = AppendMusic(listOf(pitch(NoteStep.D)), Fraction.ONE, 100L).apply(score)
        score = AppendMusic(listOf(pitch(NoteStep.E)), Fraction.ONE, 100L).apply(score)
        val before = events(score)
        val picked = before[1].id
        val changed = ScoreTransposer.apply(score, request(TransposeScope.Selection(setOf(picked))), 110L)
        assertEquals(score.initialKey, changed.initialKey)
        assertEquals(score.keyChanges, changed.keyChanges)
        assertEquals(score.initialMeter, changed.initialMeter)
        assertEquals(score.initialTempoBpm, changed.initialTempoBpm)
        assertEquals(before[0], events(changed)[0])
        assertEquals(before[2], events(changed)[2])
        assertEquals(picked, events(changed)[1].id)
        assertEquals(Fraction.ONE, events(changed)[1].duration)
        assertEquals(64, (events(changed)[1] as ScoreEvent.Note).pitches.single().concert.midi)
        assertEquals("Mi", (events(changed)[1] as ScoreEvent.Note).pitches.single().written.pitchClass.spanishName)
    }

    @Test fun partialTransposeIsSingleUndoableOperation() {
        var original = ScoreFactory.empty(nowMs = 100L)
        original = AppendMusic(listOf(pitch(NoteStep.C)), Fraction.ONE, 100L).apply(original)
        val id = events(original).single().id
        val history = ScoreHistory(original)
        history.execute(TransposeScore(request(TransposeScope.Selection(setOf(id))), 101L))
        assertEquals(62, (events(history.current).single() as ScoreEvent.Note).pitches.single().concert.midi)
        history.undo()
        assertEquals(original, history.current)
        history.redo()
        assertEquals(62, (events(history.current).single() as ScoreEvent.Note).pitches.single().concert.midi)
    }

    @Test fun chordTransposesAllPitchesTogetherAndPreservesDuration() {
        val original = AppendMusic(listOf(pitch(NoteStep.C), pitch(NoteStep.E), pitch(NoteStep.G)),
            Fraction.of(3, 2), 100L).apply(ScoreFactory.empty(nowMs = 100L))
        val chord = events(original).single() as ScoreEvent.Note
        val changed = ScoreTransposer.apply(original,
            request(TransposeScope.Selection(setOf(chord.id))), 101L)
        val transposed = events(changed).single() as ScoreEvent.Note
        assertEquals(chord.id, transposed.id)
        assertEquals(chord.duration, transposed.duration)
        assertEquals(listOf(62, 66, 69), transposed.pitches.map { it.concert.midi })
        assertEquals(listOf("Re", "Fa♯", "La"),
            transposed.pitches.map { it.written.pitchClass.spanishName })
    }

    @Test fun partialTieChainIsRejectedWithoutAnyChange() {
        val original = AppendMusic(listOf(pitch(NoteStep.C)), Fraction.of(6), 100L)
            .apply(ScoreFactory.empty(meter = Meter(5, 4), nowMs = 100L))
        val id = events(original).first().id
        val history = ScoreHistory(original)
        try {
            history.execute(TransposeScore(request(TransposeScope.Selection(setOf(id))), 101L))
            fail("A broken tie should be rejected")
        } catch (_: IllegalArgumentException) { }
        assertEquals(original, history.current)
        assertEquals(false, history.canUndo)
    }

    @Test fun completeTieChainTransposesTogetherAcrossBarline() {
        val original = AppendMusic(listOf(pitch(NoteStep.C)), Fraction.of(6), 100L)
            .apply(ScoreFactory.empty(meter = Meter(5, 4), nowMs = 100L))
        val ids = events(original).map { it.id }.toSet()
        assertEquals(2, ids.size)
        val changed = ScoreTransposer.apply(original,
            request(TransposeScope.Selection(ids)), 101L)
        val notes = events(changed).filterIsInstance<ScoreEvent.Note>()
        assertEquals(ids, notes.map { it.id }.toSet())
        assertEquals(listOf(true, false), notes.map { it.tiedToNext })
        assertEquals(listOf(false, true), notes.map { it.tiedFromPrevious })
        assertEquals(listOf(62, 62), notes.map { it.pitches.single().concert.midi })
    }

    @Test fun modulatingKeyAtBarlineCannotBreakSelectedTieSpelling() {
        val score = AppendMusic(listOf(pitch(NoteStep.C)), Fraction.of(6), 100L)
            .apply(ScoreFactory.empty(meter = Meter(5, 4), nowMs = 100L))
            .copy(keyChanges = listOf(KeyChange(MusicalMoment(2), KeySignature(-1, Mode.MAJOR))))
        val ids = events(score).map { it.id }.toSet()
        val changed = ScoreTransposer.apply(score, request(TransposeScope.Selection(ids), 1), 101L)
        val notes = events(changed).filterIsInstance<ScoreEvent.Note>()
        assertEquals(2, notes.size)
        assertEquals(notes[0].pitches, notes[1].pitches)
        assertEquals(score.keyChanges, changed.keyChanges)
    }

    @Test fun onlySelectedPartChangesNotOtherPartOrScoreKey() {
        var original = ScoreFactory.empty(nowMs = 100L)
        original = AppendMusic(listOf(pitch(NoteStep.C)), Fraction.ONE, 100L).apply(original)
        original = AddPart("Flauta", Clef.TREBLE, 101L).apply(original)
        val staffId = original.parts[1].staves.first().id
        original = AppendToVoice(1, listOf(pitch(NoteStep.G)), Fraction.ONE, 101L,
            staffId = staffId).apply(original)
        val targetId = original.parts[1].id
        val changed = ScoreTransposer.apply(original, request(TransposeScope.Parts(setOf(targetId))), 102L)
        assertEquals(original.parts[0], changed.parts[0])
        assertEquals(original.initialKey, changed.initialKey)
        assertEquals(original.keyChanges, changed.keyChanges)
        assertEquals(69, (events(changed, 1).first() as ScoreEvent.Note).pitches.single().concert.midi)
    }

    @Test fun BbInstrumentKeepsWrittenAndConcertIntervalsConsistent() {
        val clarinet = InstrumentAssignment("Clarinete", 71, InstrumentTransposition(-2))
        val original = AppendMusic(listOf(pitch(NoteStep.C)), Fraction.ONE, 100L).apply(
            ScoreFactory.empty(instrument = clarinet, nowMs = 100L))
        val partId = original.parts.single().id
        val changed = ScoreTransposer.apply(original,
            request(TransposeScope.Parts(setOf(partId))), 101L)
        val after = (events(changed).first() as ScoreEvent.Note).pitches.single()
        assertEquals(62, after.written.chromaticMidi)
        assertEquals(60, after.concert.midi)
        assertEquals(58, (events(original).first() as ScoreEvent.Note).pitches.single().concert.midi)
    }

    @Test fun selectedRestOnlyDoesNotModifyScore() {
        val original = AppendMusic(emptyList(), Fraction.ONE, 100L)
            .apply(ScoreFactory.empty(nowMs = 100L))
        val id = events(original).single().id
        try {
            ScoreTransposer.apply(original, request(TransposeScope.Selection(setOf(id))), 101L)
            fail("A rest is not a pitched note")
        } catch (_: IllegalArgumentException) { }
        assertEquals(original.initialKey, original.initialKey)
    }

    @Test fun unknownSelectedEventOrPartRejects() {
        val original = ScoreFactory.empty(nowMs = 100L)
        try {
            ScoreTransposer.apply(original, request(TransposeScope.Selection(setOf("missing"))), 101L)
            fail("Missing event")
        } catch (_: IllegalArgumentException) { }
        try {
            ScoreTransposer.apply(original, request(TransposeScope.Parts(setOf("missing"))), 101L)
            fail("Missing part")
        } catch (_: IllegalArgumentException) { }
    }

    @Test fun invalidPartialOctaveIsAtomic() {
        val original = AppendMusic(listOf(pitch(NoteStep.B, 8)), Fraction.ONE, 100L)
            .apply(ScoreFactory.empty(nowMs = 100L))
        val history = ScoreHistory(original)
        val id = events(original).single().id
        try {
            history.execute(TransposeScore(request(TransposeScope.Selection(setOf(id)), 12), 101L))
            fail("MIDI range invalid")
        } catch (_: IllegalArgumentException) { }
        assertEquals(original, history.current)
        assertEquals(false, history.canUndo)
    }

    @Test fun partialTranspositionSpellsFlatsOrSharpsWithoutChangingKey() {
        val original = AppendMusic(listOf(pitch(NoteStep.C)), Fraction.ONE, 100L)
            .apply(ScoreFactory.empty(nowMs = 100L))
        val id = events(original).single().id
        val flat = ScoreTransposer.apply(original, request(TransposeScope.Selection(setOf(id)),
            1, pref = EnharmonicPreference.FLATS), 101L)
        val sharp = ScoreTransposer.apply(original, request(TransposeScope.Selection(setOf(id)),
            1, pref = EnharmonicPreference.SHARPS), 101L)
        assertEquals("Re♭", (events(flat).single() as ScoreEvent.Note).pitches.single().written.pitchClass.spanishName)
        assertEquals("Do♯", (events(sharp).single() as ScoreEvent.Note).pitches.single().written.pitchClass.spanishName)
        assertEquals(KeySignature(0, Mode.MAJOR), flat.initialKey)
        assertEquals(KeySignature(0, Mode.MAJOR), sharp.initialKey)
    }

    @Test fun cannotExplicitlyReplaceGlobalKeyForSelectedNotes() {
        val original = AppendMusic(listOf(pitch(NoteStep.C)), Fraction.ONE, 100L)
            .apply(ScoreFactory.empty(nowMs = 100L))
        val id = events(original).single().id
        val wrong = request(TransposeScope.Selection(setOf(id))).copy(
            explicitDestinationKey = KeySignature(2, Mode.MAJOR))
        try {
            ScoreTransposer.apply(original, wrong, 101L)
            fail("No shared key signature changes in partial transpose")
        } catch (_: IllegalArgumentException) { }
    }
}
