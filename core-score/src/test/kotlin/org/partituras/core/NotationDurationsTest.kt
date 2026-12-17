package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class NotationDurationsTest {
    @Test fun sixFiguresAndBothDotsResolveExactly() {
        for (base in NotationDurations.bases) for (dots in 0..2) {
            val length = NotationDurations.length(base, dots)
            assertEquals(NotatedDuration(base, dots), NotationDurations.ofLength(length))
        }
        assertEquals(NotatedDuration(Fraction.ONE, 1), NotationDurations.ofLength(Fraction.of(3, 2)))
        assertEquals(NotatedDuration(Fraction.of(2), 2), NotationDurations.ofLength(Fraction.of(7, 2)))
    }

    @Test fun irregularDurationsAreNotMistakenForDottedFigures() {
        assertNull(NotationDurations.ofLength(Fraction.of(5, 4)))
        assertNull(NotationDurations.ofLength(Fraction.of(9, 8)))
        assertNull(NotationDurations.ofLength(Fraction.ZERO))
        assertTrue(runCatching { NotationDurations.length(Fraction.ONE, 3) }.isFailure)
    }
}
