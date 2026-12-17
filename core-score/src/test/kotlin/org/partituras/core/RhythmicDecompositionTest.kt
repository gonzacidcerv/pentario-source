package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class RhythmicDecompositionTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val d = WrittenPitch(SpelledPitchClass(NoteStep.D), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)

    private fun notes(score: ScoreDocument): List<ScoreEvent.Note> =
        score.parts.first().staves.first().measures.flatMap { it.voices.first().events }
            .filterIsInstance<ScoreEvent.Note>()

    @Test fun exactFiguresAndLongDurations() {
        assertEquals(listOf(Fraction.of(1, 3)), RhythmicDecomposition.split(Fraction.of(1, 3)))
        assertEquals(listOf(Fraction.of(1, 12)), RhythmicDecomposition.split(Fraction.of(1, 12)))
        val result = RhythmicDecomposition.split(Fraction.of(5))
        assertEquals(Fraction.of(5), result.fold(Fraction.ZERO) { a, b -> a + b })
        assertTrue(result.size > 1)
        result.forEach { assertTrue(NotationDurations.ofLength(it) != null) }
    }

    @Test fun unrepresentableFractionsFailInsteadOfUsingFakeNoteShapes() {
        val failure = runCatching { RhythmicDecomposition.split(Fraction.of(1, 24)) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(failure?.message.orEmpty().contains("figura"))
        assertTrue(runCatching { RhythmicDecomposition.split(Fraction.ZERO) }.isFailure)
    }

    @Test fun exportedMidiTripletsReturnAsEditableTupletsWithExactTime() {
        var score = ScoreFactory.empty(meter = Meter(4, 4), bpm = 120, nowMs = 10)
        score = AppendMusic(listOf(c), Fraction.of(1, 3), 11).apply(score)
        score = AppendMusic(listOf(d), Fraction.of(1, 3), 12).apply(score)
        score = AppendMusic(listOf(e), Fraction.of(1, 3), 13).apply(score)
        val imported = MidiImporter.import(MidiExporter.export(score), "Tresillos")
        assertEquals(MidiQuantization.TRIPLET_EIGHTH, imported.appliedQuantization)
        assertEquals(3, notes(imported.score).size)
        assertEquals(listOf(Fraction.of(1, 3), Fraction.of(1, 3), Fraction.of(1, 3)),
            notes(imported.score).map { it.duration })
        assertTrue(NotationTuplets.groups(imported.score.parts.first().staves.first().measures.first())
            .any { it.complete && it.eventIds.size == 3 })
        val play = ScorePlayback.plan(imported.score).notes
        assertEquals(3, play.size)
        assertEquals(0.5, play.last().startSeconds + play.last().durationSeconds, 0.0000001)
        // MIDI -> editable score -> MusicXML -> editable score: durations must not drift.
        val again = MusicXmlImporter.import(MusicXmlExporter.export(imported.score)).score
        assertEquals(notes(imported.score).map { it.duration }, notes(again).map { it.duration })
    }

    @Test fun mixedBinaryAndTripletsAreRetainedWithoutTimingDrift() {
        var score = ScoreFactory.empty(meter = Meter(4, 4), nowMs = 10)
        score = AppendMusic(listOf(c), Fraction.of(1, 4), 11).apply(score)
        score = AppendMusic(listOf(d), Fraction.of(1, 3), 12).apply(score)
        score = AppendMusic(listOf(e), Fraction.of(1, 3), 13).apply(score)
        score = AppendMusic(listOf(c), Fraction.of(1, 3), 14).apply(score)
        val imported = MidiImporter.import(MidiExporter.export(score))
        assertEquals(MidiQuantization.MIXED_FINE_TRIPLET, imported.appliedQuantization)
        assertEquals(notes(score).map { it.duration }, notes(imported.score).map { it.duration })
        assertEquals(notes(score).map { it.at }, notes(imported.score).map { it.at })
        ScoreValidator.requireValid(imported.score)
    }

    @Test fun fiveQuarterSustainImportsAsPrintableTiedFiguresWithoutRetriggering() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 10)
        // A 5/4 note was originally a valid MIDI sound but not a single printable figure.
        score = AppendMusic(listOf(c), Fraction.of(3), 11).apply(score)
        score = AppendMusic(listOf(c), Fraction.of(2), 12).apply(score)
        score = ToggleTieWithNext(notes(score).first().id, 13).apply(score)
        val imported = MidiImporter.import(MidiExporter.export(score)).score
        val pieces = notes(imported)
        assertTrue(pieces.size > 1)
        assertTrue(pieces.first().tiedToNext)
        assertTrue(pieces.last().tiedFromPrevious)
        assertEquals(Fraction.of(5), pieces.fold(Fraction.ZERO) { acc, note -> acc + note.duration })
        pieces.forEach { assertTrue(NotationDurations.ofLength(it.duration) != null) }
        assertEquals(1, ScorePlayback.plan(imported).notes.size)
        assertEquals(2.5, ScorePlayback.plan(imported).notes.single().durationSeconds, 0.0000001)
        assertEquals(1, MidiImporter.preview(MidiExporter.export(imported)).noteCount)
    }
}
