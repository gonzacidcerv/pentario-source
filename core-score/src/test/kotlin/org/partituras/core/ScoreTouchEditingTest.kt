package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScoreTouchEditingTest {
    private val c = Clef.TREBLE
    private val key = KeySignature(0, Mode.MAJOR)
    private val meter = Meter(4,4)
    private val empty = listOf(EntryGap(1, Fraction.ZERO, Fraction.of(4)))

    @Test fun linesAndSpacesRespectTrebleClef() {
        assertEquals(WrittenPitch(SpelledPitchClass(NoteStep.E), 4), ScoreTouchEditing.pitchAt(104f, 40f, 16f, c, key))
        assertEquals(WrittenPitch(SpelledPitchClass(NoteStep.F), 4), ScoreTouchEditing.pitchAt(96f, 40f, 16f, c, key))
        assertEquals(WrittenPitch(SpelledPitchClass(NoteStep.G), 4), ScoreTouchEditing.pitchAt(88f, 40f, 16f, c, key))
        assertEquals(WrittenPitch(SpelledPitchClass(NoteStep.F), 5), ScoreTouchEditing.pitchAt(40f, 40f, 16f, c, key))
    }

    @Test fun bassAndAltoMapCorrectly() {
        assertEquals(WrittenPitch(SpelledPitchClass(NoteStep.G), 2), ScoreTouchEditing.pitchAt(104f,40f,16f,Clef.BASS,key))
        assertEquals(WrittenPitch(SpelledPitchClass(NoteStep.F), 3), ScoreTouchEditing.pitchAt(104f,40f,16f,Clef.ALTO,key))
    }

    @Test fun keySignatureRespectsWrittenAccidentals() {
        assertEquals(SpelledPitchClass(NoteStep.F,1), ScoreTouchEditing.pitchAt(40f,40f,16f,c,KeySignature(1,Mode.MAJOR))?.pitchClass)
        assertEquals(SpelledPitchClass(NoteStep.B,-1), ScoreTouchEditing.pitchAt(72f,40f,16f,c,KeySignature(-1,Mode.MAJOR))?.pitchClass)
        assertEquals(SpelledPitchClass(NoteStep.E,0), ScoreTouchEditing.pitchAt(104f,40f,16f,c,key)?.pitchClass)
    }

    @Test fun directEntryRejectsOutsideAndNoGap() {
        val args = { x:Float, y:Float, gs:List<EntryGap> ->
            ScoreTouchEditing.at(x,y,100f,500f,40f,16f,c,key,meter,Fraction.ONE,emptyList(),gs)
        }
        assertNull(args(50f,80f,empty))
        assertNull(args(250f,200f,empty))
        assertNull(args(250f,80f,emptyList()))
    }

    @Test fun directEntrySnapsToQuarterNoteGrid() {
        val result = ScoreTouchEditing.at(315f,88f,100f,500f,40f,16f,c,key,meter,Fraction.ONE,emptyList(),empty)
        assertEquals(Fraction.of(2), result?.at)
        assertEquals(NoteStep.G, result?.pitch?.pitchClass?.step)
    }

    @Test fun occupiedNotesAreNotOverwritten() {
        val gaps = listOf(EntryGap(1,Fraction.ZERO,Fraction.ONE), EntryGap(1,Fraction.of(2),Fraction.of(2)))
        val result = ScoreTouchEditing.at(220f,88f,100f,500f,40f,16f,c,key,meter,Fraction.ONE,
            listOf(Fraction.ONE),gaps)
        // The finger was over the occupied pulse. Never jump to a remote gap.
        assertNull(result)
        val valid = ScoreTouchEditing.at(300f,88f,100f,500f,40f,16f,c,key,meter,Fraction.ONE,
            listOf(Fraction.ONE),gaps)
        assertEquals(Fraction.of(2), valid?.at)
    }

    @Test fun noSlotIfDurationIsLongerThanEveryGap() {
        assertNull(ScoreTouchEditing.at(300f,88f,100f,500f,40f,16f,c,key,meter,Fraction.of(2),
            emptyList(),listOf(EntryGap(1,Fraction.ZERO,Fraction.ONE),EntryGap(1,Fraction.of(2),Fraction.ONE))))
    }

    @Test fun dottedEighthAllowsFineQuantizationWithoutChangingDuration() {
        val dotted = Fraction.of(3,4)
        val target = ScoreTouchEditing.at(276.75f,80f,100f,500f,40f,16f,c,key,meter,dotted,emptyList(),empty)
        assertTrue(target != null)
        assertEquals(4L, target!!.at.denominator)
    }

    @Test fun pitchOutsideValidLedgerLinesIsRejected() {
        assertNull(ScoreTouchEditing.pitchAt(-35f,40f,16f,c,key))
        assertNull(ScoreTouchEditing.pitchAt(185f,40f,16f,c,key))
    }
}
