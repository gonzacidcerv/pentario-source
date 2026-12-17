package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScoreRepeatsAndContextTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val d = WrittenPitch(SpelledPitchClass(NoteStep.D), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)
    private val f = WrittenPitch(SpelledPitchClass(NoteStep.F), 4)

    /** One quarter-note event at the start of each of four written bars. */
    private fun fourBars(): ScoreDocument {
        var score = ScoreFactory.empty(meter = Meter(1, 4), bpm = 60, nowMs = 1L)
        listOf(c, d, e, f).forEachIndexed { index, pitch ->
            score = AppendToVoice(1, listOf(pitch), Fraction.ONE, (index + 2).toLong()).apply(score)
        }
        ScoreValidator.requireValid(score)
        return score
    }

    @Test fun simpleRepeatPlaysTwiceAndMIDIUnfoldsTheWrittenBars() {
        val original = fourBars()
        val score = UpsertRepeat(RepeatSection(1, 2), 8L).apply(original)
        ScoreValidator.requireValid(score)
        assertEquals(listOf(1, 2, 1, 2, 3, 4), ScoreRepeats.playOrder(score))
        val plan = ScorePlayback.plan(score)
        assertEquals(listOf(1, 2, 1, 2, 3, 4), plan.measures.map { it.number })
        assertEquals(6.0, plan.totalSeconds, 1e-8)
        assertEquals(6, plan.notes.size)
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0, 4.0, 5.0),
            plan.notes.map { it.startSeconds })
        val secondVisit = ScorePlaybackFocus.at(score, plan, 2.4)
        assertEquals(1, secondVisit.measureNumber)
        assertEquals(0.4, secondVisit.quarterOffset, 1e-8)
        assertEquals(setOf(original.parts.first().staves.first().measures.first()
            .voices.first().events.first().id), secondVisit.soundingEventIds)
        val midi = MidiExporter.export(score)
        val preview = MidiImporter.preview(midi, "unfold.mid")
        assertTrue(preview.noteCount >= 6)
    }

    @Test fun twoEndingsSkipFirstOnSecondPassAndOnlyPlaySecondOnce() {
        val score = UpsertRepeat(RepeatSection(1, 3, 3, 4), 8L).apply(fourBars())
        assertEquals(listOf(1, 2, 3, 1, 2, 4), ScoreRepeats.playOrder(score))
        assertEquals(listOf(1, 2, 3, 1, 2, 4), ScorePlayback.plan(score).measures.map { it.number })
        assertEquals(3, ScoreRepeats.markAt(score.repeats, 3).let {
            assertTrue(it.repeatEnd); assertEquals(1, it.ending); 3
        })
        assertTrue(ScoreRepeats.markAt(score.repeats, 4).endingStart)
        assertTrue(ScoreRepeats.markAt(score.repeats, 4).endingEnd)
        val plan = ScorePlayback.plan(score)
        assertEquals(6.0, plan.totalSeconds, 1e-8)
        assertEquals(4, ScorePlaybackFocus.at(score, plan, 5.4).measureNumber)
        assertEquals(0.4, ScorePlaybackFocus.at(score, plan, 5.4).quarterOffset, 1e-8)
    }

    @Test fun twoDisjointRepeatSectionsArePlayedInOrder() {
        val score = fourBars().copy(repeats = listOf(RepeatSection(1, 2), RepeatSection(3, 4)))
        ScoreValidator.requireValid(score)
        assertEquals(listOf(1, 2, 1, 2, 3, 4, 3, 4), ScoreRepeats.playOrder(score))
    }

    @Test fun undoRedoRepeatEditsAreAtomicAndDoNotTouchNotes() {
        val original = fourBars()
        val history = ScoreHistory(original)
        val allIds = original.parts.first().staves.first().measures.flatMap { it.voices.first().events }.map { it.id }
        val updated = history.execute(UpsertRepeat(RepeatSection(1, 3, 3, 4), 8L))
        assertEquals(original.parts, updated.parts)
        assertEquals(listOf(1, 2, 3, 1, 2, 4), ScoreRepeats.playOrder(updated))
        assertEquals(emptyList<RepeatSection>(), history.undo().repeats)
        assertEquals(updated.repeats, history.redo().repeats)
        history.execute(RemoveRepeat(1, 9L))
        assertEquals(emptyList<RepeatSection>(), history.current.repeats)
        assertEquals(allIds, history.current.parts.first().staves.first().measures
            .flatMap { it.voices.first().events }.map { it.id })
    }

    @Test fun invalidOverlappingNestedAndUnpairedVoltasRejectWithoutMutation() {
        val original = fourBars()
        val history = ScoreHistory(original)
        val bad = listOf(
            RepeatSection(1, 5), RepeatSection(2, 1),
            RepeatSection(1, 3, 3, null), RepeatSection(1, 3, null, 4),
            RepeatSection(1, 3, 3, 3), RepeatSection(1, 3, 1, 9)
        )
        bad.forEach { repeat ->
            try {
                history.execute(UpsertRepeat(repeat, 10L))
                fail("Expected refusal for $repeat")
            } catch (_: IllegalArgumentException) { }
        }
        history.execute(UpsertRepeat(RepeatSection(1, 3, 3, 4), 10L))
        try {
            history.execute(UpsertRepeat(RepeatSection(2, 4), 11L))
            fail("Nested repeat accepted")
        } catch (_: IllegalArgumentException) { }
        assertEquals(listOf(RepeatSection(1, 3, 3, 4)), history.current.repeats)
    }

    @Test fun musicXmlExportsAndImportsTraditionalBarlinesWithTwoVoltas() {
        val original = fourBars()
        val score = original.copy(repeats = listOf(RepeatSection(1, 3, 3, 4)))
        val xml = MusicXmlExporter.toXml(score)
        assertTrue(xml.contains("<repeat direction=\"forward\"/>"))
        assertTrue(xml.contains("<repeat direction=\"backward\"/>"))
        assertTrue(xml.contains("<ending number=\"1\" type=\"start\"/>"))
        assertTrue(xml.contains("<ending number=\"1\" type=\"stop\"/>"))
        assertTrue(xml.contains("<ending number=\"2\" type=\"start\"/>"))
        assertTrue(xml.contains("<ending number=\"2\" type=\"stop\"/>"))
        val imported = MusicXmlImporter.import(xml.toByteArray(), "voltas.musicxml", nowMs = 20L).score
        assertEquals(score.repeats, imported.repeats)
        assertEquals(ScoreRepeats.playOrder(score), ScoreRepeats.playOrder(imported))
        val xmlAgain = MusicXmlExporter.toXml(imported)
        assertTrue(xmlAgain.contains("<ending number=\"2\" type=\"start\"/>"))
    }

    @Test fun changesAtMeasureAreValidatedAndDoNotRetuneOrDeleteMusic() {
        val original = fourBars()
        val staffId = original.parts.first().staves.first().id
        val originalEvents = original.parts.first().staves.first().measures.flatMap { it.voices.first().events }
        val history = ScoreHistory(original)
        history.execute(ChangeMeterAt(3, Meter(3, 4), 10L))
        history.execute(ChangeTempoAt(2, 180, 11L))
        history.execute(ChangeStaffClefAt(staffId, 3, Clef.BASS, 12L))
        val changed = history.current
        assertEquals(Meter(1, 4), ScoreEditing.meterAt(changed, 2))
        assertEquals(Meter(3, 4), ScoreEditing.meterAt(changed, 3))
        assertEquals(Clef.TREBLE, ScoreEditing.clefAt(changed, staffId, 2))
        assertEquals(Clef.BASS, ScoreEditing.clefAt(changed, staffId, 3))
        assertEquals(Clef.BASS, ScoreEditing.clefAt(changed, staffId, 4))
        assertEquals(180, changed.tempoChanges.single().bpm)
        val newEvents = changed.parts.first().staves.first().measures.flatMap { it.voices.first().events }
        assertEquals(originalEvents, newEvents)
        assertEquals(originalEvents.flatMap { (it as ScoreEvent.Note).pitches },
            newEvents.flatMap { (it as ScoreEvent.Note).pitches })
        val xml = MusicXmlExporter.toXml(changed)
        assertTrue(xml.contains("<time><beats>3</beats><beat-type>4</beat-type></time>"))
        assertTrue(xml.contains("<clef><sign>F</sign><line>4</line></clef>"))
        val imported = MusicXmlImporter.import(xml.toByteArray(), "cambio.musicxml", nowMs = 30L).score
        assertEquals(Meter(3, 4), ScoreEditing.meterAt(imported, 3))
        assertEquals(Clef.BASS, ScoreEditing.clefAt(imported.parts.first().staves.first(), 4))
        history.undo()
        assertEquals(Clef.TREBLE, ScoreEditing.clefAt(history.current.parts.first().staves.first(), 4))
    }

    @Test fun changingMeterRejectsOverfullMeasuresAndPreservesHistory() {
        val original = fourBars()
        val history = ScoreHistory(original)
        try {
            history.execute(ChangeMeterAt(1, Meter(1, 8), 11L))
            fail("Destructive meter change accepted")
        } catch (_: IllegalArgumentException) { }
        assertEquals(original, history.current)
        assertTrue(!history.canUndo)
    }

    @Test fun olderNativeModelDefaultsToNoRepeatsAndNoClefChanges() {
        val score = fourBars()
        assertEquals(emptyList<RepeatSection>(), score.repeats)
        assertEquals(emptyList<StaffClefChange>(), score.parts.first().staves.first().clefChanges)
    }
}
