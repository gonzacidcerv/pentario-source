package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScoreClipboardTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)
    private val g = WrittenPitch(SpelledPitchClass(NoteStep.G), 4)
    private fun staff(s: ScoreDocument) = s.parts.first().staves.first().id
    private fun events(s: ScoreDocument, measure: Int, voice: Int = 1, staffId: String = staff(s)) =
        ScoreStaffTargets.staff(s, staffId).measures[measure - 1].voices.first { it.number == voice }.events

    @Test fun copyNotesAndChordKeepsGapsAndDoesNotMutateSource() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1)
        score = InsertAtGap(1, Fraction.ZERO, listOf(c, e), Fraction.ONE, 2).apply(score)
        score = InsertAtGap(1, Fraction.of(3), listOf(g), Fraction.of(1, 2), 3).apply(score)
        val ids = events(score, 1).map { it.id }.toSet()
        val snapshot = score
        val excerpt = ScoreSelection.copy(score, ids)
        assertEquals(2, excerpt.events.size)
        assertEquals(Fraction.of(7, 2), excerpt.length)
        assertEquals(Fraction.ZERO, excerpt.events.first().relativeAt)
        assertEquals(Fraction.of(3), excerpt.events.last().relativeAt)
        assertEquals(listOf(c, e), excerpt.events.first().writtenPitches)
        assertEquals(snapshot, score)
    }

    @Test fun pasteAtGapPreservesTimingAndCreatesNewEventIds() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1)
        score = InsertAtGap(1, Fraction.ZERO, listOf(c), Fraction.ONE, 2).apply(score)
        val id = events(score, 1).single().id
        val excerpt = ScoreSelection.copy(score, setOf(id))
        val pasted = PasteExcerpt(excerpt, 1, Fraction.of(3), 1, 3).apply(score)
        val result = events(pasted, 1)
        assertEquals(2, result.size)
        assertEquals(Fraction.of(3), result.last().at)
        assertNotEquals(id, result.last().id)
        assertEquals(id, result.first().id)
        assertEquals(listOf(c), (result.last() as ScoreEvent.Note).pitches.map { it.written })
        ScoreValidator.requireValid(pasted)
    }

    @Test fun pasteCollisionFailsWithoutChangingHistory() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1)
        score = AppendMusic(listOf(c), Fraction.of(3), 2).apply(score)
        val excerpt = ScoreSelection.copy(score, setOf(events(score, 1).single().id))
        val history = ScoreHistory(score)
        assertTrue(runCatching { history.execute(PasteExcerpt(excerpt, 1, Fraction.ONE, 1, 3)) }.isFailure)
        assertEquals(score, history.current)
        assertTrue(!history.canUndo)
    }

    @Test fun pasteAcrossBarSplitsAndTiesNoteAndCreatesNewMeasure() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1)
        score = AppendMusic(listOf(c, e), Fraction.of(3), 2).apply(score)
        val excerpt = ScoreSelection.copy(score, setOf(events(score, 1).single().id))
        val result = PasteExcerpt(excerpt, 1, Fraction.of(4), 1, 3).apply(score)
        val a = events(result, 1).last() as ScoreEvent.Note
        val b = events(result, 2).single() as ScoreEvent.Note
        assertEquals(Fraction.ONE, a.duration)
        assertEquals(Fraction.of(2), b.duration)
        assertTrue(a.tiedToNext && b.tiedFromPrevious)
        assertEquals(a.pitches, b.pitches)
        ScoreValidator.requireValid(result)
    }

    @Test fun selectTiedPhraseRequiresAllItsFragments() {
        val score = AppendMusic(listOf(c), Fraction.of(7), 2).apply(
            ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1))
        val a = events(score, 1).single().id
        val b = events(score, 2).single().id
        assertTrue(runCatching { ScoreSelection.copy(score, setOf(a)) }.isFailure)
        assertTrue(runCatching { ScoreSelection.copy(score, setOf(b)) }.isFailure)
        val excerpt = ScoreSelection.copy(score, setOf(a, b))
        assertEquals(1, excerpt.events.size)
        assertEquals(Fraction.of(7), excerpt.events.single().duration)
        assertTrue(!excerpt.events.single().tiedFromPrevious && !excerpt.events.single().tiedToNext)
    }

    @Test fun pasteCompleteTieIntoDifferentMeterStillHasContinuousChain() {
        var source = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1)
        source = AppendMusic(listOf(g), Fraction.of(7), 2).apply(source)
        val ids = (events(source, 1) + events(source, 2)).map { it.id }.toSet()
        val excerpt = ScoreSelection.copy(source, ids)
        val dest = ScoreFactory.empty(meter = Meter(3, 4), nowMs = 10)
        val result = PasteExcerpt(excerpt, 1, Fraction.ZERO, 1, 11).apply(dest)
        val notes = result.parts.first().staves.first().measures.flatMap { it.voices.first().events }
            .map { it as ScoreEvent.Note }
        assertEquals(3, notes.size)
        assertEquals(listOf(Fraction.of(3), Fraction.of(3), Fraction.ONE), notes.map { it.duration })
        assertTrue(notes.first().tiedToNext)
        assertTrue(notes[1].tiedFromPrevious && notes[1].tiedToNext)
        assertTrue(notes.last().tiedFromPrevious && !notes.last().tiedToNext)
        ScoreValidator.requireValid(result)
    }

    @Test fun pasteRestKeepsRestAndRhythmicSpace() {
        var source = ScoreFactory.empty(nowMs = 1)
        source = InsertAtGap(1, Fraction.ONE, emptyList(), Fraction.of(2), 2).apply(source)
        val excerpt = ScoreSelection.copy(source, setOf(events(source, 1).single().id))
        val dest = ScoreFactory.empty(nowMs = 4)
        val pasted = PasteExcerpt(excerpt, 1, Fraction.of(2), 1, 5).apply(dest)
        assertTrue(events(pasted, 1).single() is ScoreEvent.Rest)
        assertEquals(Fraction.of(2), events(pasted, 1).single().at)
        ScoreValidator.requireValid(pasted)
    }

    @Test fun pasteInSecondVoiceDoesNotModifyFirstVoice() {
        var score = ScoreFactory.empty(nowMs = 1)
        score = AppendMusic(listOf(c), Fraction.ONE, 2).apply(score)
        val originalFirst = events(score, 1)
        val excerpt = ScoreSelection.copy(score, setOf(originalFirst.single().id))
        val pasted = PasteExcerpt(excerpt, 1, Fraction.ONE, 2, 3).apply(score)
        assertEquals(originalFirst, events(pasted, 1))
        assertEquals(Fraction.ONE, events(pasted, 1, 2).single().at)
        ScoreValidator.requireValid(pasted)
    }

    @Test fun pasteOnOtherStaffUsesCorrectInstrumentTransposition() {
        var source = ScoreFactory.empty(nowMs = 1)
        source = AppendMusic(listOf(c), Fraction.ONE, 2).apply(source)
        val excerpt = ScoreSelection.copy(source, setOf(events(source, 1).single().id))
        val added = AddPart("Clarinete", Clef.TREBLE, 3).apply(source)
        val target = added.copy(parts = added.parts.dropLast(1) + added.parts.last().copy(
            instrument = InstrumentAssignment("Clarinete", 71, InstrumentTransposition(-2))
        ))
        val destId = target.parts.last().staves.first().id
        val pasted = PasteExcerpt(excerpt, 1, Fraction.ZERO, 1, 4, staffId = destId).apply(target)
        val pitch = (events(pasted, 1, staffId = destId).single() as ScoreEvent.Note).pitches.single()
        assertEquals(c, pitch.written)
        assertEquals(58, pitch.concert.midi)
        assertEquals(source.parts.first(), pasted.parts.first())
        ScoreValidator.requireValid(pasted)
    }

    @Test fun copyingBetweenDifferentVoicesOrStavesIsRejected() {
        var score = ScoreFactory.empty(nowMs = 1)
        score = AppendMusic(listOf(c), Fraction.ONE, 2).apply(score)
        val first = events(score, 1).single().id
        score = AppendToVoice(2, listOf(e), Fraction.ONE, 3).apply(score)
        assertTrue(runCatching { ScoreSelection.copy(score, setOf(first, events(score, 1, 2).single().id)) }.isFailure)
        score = AddStaff(score.parts.first().id, Clef.BASS, 4).apply(score)
        val secondStaff = score.parts.first().staves.last().id
        score = AppendToVoice(1, listOf(g), Fraction.ONE, 5, staffId = secondStaff).apply(score)
        assertTrue(runCatching {
            ScoreSelection.copy(score, setOf(first, events(score, 1, staffId = secondStaff).single().id))
        }.isFailure)
    }

    @Test fun eraseSelectedIsSingleUndoableActionAndDoesNotTouchOtherNotes() {
        var score = ScoreFactory.empty(nowMs = 1)
        score = InsertAtGap(1, Fraction.ZERO, listOf(c), Fraction.ONE, 2).apply(score)
        score = InsertAtGap(1, Fraction.ONE, listOf(e), Fraction.ONE, 3).apply(score)
        score = InsertAtGap(1, Fraction.of(2), listOf(g), Fraction.ONE, 4).apply(score)
        val ids = setOf(events(score, 1)[0].id, events(score, 1)[2].id)
        val history = ScoreHistory(score)
        history.execute(EraseSelectedEvents(ids, 5))
        assertEquals(listOf(true, false, true), events(history.current, 1).map { it is ScoreEvent.Rest })
        history.undo()
        assertEquals(score, history.current)
        history.redo()
        assertEquals(listOf(true, false, true), events(history.current, 1).map { it is ScoreEvent.Rest })
    }

    @Test fun deletingSelectedRestMakesFreeGapAndIsUndoable() {
        var score = ScoreFactory.empty(nowMs = 1)
        score = InsertAtGap(1, Fraction.ZERO, emptyList(), Fraction.ONE, 2).apply(score)
        val original = score
        val history = ScoreHistory(score)
        history.execute(EraseSelectedEvents(setOf(events(score, 1).single().id), 3))
        assertEquals(0, events(history.current, 1).size)
        history.undo()
        assertEquals(original, history.current)
    }

    @Test fun rejectsIncompleteTieDeletionAtomically() {
        val score = AppendMusic(listOf(c), Fraction.of(6), 2).apply(
            ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1))
        val history = ScoreHistory(score)
        assertTrue(runCatching {
            history.execute(EraseSelectedEvents(setOf(events(score, 1).single().id), 3))
        }.isFailure)
        assertEquals(score, history.current)
    }

    @Test fun timelineUsesRealMeterChangesForDestinations() {
        val base = ScoreFactory.empty(meter = Meter(4, 4), nowMs = 1)
        val score = base.copy(meterChanges = listOf(MeterChange(MusicalMoment(2), Meter(5, 4))))
        assertEquals(Fraction.of(4), ScoreTimeline.absoluteAt(score, 2, Fraction.ZERO))
        assertEquals(Fraction.of(9), ScoreTimeline.absoluteAt(score, 3, Fraction.ZERO))
        assertEquals(MusicalMoment(2, Fraction.of(4)), ScoreTimeline.momentAt(score, Fraction.of(8)))
        assertEquals(MusicalMoment(3), ScoreTimeline.momentAt(score, Fraction.of(9)))
    }
}
