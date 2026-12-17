package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

/** Regression tests for rehearsal playback, a true first-bar pickup and offline patches. */
class PlaybackTransportAndPickupTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)

    private fun fourQuarters(): ScoreDocument {
        var score = ScoreFactory.empty(meter = Meter(1, 4), bpm = 60, nowMs = 1L)
        repeat(4) { i -> score = AppendMusic(listOf(if (i % 2 == 0) c else e), Fraction.ONE,
            (i + 2).toLong()).apply(score) }
        return score
    }

    @Test fun metronomeFiveFourAccentsFirstClickAndRespectsTempo() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), bpm = 120, nowMs = 1L)
        score = AppendMusic(listOf(c), Fraction.of(10), 2L).apply(score)
        val plan = ScorePlayback.plan(score, metronome = true)
        assertEquals(2, plan.measures.size)
        assertEquals(10, plan.clicks.size)
        assertEquals(0.0, plan.clicks.first().startSeconds, 1e-8)
        assertTrue(plan.clicks[0].accent)
        assertTrue(!plan.clicks[1].accent)
        assertEquals(0.5, plan.clicks[1].startSeconds, 1e-8)
        assertEquals(2.5, plan.clicks[5].startSeconds, 1e-8)
        assertTrue(plan.clicks[5].accent)
        assertEquals(5.0, plan.totalSeconds, 1e-8)
        assertTrue(ScorePlayback.plan(score).clicks.isEmpty())
    }

    @Test fun metronomeSevenEightHasSevenEighthClicksPerBar() {
        val score = ScoreFactory.empty(meter = Meter(7, 8), bpm = 60, nowMs = 1L)
        val plan = ScorePlayback.plan(score, metronome = true)
        assertEquals(7, plan.clicks.size)
        assertEquals(0.5, plan.clicks[1].startSeconds, 1e-8)
        assertEquals(3.0, plan.clicks.last().startSeconds, 1e-8)
        assertEquals(3.5, plan.totalSeconds, 1e-8)
    }

    @Test fun repeatAwareRehearsalRangeAndStartFromOldNote() {
        val score = fourQuarters().copy(repeats = listOf(RepeatSection(1, 2)))
        val originalId = score.parts[0].staves[0].measures[1].voices[0].events[0].id
        val plan = ScorePlayback.plan(score, 2..3, metronome = true)
        assertEquals(listOf(2, 2, 3), plan.measures.map { it.number })
        assertEquals(3.0, plan.totalSeconds, 1e-8)
        assertEquals(3, plan.clicks.size)
        assertEquals(0.0, ScorePlayback.firstVisitSeconds(plan, 2), 1e-8)
        assertEquals(0.5, ScorePlayback.secondsAt(score, plan, 2, Fraction.of(1, 2)), 1e-8)
        assertEquals(2, ScorePlaybackFocus.at(score, plan, 1.3).measureNumber)
        assertEquals(setOf(originalId), ScorePlaybackFocus.at(score, plan, 1.3).soundingEventIds)
        assertTrue(runCatching { ScorePlayback.secondsAt(score, plan, 1, Fraction.ZERO) }.isFailure)
        assertTrue(runCatching { ScorePlayback.plan(score, 0..3) }.isFailure)
        assertTrue(runCatching { ScorePlayback.plan(score, 3..6) }.isFailure)
    }

    @Test fun instrumentProgramIsKeptPerPartAndMappedToDifferentSyntheticFamilies() {
        var score = ScoreFactory.empty(meter = Meter(4,4), nowMs = 1,
            instrument = InstrumentAssignment("Flauta", 73))
        score = AppendMusic(listOf(c), Fraction.ONE, 2).apply(score)
        val other = AddPart("Trompeta", Clef.TREBLE, 3).apply(score)
        val trumpetStaff = other.parts.last().staves.first().id
        score = AppendToVoice(1, listOf(e), Fraction.ONE, 4, staffId = trumpetStaff).apply(other)
        val programs = ScorePlayback.plan(score).notes.map { it.gmProgramZeroBased }.toSet()
        assertEquals(setOf(73, 0), programs) // AddPart currently creates a no-instrument part.
        assertEquals(TimbreFamily.FLUTE, InstrumentTimbres.family(73))
        assertEquals(TimbreFamily.BRASS, InstrumentTimbres.family(56))
        assertEquals(TimbreFamily.ORGAN, InstrumentTimbres.family(19))
        assertEquals(TimbreFamily.GUITAR, InstrumentTimbres.family(25))
        assertEquals(TimbreFamily.PIANO, InstrumentTimbres.family(0))
        assertTrue(runCatching { InstrumentTimbres.family(128) }.isFailure)
    }

    @Test fun anacrusisSplitsAppendAtPickupBoundaryAndRetainsMeterAndCursor() {
        val initial = ScoreFactory.empty(meter = Meter(4, 4), bpm = 60, nowMs = 1)
        val history = ScoreHistory(initial)
        history.execute(ChangePickupLength(Fraction.ONE, 2))
        val withNote = history.execute(AppendMusic(listOf(c), Fraction.of(5), 3))
        assertEquals(Fraction.ONE, withNote.pickupLength)
        assertEquals(Meter(4, 4), withNote.initialMeter)
        assertEquals(Meter(1, 4), ScoreEditing.layoutMeterAt(withNote, 1))
        assertEquals(2, withNote.parts[0].staves[0].measures.size)
        val notes = withNote.parts[0].staves[0].measures.map { (it.voices[0].events[0] as ScoreEvent.Note) }
        assertTrue(notes.first().tiedToNext)
        assertTrue(notes.last().tiedFromPrevious)
        assertEquals(Fraction.ONE, notes.first().duration)
        assertEquals(Fraction.of(4), notes.last().duration)
        assertEquals(2, ScorePlaybackFocus.at(withNote, ScorePlayback.plan(withNote), 1.5).measureNumber)
        assertEquals(5.0, ScorePlayback.plan(withNote).totalSeconds, 1e-8)
        assertEquals(EntryCursor(3, Fraction.ZERO), ScoreEditing.nextCursor(withNote))
        val midi = MidiExporter.export(withNote)
        assertTrue(MidiImporter.preview(midi, "pickup.mid").noteCount >= 1)
        ScoreValidator.requireValid(withNote)
        history.undo()
        assertEquals(1, history.current.parts[0].staves[0].measures.size)
        history.undo()
        assertNull(history.current.pickupLength)
        history.redo()
        assertEquals(Fraction.ONE, history.current.pickupLength)
    }

    @Test fun pickupIsAtomicAndRejectsRemovingOrOverlappingEvents() {
        val initial = ScoreFactory.empty(meter = Meter(4, 4), nowMs = 1)
        val history = ScoreHistory(AppendMusic(listOf(c), Fraction.of(2), 2).apply(initial))
        assertTrue(runCatching { history.execute(ChangePickupLength(Fraction.ONE, 3)) }.isFailure)
        assertNull(history.current.pickupLength)
        assertTrue(runCatching { history.execute(ChangePickupLength(Fraction.ZERO, 3)) }.isFailure)
        assertTrue(runCatching { history.execute(ChangePickupLength(Fraction.of(5), 3)) }.isFailure)
        // 1/12 of a whole note cannot be displayed as a simple pickup meter.
        assertTrue(runCatching { history.execute(ChangePickupLength(Fraction.of(1, 3), 3)) }.isFailure)
        assertEquals(initial.id, history.current.id)
    }

    @Test fun pickupExportsMusicXmlImplicitAndImportsExactlyWithTies() {
        var score = ScoreFactory.empty(meter = Meter(4, 4), bpm = 120, nowMs = 1)
        score = ChangePickupLength(Fraction.of(3, 2), 2).apply(score)
        score = AppendMusic(listOf(c), Fraction.of(5, 2), 3).apply(score)
        assertEquals(Meter(3, 8), ScoreEditing.layoutMeterAt(score, 1))
        val xml = MusicXmlExporter.toXml(score)
        assertTrue(xml.contains("<measure implicit=\"yes\" number=\"1\">"))
        assertTrue(xml.contains("<measure implicit=\"no\" number=\"2\">"))
        val imported = MusicXmlImporter.import(xml.toByteArray(Charsets.UTF_8)).score
        assertEquals(score.pickupLength, imported.pickupLength)
        assertEquals(score.initialMeter, imported.initialMeter)
        assertEquals(ScorePlayback.plan(score).totalSeconds,
            ScorePlayback.plan(imported).totalSeconds, 1e-8)
        val ids = imported.parts.first().staves.first().measures.flatMap { it.voices.first().events }
        assertTrue((ids[0] as ScoreEvent.Note).tiedToNext)
        assertTrue((ids[1] as ScoreEvent.Note).tiedFromPrevious)
    }

    @Test fun anacrusisClicksDoNotLeakIntoNextMeasure() {
        val score = ChangePickupLength(Fraction.ONE, 2).apply(
            ScoreFactory.empty(meter = Meter(5, 4), bpm = 60, nowMs = 1))
        val plan = ScorePlayback.plan(score, metronome = true)
        assertEquals(1, plan.clicks.size)
        assertEquals(1.0, plan.totalSeconds, 1e-8)
    }
}
