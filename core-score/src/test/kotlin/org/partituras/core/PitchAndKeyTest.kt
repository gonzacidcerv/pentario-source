package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class PitchAndKeyTest {
    @Test fun majorAndMinorKeysPreserveEnharmonicIdentity() {
        assertEquals("Do mayor", KeyCatalog.name(KeySignature(0, Mode.MAJOR)))
        assertEquals("Re mayor", KeyCatalog.name(KeySignature(2, Mode.MAJOR)))
        assertEquals("Re♭ mayor", KeyCatalog.name(KeySignature(-5, Mode.MAJOR)))
        assertEquals("Do♯ mayor", KeyCatalog.name(KeySignature(7, Mode.MAJOR)))
        assertEquals("La menor", KeyCatalog.name(KeySignature(0, Mode.MINOR)))
        assertEquals("Sol menor", KeyCatalog.name(KeySignature(-2, Mode.MINOR)))
        assertEquals(30, KeyCatalog.allKeys().size)
    }

    @Test fun writtenAndConcertPitchAreDistinctAndConsistent() {
        val written = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
        assertEquals(60, written.chromaticMidi)
        val clarinetBb = InstrumentTransposition(-2)
        val note = NotatedPitch.fromWritten(written, clarinetBb)
        assertEquals(60, note.written.chromaticMidi)
        assertEquals(58, note.concert.midi)
        assertEquals(1, SpelledPitchClass(NoteStep.D, -1).pitchClass)
        assertEquals(1, SpelledPitchClass(NoteStep.C, 1).pitchClass)
        assertNotEquals(SpelledPitchClass(NoteStep.D, -1), SpelledPitchClass(NoteStep.C, 1))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectOutOfRangeConcertPitch() { ConcertPitch(128) }
}
