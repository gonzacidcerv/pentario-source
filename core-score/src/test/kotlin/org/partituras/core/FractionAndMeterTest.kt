package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class FractionAndMeterTest {
    @Test fun exactMeterIncludingFiveFour() {
        assertEquals(Fraction.of(5), Meter(5, 4).quarterNoteLength)
        assertEquals(Fraction.of(7, 2), Meter(7, 8).quarterNoteLength)
        assertEquals(Fraction.of(9, 2), Meter(9, 8).quarterNoteLength)
        assertEquals(Fraction.of(3), Meter(6, 8).quarterNoteLength)
        assertEquals("5/4", Meter(5, 4).toString())
    }

    @Test fun exactArithmeticNoRounding() {
        assertEquals(Fraction.of(1, 2), Fraction.of(1, 4) + Fraction.of(1, 4))
        assertEquals(Fraction.of(3, 4), Fraction.of(1, 2) + Fraction.of(1, 4))
        assertEquals(Fraction.of(1, 8), Fraction.of(1, 2) * Fraction.of(1, 4))
        assertEquals(Fraction.of(1, 3), Fraction.of(2, 6))
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectNonBinaryDenominator() { Meter(5, 3) }
}
