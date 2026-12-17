package org.partituras.core

/** Notation is in quarter-note units; do not infer a dot from an arbitrary fraction. */
data class NotatedDuration(val base: Fraction, val dots: Int,
                           val triplet: Boolean = false) {
    init {
        require(dots in 0..2)
        require(!triplet || dots == 0) { "Los tresillos básicos no llevan puntillo" }
    }
}

object NotationDurations {
    val bases = listOf(
        Fraction.of(4), Fraction.of(2), Fraction.ONE,
        Fraction.of(1, 2), Fraction.of(1, 4), Fraction.of(1, 8)
    )

    fun length(base: Fraction, dots: Int): Fraction = when (dots) {
        0 -> base
        1 -> base * Fraction.of(3, 2)
        2 -> base * Fraction.of(7, 4)
        else -> throw IllegalArgumentException("Solo se admiten cero, uno o dos puntillos")
    }

    /** Three in the time of two, written as conventional quarter/eighth/sixteenth/32nd notes. */
    val tripletBases = listOf(Fraction.ONE, Fraction.of(1, 2),
        Fraction.of(1, 4), Fraction.of(1, 8))

    fun tripletLength(base: Fraction): Fraction {
        require(base in tripletBases) { "Figura de tresillo no admitida" }
        return base * Fraction.of(2, 3)
    }

    /** Exact matching: a triplet is never mistaken for a dotted or ordinary figure. */
    fun ofLength(duration: Fraction): NotatedDuration? =
        bases.asSequence().flatMap { base ->
            (0..2).asSequence().map { dots -> NotatedDuration(base, dots) }
        }.firstOrNull { length(it.base, it.dots) == duration }
            ?: tripletBases.firstOrNull { tripletLength(it) == duration }
                ?.let { NotatedDuration(it, 0, triplet = true) }
}
