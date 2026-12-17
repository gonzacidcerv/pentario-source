package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class TimbrePickerTest {
    @Test fun pickerShowsEveryPresetAndAnExplicitDefault() {
        val options = InstrumentTimbrePicker.options(null)
        assertEquals(14, options.size)
        assertNull(options.first().program)
        assertNull(options.first().storedName)
        assertEquals(13, options.mapNotNull { it.program }.distinct().size)
        assertTrue(options.first().label.contains("Piano"))
    }

    @Test fun currentImportedGmProgramIsNeverLostWhenSaved() {
        val imported = InstrumentAssignment("Oboe importado", 68)
        val options = InstrumentTimbrePicker.options(imported)
        val actual = options.first { it.program == 68 }
        assertEquals("Oboe importado", actual.storedName)
        assertEquals(15, options.size)
        val document = ScoreFactory.empty(instrument = imported, nowMs = 1L)
        val modified = SetPartTimbre(document.parts.first().id,
            actual.storedName, actual.program, 2L).apply(document)
        assertEquals(imported, modified.parts.first().instrument)
        ScoreValidator.requireValid(modified)
    }

    @Test fun existingPresetNeverAppearsTwiceAndTranspositionIsPreserved() {
        val imported = InstrumentAssignment("Violín", 40,
            InstrumentTransposition(2))
        val options = InstrumentTimbrePicker.options(imported)
        assertEquals(14, options.size)
        assertEquals(1, options.count { it.program == 40 })
        val document = ScoreFactory.empty(instrument = imported, nowMs = 1L)
        val selected = options.first { it.program == 40 }
        val modified = SetPartTimbre(document.parts.first().id,
            selected.storedName, selected.program, 2L).apply(document)
        assertEquals(2, modified.parts.first().instrument!!.transposition.soundingMinusWritten)
        ScoreValidator.requireValid(modified)
    }
}
