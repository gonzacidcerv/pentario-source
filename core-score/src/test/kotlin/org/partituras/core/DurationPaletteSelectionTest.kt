package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class DurationPaletteSelectionTest {
    @Test fun allNineOptionsMapToSixReadableFigures() {
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 2, 3, 4),
            (0 until 9).map { DurationPaletteSelection.regularIndex(it) })
    }

    @Test fun tripletTogglesOnlyForSupportedLengths() {
        assertEquals(6, DurationPaletteSelection.toggleTriplet(2))
        assertEquals(2, DurationPaletteSelection.toggleTriplet(6))
        assertEquals(7, DurationPaletteSelection.toggleTriplet(3))
        assertEquals(3, DurationPaletteSelection.toggleTriplet(7))
        assertEquals(8, DurationPaletteSelection.toggleTriplet(4))
        assertEquals(4, DurationPaletteSelection.toggleTriplet(8))
        for (index in listOf(0, 1, 5)) {
            assertTrue(!DurationPaletteSelection.tripletAvailable(index))
            assertEquals(index, DurationPaletteSelection.toggleTriplet(index))
        }
    }

    @Test fun switchingToAnotherFigureKeepsTripletsOnlyWhereApplicable() {
        assertEquals(7, DurationPaletteSelection.chooseFigure(6, 3))
        assertEquals(8, DurationPaletteSelection.chooseFigure(7, 4))
        assertEquals(6, DurationPaletteSelection.chooseFigure(6, 2))
        assertEquals(0, DurationPaletteSelection.chooseFigure(8, 0))
        assertEquals(5, DurationPaletteSelection.chooseFigure(7, 5))
        assertEquals(4, DurationPaletteSelection.chooseFigure(2, 4))
    }

    @Test fun invalidOptionIsNeverSilentlyAccepted() {
        assertTrue(runCatching { DurationPaletteSelection.regularIndex(-1) }.isFailure)
        assertTrue(runCatching { DurationPaletteSelection.regularIndex(9) }.isFailure)
        assertTrue(runCatching { DurationPaletteSelection.chooseFigure(2, 6) }.isFailure)
    }
}
