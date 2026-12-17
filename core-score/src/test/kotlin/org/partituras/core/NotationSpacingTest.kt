package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class NotationSpacingTest {
    @Test fun rapidNotesNearBarlineHaveMinimumSeparation() {
        val onsets = listOf(Fraction.of(13, 4), Fraction.of(7, 2),
            Fraction.of(15, 4), Fraction.of(31, 8))
        val placed = NotationSpacing.positions(onsets, Meter(4, 4), 155f, 450f, 42f)
        val ordered = onsets.map { placed.getValue(it) }
        assertTrue(ordered.zipWithNext().all { (a, b) -> b - a >= 41.99f })
        assertTrue(ordered.first() >= 155f)
        assertTrue(ordered.last() <= 450f)
    }

    @Test fun allStavesShareTheSamePositionForACommonBeat() {
        val m = Meter(5, 4)
        val beat = Fraction.of(1, 2)
        val placed = NotationSpacing.positions(listOf(Fraction.ZERO, beat, Fraction.of(3, 4)),
            m, 155f, 540f, 40f)
        assertEquals(placed.getValue(beat).toDouble(),
            NotationSpacing.xAt(beat.toDouble(), m, 155f, 540f, placed).toDouble(), 0.0001)
    }

    @Test fun cursorsRemainOrderedAndInsideCanvasInSevenEight() {
        val meter = Meter(7, 8)
        val p = NotationSpacing.positions(listOf(Fraction.ZERO, Fraction.of(1, 4),
            Fraction.of(1, 2), Fraction.of(3, 4)), meter, 155f, 400f, 37f)
        val samples = listOf(0.0, 0.25, 0.50, 0.75, 1.0, 2.0, 3.5)
            .map { NotationSpacing.xAt(it, meter, 155f, 400f, p) }
        assertTrue(samples.zipWithNext().all { (a, b) -> b >= a })
        assertTrue(samples.all { it in 155f..400f })
    }

    @Test fun emptyMeasureAndSameTimeAcrossVoicesAreHarmless() {
        val meter = Meter(4, 4)
        assertTrue(NotationSpacing.positions(emptyList(), meter, 155f, 400f, 35f).isEmpty())
        assertEquals(1, NotationSpacing.positions(listOf(Fraction.ZERO, Fraction.ZERO),
            meter, 155f, 400f, 35f).size)
        assertTrue(NotationSpacing.xAt(0.0, meter, 155f, 400f, emptyMap()) > 155f)
    }
}
