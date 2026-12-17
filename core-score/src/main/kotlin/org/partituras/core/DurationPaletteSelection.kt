package org.partituras.core

/**
 * Editor toolbar selection model. A standard figure is one of indices 0..5
 * (whole, half, quarter, eighth, sixteenth, thirty-second); triplet variants
 * live at indices 6..8 (quarter/eighth/sixteenth, 3:2).
 *
 * Kept independent of Android so touch-toolbar transitions can be regression tested.
 */
object DurationPaletteSelection {
    const val NORMAL_FIGURES = 6
    const val ALL_OPTIONS = 9

    fun regularIndex(optionIndex: Int): Int {
        require(optionIndex in 0 until ALL_OPTIONS) { "Figura desconocida" }
        return when (optionIndex) {
            6 -> 2
            7 -> 3
            8 -> 4
            else -> optionIndex
        }
    }

    fun isTriplet(optionIndex: Int): Boolean = optionIndex in 6..8

    fun tripletAvailable(optionIndex: Int): Boolean = regularIndex(optionIndex) in 2..4

    /** Keep 3:2 when changing to another eligible figure, otherwise return to normal notation. */
    fun chooseFigure(optionIndex: Int, regularFigureIndex: Int): Int {
        require(regularFigureIndex in 0 until NORMAL_FIGURES) { "Figura desconocida" }
        return if (isTriplet(optionIndex) && regularFigureIndex in 2..4)
            regularFigureIndex + 4 else regularFigureIndex
    }

    /** Toggle a 3:2 duration only for the three supported figure values. */
    fun toggleTriplet(optionIndex: Int): Int {
        val regular = regularIndex(optionIndex)
        return if (regular in 2..4) {
            if (isTriplet(optionIndex)) regular else regular + 4
        } else optionIndex
    }
}
