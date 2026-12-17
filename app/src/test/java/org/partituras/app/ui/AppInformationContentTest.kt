package org.partituras.app.ui

import org.junit.Assert.*
import org.junit.Test

class AppInformationContentTest {
    @Test fun creditIncludesFullNameAndOriginalSlogan() {
        assertEquals("Gonzalo Cid Cervig\u00f3n", AppInformationContent.author)
        assertEquals("Otra idea de Gonza para un mundo libre y sin anuncios", AppInformationContent.originalCredits)
    }

    @Test fun privacyExplanationIsHonestAndWarnsAboutExternalExports() {
        val all = AppInformationContent.about.joinToString("\n") { it.heading + it.body }
        assertTrue(all.contains("no recopila partituras ni contenido musical"))
        assertTrue(all.contains("sincronización automática"))
        assertTrue(all.contains("proveedor externo"))
        assertTrue(all.contains("dirección IP"))
        assertTrue(all.contains("desinstalar"))
        assertTrue(all.contains("FluidR3Mono"))
        assertTrue(all.contains("MIT"))
    }

    @Test fun instructionsCoverEssentialEditorFlows() {
        val text = AppInformationContent.instructions.joinToString("\n") { it.heading + it.body }
        for (phrase in listOf("Nueva partitura", "Ligadura", "igual", "Muestras", "MIDI", "MusicXML", "ZIP", "PDF")) {
            assertTrue("Missing: $phrase", text.contains(phrase, ignoreCase = true))
        }
        assertEquals(10, AppInformationContent.instructions.size)
        assertEquals(AppInformationContent.instructions.size,
            AppInformationContent.instructions.map { it.heading }.toSet().size)
    }
}
