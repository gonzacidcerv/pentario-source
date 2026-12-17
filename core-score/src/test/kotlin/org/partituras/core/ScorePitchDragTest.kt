package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScorePitchDragTest {
    private val bb = KeySignature(-2, Mode.MAJOR)
    private val g = KeySignature(1, Mode.MAJOR)
    private val step = 18f

    @Test fun verticalMotionChangesOneSemitonePerStepInBothDirections() {
        assertEquals(0, ScorePitchDrag.semitones(60, -8f, step))
        assertEquals(1, ScorePitchDrag.semitones(60, -18f, step))
        assertEquals(3, ScorePitchDrag.semitones(60, -54f, step))
        assertEquals(-1, ScorePitchDrag.semitones(60, 18f, step))
        assertEquals(-4, ScorePitchDrag.semitones(60, 72f, step))
    }

    @Test fun gesturesRespectPianoRangeAndNeverOverflow() {
        assertEquals(0, ScorePitchDrag.semitones(21, 1000f, step))
        assertEquals(0, ScorePitchDrag.semitones(108, -1000f, step))
        assertEquals(87, ScorePitchDrag.semitones(21, -2000f, step))
        assertEquals(-87, ScorePitchDrag.semitones(108, 2000f, step))
        assertEquals(0, ScorePitchDrag.semitones(60, Float.NaN, step))
        assertEquals(0, ScorePitchDrag.semitones(12, 0f, step))
        assertEquals(0, ScorePitchDrag.semitones(120, 0f, step))
        assertEquals(1, ScorePitchDrag.semitones(12, -18f, step))
        assertEquals(-1, ScorePitchDrag.semitones(120, 18f, step))
    }

    @Test fun dragUsesKeySignatureSpellingAndPreservesOriginalWhenNotMoved() {
        val a = WrittenPitch(SpelledPitchClass(NoteStep.A, 0), 4)
        val bFlat = ScorePitchDrag.preview(a, -18f, step, bb)
        assertEquals("Si\u266d", bFlat.pitchClass.spanishName)
        assertEquals(a.chromaticMidi + 1, bFlat.chromaticMidi)
        assertEquals(a, ScorePitchDrag.preview(a, 0f, step, bb))
        val gNatural = WrittenPitch(SpelledPitchClass(NoteStep.G, 0), 4)
        assertEquals("Fa\u266f", ScorePitchDrag.preview(gNatural, 18f, step, g).pitchClass.spanishName)
    }

    @Test fun onlyPitchChangesNotRhythmOrPosition() {
        val initial = ScoreFactory.empty(key = g, nowMs = 2L)
        val withNote = AppendMusic(listOf(WrittenPitch(SpelledPitchClass(NoteStep.G, 0), 4)),
            Fraction.ONE, 3L).apply(initial)
        val before = withNote.parts.first().staves.first().measures.first().voices.first()
            .events.first() as ScoreEvent.Note
        val afterWritten = ScorePitchDrag.preview(before.pitches.single().written, -36f, step, g)
        val updated = ChangeSinglePitch(before.id, 0, afterWritten, 4L).apply(withNote)
        val after = updated.parts.first().staves.first().measures.first().voices.first()
            .events.first() as ScoreEvent.Note
        assertEquals(before.id, after.id)
        assertEquals(before.at, after.at)
        assertEquals(before.duration, after.duration)
        assertEquals(before.pitches.single().written.chromaticMidi + 2, after.pitches.single().written.chromaticMidi)
        assertEquals(withNote.parts.first().staves.first().id, updated.parts.first().staves.first().id)
    }
}
