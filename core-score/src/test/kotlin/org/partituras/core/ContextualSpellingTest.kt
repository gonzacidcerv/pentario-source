package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ContextualSpellingTest {
    private val bb = KeySignature(-2, Mode.MAJOR)
    private val g = KeySignature(1, Mode.MAJOR)
    private val fsharp = KeySignature(6, Mode.MAJOR)

    @Test fun blackPianoKeysUseKeySignatureInsteadOfAlwaysSharps() {
        assertEquals("Si♭", ContextualSpelling.forMidi(70, bb).pitchClass.spanishName)
        assertEquals("Mi♭", ContextualSpelling.forMidi(75, bb).pitchClass.spanishName)
        assertEquals("Fa♯", ContextualSpelling.forMidi(66, g).pitchClass.spanishName)
        assertEquals("Do♯", ContextualSpelling.forMidi(61, g).pitchClass.spanishName)
    }

    @Test fun chromaticCandidatesPreferRelevantKeyAndAvoidDoubleSharps() {
        assertEquals("Sol♯", ContextualSpelling.forMidi(68, g, intendedDiatonic = 4*7+NoteStep.F.ordinal).pitchClass.spanishName)
        assertEquals("Mi♯", ContextualSpelling.forMidi(65, fsharp).pitchClass.spanishName)
        assertEquals("Si", ContextualSpelling.forMidi(71, bb).pitchClass.spanishName)
        assertEquals("Re♭", ContextualSpelling.forMidi(61, bb).pitchClass.spanishName)
    }

    @Test fun explicitPreferenceWorksWithoutChangingSound() {
        val sharp = ContextualSpelling.forMidi(61, KeySignature(0, Mode.MAJOR), EnharmonicPreference.SHARPS)
        val flat = ContextualSpelling.forMidi(61, KeySignature(0, Mode.MAJOR), EnharmonicPreference.FLATS)
        assertEquals("Do♯", sharp.pitchClass.spanishName)
        assertEquals("Re♭", flat.pitchClass.spanishName)
        assertEquals(sharp.chromaticMidi, flat.chromaticMidi)
    }

    @Test fun minusThreeBbToGDoesNotCreateDoubleSharpsAndPreservesMIDI() {
        var score = ScoreFactory.empty(key = bb, nowMs = 10L)
        score = AppendMusic(listOf(
            WrittenPitch(SpelledPitchClass(NoteStep.A, 1), 5),
            WrittenPitch(SpelledPitchClass(NoteStep.G, 1), 5),
            WrittenPitch(SpelledPitchClass(NoteStep.D, 1), 5)
        ), Fraction.ONE, 11L).apply(score)
        val pitches = score.parts.single().staves.single().measures.flatMap { it.voices.first().events }
            .filterIsInstance<ScoreEvent.Note>().flatMap { it.pitches }
        val req = TransposeRequest(TransposeDirection.DOWN, TransposeUnit.SEMITONES, 3)
        val result = ScoreTransposer.apply(score, req, 12L)
        assertEquals(g, result.initialKey)
        val after = result.parts.single().staves.single().measures.flatMap { it.voices.first().events }
            .filterIsInstance<ScoreEvent.Note>().flatMap { it.pitches }
        assertEquals(pitches.map { it.concert.midi - 3 }, after.map { it.concert.midi })
        assertTrue(after.all { kotlin.math.abs(it.written.pitchClass.alteration) <= 1 })
        assertTrue(after.none { it.written.pitchClass.spanishName.contains("♯♯") })
    }

    @Test fun optInRepairPreservesSoundsAndUndoRedo() {
        val score = AppendMusic(listOf(WrittenPitch(SpelledPitchClass(NoteStep.A, 1), 4)),
            Fraction.ONE, 5L).apply(ScoreFactory.empty(key = bb, nowMs = 3L))
        val history = ScoreHistory(score)
        val fixed = history.execute(NormalizeWrittenSpellings(6L))
        val originalPitch = (score.parts.single().staves.single().measures.single().voices.single().events.single() as ScoreEvent.Note).pitches.single()
        val fixedPitch = (fixed.parts.single().staves.single().measures.single().voices.single().events.single() as ScoreEvent.Note).pitches.single()
        assertEquals(originalPitch.concert, fixedPitch.concert)
        assertEquals("Si♭", fixedPitch.written.pitchClass.spanishName)
        assertEquals(score, history.undo())
        assertEquals(fixed, history.redo())
        val xml = MusicXmlExporter.export(fixed)
        assertTrue(xml.toString(Charsets.UTF_8).contains("<step>B</step>"))
    }
}
