package org.partituras.core

/**
 * Exact, bounded spelling of a duration into figures supported by the score editor.
 * MIDI stores sounding spans, but a sustained note may require several printed figures.
 * Never invent a figure for an unrepresentable fraction or alter sounding time.
 */
object RhythmicDecomposition {
    private val figures: List<Fraction> = buildList {
        NotationDurations.bases.forEach { base ->
            (0..2).forEach { dots -> add(NotationDurations.length(base, dots)) }
        }
        NotationDurations.tripletBases.forEach { base -> add(NotationDurations.tripletLength(base)) }
    }.distinct().sortedDescending()

    /** Each returned piece is a printable note/rest duration; their exact sum is [length]. */
    fun split(length: Fraction): List<Fraction> {
        require(length > Fraction.ZERO) { "La duración debe ser positiva" }
        val direct = NotationDurations.ofLength(length)
        if (direct != null) return listOf(length)
        val pieces = mutableListOf<Fraction>()
        var remaining = length
        while (remaining > Fraction.ZERO) {
            require(pieces.size < 64) { "Duración MIDI demasiado larga para un solo compás" }
            val next = figures.firstOrNull { it <= remaining }
                ?: throw IllegalArgumentException(
                    "El ritmo MIDI ($length) requiere una figura menor que las admitidas; prueba otra cuantización")
            pieces += next
            remaining -= next
        }
        return pieces
    }
}
