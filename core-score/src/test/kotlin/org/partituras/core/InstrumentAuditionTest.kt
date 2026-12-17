package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class InstrumentAuditionTest {
    @Test fun allSelectableTimbresGetTwoNotesInUsableRegister() {
        for (timbre in InstrumentTimbres.selectablePresets) {
            val program = timbre.gmProgram!!
            val plan = InstrumentAudition.planFor(program)
            assertEquals(2, plan.notes.size)
            assertEquals(1.0, plan.totalSeconds, 0.00001)
            assertTrue(plan.notes.all { it.gmProgramZeroBased == program })
            assertEquals(7, plan.notes[1].midi - plan.notes[0].midi)
            assertTrue(plan.notes.all { it.midi in 36..84 })
            assertTrue(plan.notes[0].startSeconds + plan.notes[0].durationSeconds <
                plan.notes[1].startSeconds)
        }
    }

    @Test fun bassAndCelloPreviewLowerThanFluteOrBells() {
        assertEquals(40, InstrumentAudition.notesFor(33).first)
        assertEquals(48, InstrumentAudition.notesFor(42).first)
        assertEquals(52, InstrumentAudition.notesFor(24).first)
        assertEquals(72, InstrumentAudition.notesFor(73).first)
        assertEquals(72, InstrumentAudition.notesFor(9).first)
        assertEquals(60, InstrumentAudition.notesFor(0).first)
    }

    @Test fun auditionPreservesProgramAndSamplesStayDistinct() {
        val preview = InstrumentAudition.planFor(65)
        val same = InstrumentAudition.planFor(71)
        assertTrue(preview.notes.all { it.gmProgramZeroBased == 65 })
        assertTrue(same.notes.all { it.gmProgramZeroBased == 71 })
        val waveA = ShortArray(8192).also { ScorePcmSynth(preview).render(it) }
        val waveB = ShortArray(8192).also { ScorePcmSynth(same).render(it) }
        assertFalse("Audition patches must sound different", waveA.contentEquals(waveB))
        for (invalid in listOf(-1, 128, 999)) {
            try {
                InstrumentAudition.planFor(invalid)
                fail("Invalid GM program accepted: $invalid")
            } catch (_: IllegalArgumentException) { }
        }
    }
}
