package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScorePartsTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val d = WrittenPitch(SpelledPitchClass(NoteStep.D), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)

    private fun events(s: ScoreDocument, staffId: String, m: Int = 1, v: Int = 1): List<ScoreEvent> =
        ScoreStaffTargets.staff(s, staffId).measures[m - 1].voices.first { it.number == v }.events

    @Test fun addPartPreservesAllOldMusicAndAlignsMeasures() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1L)
        score = AppendMusic(listOf(c), Fraction.of(11), 2L).apply(score)
        val first = score.parts.first()
        val initialMeasureCount = first.staves.first().measures.size
        score = AddPart("  Violín ", Clef.TREBLE, 3L).apply(score)
        assertEquals(2, score.parts.size)
        assertEquals(first, score.parts.first())
        assertEquals("Violín", score.parts.last().name)
        assertEquals(initialMeasureCount, score.parts.last().staves.first().measures.size)
        assertTrue(score.parts.last().staves.first().measures.all { it.voices.single().events.isEmpty() })
        ScoreValidator.requireValid(score)
    }

    @Test fun addStaffToExistingPartPreservesIdAndAllExistingEvents() {
        var score = ScoreFactory.empty(nowMs = 1L)
        score = AppendMusic(listOf(c), Fraction.ONE, 2L).apply(score)
        val oldStaff = score.parts.first().staves.first()
        score = AddStaff(score.parts.first().id, Clef.BASS, 3L).apply(score)
        assertEquals(2, score.parts.first().staves.size)
        assertEquals(oldStaff, score.parts.first().staves.first())
        assertEquals(Clef.BASS, score.parts.first().staves.last().clef)
        ScoreValidator.requireValid(score)
    }

    @Test fun staffSelectionKeepsRhythmAndEditsIndependentOfOtherStaffs() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1L)
        score = AddStaff(score.parts.first().id, Clef.BASS, 2L).apply(score)
        val right = score.parts.first().staves.first().id
        val left = score.parts.first().staves.last().id
        score = AppendToVoice(1, listOf(c), Fraction.of(5), 3L, staffId = right).apply(score)
        score = AppendToVoice(1, listOf(e), Fraction.of(3), 4L, staffId = left).apply(score)
        assertEquals(EntryCursor(2, Fraction.ZERO), ScoreEditing.nextCursor(score, 1, right))
        assertEquals(EntryCursor(1, Fraction.of(3)), ScoreEditing.nextCursor(score, 1, left))
        assertEquals(c, (events(score, right).single() as ScoreEvent.Note).pitches.single().written)
        assertEquals(e, (events(score, left).single() as ScoreEvent.Note).pitches.single().written)
        assertEquals(2, ScorePlayback.plan(score).notes.size)
        ScoreValidator.requireValid(score)
    }

    @Test fun editingSecondPartFromEventIdNeverTouchesFirstPart() {
        var score = ScoreFactory.empty(nowMs = 1L)
        val firstStaff = score.parts.first().staves.first().id
        score = AppendToVoice(1, listOf(c), Fraction.ONE, 2L, staffId = firstStaff).apply(score)
        score = AddPart("Fláuta", Clef.TREBLE, 3L).apply(score)
        val secondStaff = score.parts.last().staves.first().id
        score = AppendToVoice(1, listOf(e), Fraction.ONE, 4L, staffId = secondStaff).apply(score)
        val originalFirst = events(score, firstStaff)
        val targetId = events(score, secondStaff).single().id
        score = ChangeSinglePitch(targetId, 0, d, 5L).apply(score)
        score = ChangeEventDuration(targetId, Fraction.of(3, 2), 6L).apply(score)
        assertEquals(Fraction.of(3, 2), events(score, secondStaff).single().duration)
        score = EraseSinglePitch(targetId, 0, 7L).apply(score)
        assertTrue(events(score, secondStaff).single() is ScoreEvent.Rest)
        score = RemoveRest(targetId, 8L).apply(score)
        assertTrue(events(score, secondStaff).isEmpty())
        assertEquals(originalFirst, events(score, firstStaff))
        ScoreValidator.requireValid(score)
    }

    @Test fun twoVoicesAndExplicitGapInSecondaryStaff() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1L)
        score = AddPart("Piano grave", Clef.BASS, 2L).apply(score)
        val second = score.parts.last().staves.first().id
        score = EnableSecondVoice(3L, staffId = second).apply(score)
        score = InsertAtGap(1, Fraction.ONE, listOf(c), Fraction.ONE, 4L,
            voiceNumber = 2, staffId = second).apply(score)
        assertEquals(EntryGap(1, Fraction.ZERO, Fraction.ONE, 2, second),
            PositionEditing.gaps(score, 1, 2, second).first())
        assertTrue(runCatching { InsertAtGap(1, Fraction.ONE, listOf(d), Fraction.ONE, 5L,
            voiceNumber = 2, staffId = second).apply(score) }.isFailure)
        assertEquals(1, events(score, second, 1, 2).size)
        ScoreValidator.requireValid(score)
    }

    @Test fun linkedChordChangesAcrossBarInSecondPartAndKeepsPrimary() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1L)
        score = AppendMusic(listOf(c), Fraction.ONE, 2L).apply(score)
        val first = score.parts.first().staves.first()
        score = AddPart("Oboe", Clef.TREBLE, 3L).apply(score)
        val other = score.parts.last().staves.first().id
        score = AppendToVoice(1, listOf(c, e), Fraction.of(6), 4L, staffId = other).apply(score)
        val id = events(score, other, 2).single().id
        score = ChangeSinglePitch(id, 1, d, 5L).apply(score)
        assertEquals(listOf(c,d), (events(score, other, 1).single() as ScoreEvent.Note).pitches.map { it.written })
        assertEquals(listOf(c,d), (events(score, other, 2).single() as ScoreEvent.Note).pitches.map { it.written })
        score = EraseMusic(id, 6L).apply(score)
        assertTrue(events(score, other, 1).single() is ScoreEvent.Rest)
        assertTrue(events(score, other, 2).single() is ScoreEvent.Rest)
        assertEquals(first, score.parts.first().staves.first())
        ScoreValidator.requireValid(score)
    }

    @Test fun partRenamingAndChangingClefAreUndoableAndDoNotTransposeMusic() {
        var score = ScoreFactory.empty(nowMs = 1L)
        val original = AppendMusic(listOf(c), Fraction.ONE, 2L).apply(score)
        val staffId = original.parts.first().staves.first().id
        val partId = original.parts.first().id
        val history = ScoreHistory(original)
        history.execute(ChangeStaffClef(staffId, Clef.BASS, 3L))
        history.execute(RenamePart(partId, "  Piano ", 4L))
        assertEquals("Piano", history.current.parts.first().name)
        assertEquals(Clef.BASS, ScoreStaffTargets.staff(history.current, staffId).clef)
        assertEquals(60, (events(history.current, staffId).single() as ScoreEvent.Note).pitches.single().concert.midi)
        history.undo(); history.undo()
        assertEquals(original, history.current)
        history.redo(); history.redo()
        assertEquals("Piano", history.current.parts.first().name)
    }

    @Test fun removeOnlyEmptyStaffOrPartAndKeepScoreValid() {
        var score = ScoreFactory.empty(nowMs = 1L)
        score = AddStaff(score.parts.first().id, Clef.BASS, 2L).apply(score)
        val lastStaffId = score.parts.first().staves.last().id
        score = RemoveEmptyStaff(lastStaffId, 3L).apply(score)
        assertEquals(1, score.parts.first().staves.size)
        score = AddPart("Nueva", Clef.TREBLE, 4L).apply(score)
        val newPartId = score.parts.last().id
        score = RemoveEmptyPart(newPartId, 5L).apply(score)
        assertEquals(1, score.parts.size)
        assertTrue(runCatching { RemoveEmptyPart(score.parts.first().id, 6L).apply(score) }.isFailure)
        ScoreValidator.requireValid(score)
    }

    @Test fun refusingToRemoveMusicLeavesHistoryAtomic() {
        var score = ScoreFactory.empty(nowMs = 1L)
        score = AddPart("Clarinete", Clef.TREBLE, 2L).apply(score)
        val staff = score.parts.last().staves.first().id
        score = AppendToVoice(1, listOf(c), Fraction.ONE, 3L, staffId = staff).apply(score)
        val history = ScoreHistory(score)
        assertTrue(runCatching { history.execute(RemoveEmptyPart(score.parts.last().id, 4L)) }.isFailure)
        assertTrue(runCatching { history.execute(RemoveEmptyStaff(staff, 4L)) }.isFailure)
        assertEquals(score, history.current)
        ScoreValidator.requireValid(score)
    }

    @Test fun independentPlaybackPartsAtTheSameTime() {
        var score = ScoreFactory.empty(nowMs = 1L)
        val staffA = score.parts.first().staves.first().id
        score = AppendToVoice(1, listOf(c), Fraction.ONE, 2L, staffId = staffA).apply(score)
        score = AddPart("Flauta", Clef.TREBLE, 3L).apply(score)
        val staffB = score.parts.last().staves.first().id
        score = AppendToVoice(1, listOf(e), Fraction.ONE, 4L, staffId = staffB).apply(score)
        val plan = ScorePlayback.plan(score)
        assertEquals(listOf(0.0, 0.0), plan.notes.map { it.startSeconds })
        assertEquals(listOf(60,64), plan.notes.map { it.midi })
        val focus = ScorePlaybackFocus.at(score, plan, 0.1)
        assertEquals(setOf(events(score, staffA).single().id, events(score, staffB).single().id),
            focus.soundingEventIds)
        ScoreValidator.requireValid(score)
    }

    @Test fun assignOfflineTimbreIsUndoableAndNeverRetunesExistingNotes() {
        var score = ScoreFactory.empty(nowMs = 1L,
            instrument = InstrumentAssignment("Clarinete Si♭", 71, InstrumentTransposition(-2)))
        score = AppendMusic(listOf(c), Fraction.ONE, 2L).apply(score)
        val id = score.parts.first().id
        val note = score.parts.first().staves.first().measures.first().voices.first()
            .events.first() as ScoreEvent.Note
        val history = ScoreHistory(score)
        history.execute(SetPartTimbre(id, "Flauta", 73, 3L))
        assertEquals(73, history.current.parts.first().instrument!!.gmProgramZeroBased)
        assertEquals(-2, history.current.parts.first().instrument!!.transposition.soundingMinusWritten)
        val after = history.current.parts.first().staves.first().measures.first().voices.first()
            .events.first() as ScoreEvent.Note
        assertEquals(note.pitches, after.pitches)
        assertEquals(73, ScorePlayback.plan(history.current).notes.first().gmProgramZeroBased)
        history.execute(SetPartTimbre(id, null, null, 4L))
        assertEquals(null, history.current.parts.first().instrument!!.gmProgramZeroBased)
        assertEquals(-2, history.current.parts.first().instrument!!.transposition.soundingMinusWritten)
        history.undo()
        assertEquals(73, history.current.parts.first().instrument!!.gmProgramZeroBased)
        history.undo()
        assertEquals(score, history.current)
        history.redo()
        assertEquals("Flauta", history.current.parts.first().instrument!!.name)
        ScoreValidator.requireValid(history.current)
    }

    @Test fun changingTimbreAffectsPlaybackPcmButNotPartNotesAndUndoRestoresPiano() {
        var score = ScoreFactory.empty(nowMs = 1L)
        score = AppendMusic(listOf(c), Fraction.ONE, 2L).apply(score)
        val baseline = score
        val partId = score.parts.first().id
        val sourceEvents = score.parts.first().staves.first().measures.first().voices.first().events
        val pianoPlan = ScorePlayback.plan(score)
        val piano = ShortArray(4_096).also { ScorePcmSynth(pianoPlan).render(it) }
        val history = ScoreHistory(score)
        for (patch in InstrumentTimbres.selectablePresets) {
            history.execute(SetPartTimbre(partId, patch.displayName, patch.gmProgram, 3L))
            val changed = history.current
            val scheduled = ScorePlayback.plan(changed)
            assertEquals("Wrong program for ${patch.displayName}",
                patch.gmProgram, scheduled.notes.first().gmProgramZeroBased)
            assertEquals(sourceEvents, changed.parts.first().staves.first()
                .measures.first().voices.first().events)
            if (patch != TimbrePatch.PIANO) {
                val pcm = ShortArray(4_096).also { ScorePcmSynth(scheduled).render(it) }
                assertFalse("Timbre did not change PCM: ${patch.displayName}",
                    piano.contentEquals(pcm))
            }
        }
        repeat(InstrumentTimbres.selectablePresets.size) { history.undo() }
        assertEquals(baseline, history.current)
        val restored = ShortArray(4_096).also { ScorePcmSynth(ScorePlayback.plan(history.current)).render(it) }
        assertTrue(piano.contentEquals(restored))
    }

    @Test fun invalidTimbreChangeLeavesScoreUntouched() {
        val score = ScoreFactory.empty(nowMs = 1L)
        val history = ScoreHistory(score)
        val id = score.parts.first().id
        assertTrue(runCatching { history.execute(SetPartTimbre(id, "", 45, 2L)) }.isFailure)
        assertTrue(runCatching { history.execute(SetPartTimbre(id, "Violin", 128, 2L)) }.isFailure)
        assertTrue(runCatching { history.execute(SetPartTimbre("missing", "Piano", 0, 2L)) }.isFailure)
        assertEquals(score, history.current)
    }

    @Test fun invalidStaffIdNeverRedirectsEditsToFirstPart() {
        val original = ScoreFactory.empty(nowMs = 1L)
        val history = ScoreHistory(original)
        assertTrue(runCatching { history.execute(AppendToVoice(1, listOf(c), Fraction.ONE,
            2L, staffId = "no-staff")) }.isFailure)
        assertEquals(original, history.current)
    }
    @Test fun editedSecondaryTransposingInstrumentKeepsWrittenAndConcertConsistent() {
        var score = AddPart("Clarinete", Clef.TREBLE, 2L)
            .apply(ScoreFactory.empty(nowMs = 1L))
        val clarinet = score.parts.last()
        val assignment = InstrumentAssignment("Clarinete Si♭", 71, InstrumentTransposition(-2))
        score = score.copy(parts = score.parts.dropLast(1) + clarinet.copy(instrument = assignment))
        val staffId = score.parts.last().staves.first().id
        score = AppendToVoice(1, listOf(c), Fraction.ONE, 3L, staffId = staffId).apply(score)
        val firstNote = events(score, staffId).single() as ScoreEvent.Note
        assertEquals(60, firstNote.pitches.single().written.chromaticMidi)
        assertEquals(58, firstNote.pitches.single().concert.midi)
        score = ChangeSinglePitch(firstNote.id, 0, d, 4L).apply(score)
        val edited = events(score, staffId).single() as ScoreEvent.Note
        assertEquals(62, edited.pitches.single().written.chromaticMidi)
        assertEquals(60, edited.pitches.single().concert.midi)
        score = InsertAtGap(1, Fraction.of(2), listOf(e), Fraction.ONE, 5L,
            staffId = staffId).apply(score)
        assertEquals(62, (events(score, staffId).last() as ScoreEvent.Note).pitches.single().concert.midi)
        ScoreValidator.requireValid(score)
    }
}
