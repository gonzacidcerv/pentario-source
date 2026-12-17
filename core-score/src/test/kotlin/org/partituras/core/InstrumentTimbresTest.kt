package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class InstrumentTimbresTest {
    @Test fun allEditorPresetsHaveDistinctProgramsAndPatches() {
        val entries = InstrumentTimbres.selectablePresets
        assertEquals(13, entries.size)
        assertEquals(entries.size, entries.map { it.gmProgram }.distinct().size)
        assertEquals(entries.size, entries.map { InstrumentTimbres.patch(it.gmProgram!!) }.distinct().size)
        entries.forEach { assertEquals(it, InstrumentTimbres.patch(it.gmProgram!!)) }
        assertEquals(TimbrePatch.VIOLIN, InstrumentTimbres.patch(40))
        assertEquals(TimbrePatch.CELLO, InstrumentTimbres.patch(42))
        assertEquals(TimbrePatch.TRUMPET, InstrumentTimbres.patch(56))
        assertEquals(TimbrePatch.TROMBONE, InstrumentTimbres.patch(57))
        assertEquals(TimbrePatch.SAX, InstrumentTimbres.patch(65))
        assertEquals(TimbrePatch.CLARINET, InstrumentTimbres.patch(71))
    }

    @Test fun allGeneralMidiProgramsHaveValidCompatibleFallback() {
        for (program in 0..127) {
            assertEquals(InstrumentTimbres.family(program), InstrumentTimbres.patch(program).family)
        }
        assertTrue(runCatching { InstrumentTimbres.patch(-1) }.isFailure)
        assertTrue(runCatching { InstrumentTimbres.patch(128) }.isFailure)
    }
}
