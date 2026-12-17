package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScoreExpressionTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)

    private fun notes(score: ScoreDocument): List<ScoreEvent.Note> =
        score.parts.first().staves.first().measures.flatMap { it.voices.first().events }
            .filterIsInstance<ScoreEvent.Note>()

    private fun sample(): ScoreDocument {
        var score = ScoreFactory.empty(meter = Meter(4, 4), bpm = 60, nowMs = 1)
        score = AppendMusic(listOf(c), Fraction.ONE, 2).apply(score)
        return AppendMusic(listOf(e), Fraction.ONE, 3).apply(score)
    }

    @Test fun oneUndoableCommandKeepsPitchesAndDurationAndRejectsRest() {
        val original = sample()
        val id = notes(original).first().id
        val history = ScoreHistory(original)
        val changed = history.execute(ChangeNoteExpression(id,
            setOf(NoteArticulation.STACCATO, NoteArticulation.ACCENT), DynamicMark.F, 4))
        assertEquals(notes(original).first().pitches, notes(changed).first().pitches)
        assertEquals(Fraction.ONE, notes(changed).first().duration)
        assertEquals(DynamicMark.F, notes(changed).first().dynamic)
        assertEquals(original, history.undo())
        assertEquals(changed, history.redo())
        assertTrue(runCatching {
            history.execute(ChangeNoteExpression(id,
                setOf(NoteArticulation.STACCATO, NoteArticulation.TENUTO), null, 5))
        }.isFailure)
        assertEquals(changed, history.current)
    }

    @Test fun dynamicsPersistAcrossFollowingEventsAndArticulationChangesGate() {
        val base = sample()
        val firstId = notes(base)[0].id
        val changed = ChangeNoteExpression(firstId,
            setOf(NoteArticulation.STACCATO, NoteArticulation.ACCENT), DynamicMark.P, 4).apply(base)
        val sounds = ScorePlayback.plan(changed).notes
        assertEquals(2, sounds.size)
        assertEquals(0.5, sounds[0].durationSeconds, 0.000001)
        assertEquals(73, sounds[0].velocity) // p=58, +15 accent
        assertEquals(1.0, sounds[1].durationSeconds, 0.000001)
        assertEquals(58, sounds[1].velocity)
        assertEquals(4.0, ScorePlayback.plan(changed).totalSeconds, 0.000001) // 4/4 bar always 4 s
    }

    @Test fun tenutoAndForteWorkWithoutChangingWrittenNoteLength() {
        val base = sample()
        val changed = ChangeNoteExpression(notes(base)[0].id,
            setOf(NoteArticulation.TENUTO), DynamicMark.FF, 4).apply(base)
        val note = notes(changed).first()
        assertEquals(Fraction.ONE, note.duration)
        assertEquals(0.97, ScorePlayback.plan(changed).notes[0].durationSeconds, 0.000001)
        assertEquals(118, ScorePlayback.plan(changed).notes[0].velocity)
    }

    @Test fun clipboardPreservesExpressionForWholeChord() {
        val base = sample()
        val expressive = ChangeNoteExpression(notes(base)[0].id,
            setOf(NoteArticulation.ACCENT), DynamicMark.MF, 4).apply(base)
        val excerpt = ScoreSelection.copy(expressive, setOf(notes(expressive)[0].id))
        assertEquals(DynamicMark.MF, excerpt.events.single().dynamic)
        assertEquals(setOf(NoteArticulation.ACCENT), excerpt.events.single().articulations)
        val restored = PasteExcerpt(excerpt, 1, Fraction.of(2), 1, 5).apply(expressive)
        val pasted = notes(restored).last()
        assertEquals(DynamicMark.MF, pasted.dynamic)
        assertEquals(setOf(NoteArticulation.ACCENT), pasted.articulations)
    }

    @Test fun musicXmlRoundTripPreservesDynamicsArticulationsAndPitches() {
        val base = sample()
        val changed = ChangeNoteExpression(notes(base)[0].id,
            setOf(NoteArticulation.ACCENT, NoteArticulation.STACCATO), DynamicMark.MP, 4).apply(base)
        val xml = MusicXmlExporter.toXml(changed)
        assertTrue(xml.contains("<staccato/>"))
        assertTrue(xml.contains("<accent/>"))
        assertTrue(xml.contains("<mp/>"))
        val result = MusicXmlImporter.import(xml.toByteArray(Charsets.UTF_8), "expressive.musicxml")
        val read = notes(result.score).first()
        assertEquals(setOf(NoteArticulation.ACCENT, NoteArticulation.STACCATO), read.articulations)
        assertEquals(DynamicMark.MP, read.dynamic)
        assertEquals(notes(base).first().pitches.map { it.written }, read.pitches.map { it.written })
    }

    @Test fun midiIncludesRealVelocityAndShorterStaccatoGate() {
        val base = sample()
        val changed = ChangeNoteExpression(notes(base)[0].id,
            setOf(NoteArticulation.STACCATO), DynamicMark.FF, 4).apply(base)
        val data = MidiExporter.export(changed)
        assertTrue(data.asList().windowed(3).any { it == listOf(0x90.toByte(), 60.toByte(), 118.toByte()) })
        val imported = MidiImporter.import(data, "expressive.mid")
        assertTrue(imported.score.parts.isNotEmpty())
    }

    @Test fun oldNotesRequireNoExpressionFieldsAndRetainDefaultPlayback() {
        val base = sample()
        assertTrue(notes(base).all { it.articulations.isEmpty() && it.dynamic == null })
        assertEquals(listOf(90, 90), ScorePlayback.plan(base).notes.map { it.velocity })
        assertEquals(listOf(1.0, 1.0), ScorePlayback.plan(base).notes.map { it.durationSeconds })
    }
}
