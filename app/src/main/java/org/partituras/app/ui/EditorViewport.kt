package org.partituras.app.ui

/** UI-only layout decisions. No music, persistence or audio state is changed. */
internal data class EditorViewport(
    val splitWorkspace: Boolean,
    val sidebarWidthDp: Int,
    val whiteKeyWidthDp: Int,
    val keyboardHeightDp: Int
) {
    companion object {
        fun forWindow(widthDp: Int, heightDp: Int): EditorViewport {
            require(widthDp > 0 && heightDp > 0)
            val split = widthDp >= 760 && heightDp >= 480
            return EditorViewport(
                splitWorkspace = split,
                sidebarWidthDp = if (widthDp >= 1100) 308 else 278,
                whiteKeyWidthDp = if (widthDp < 600) 44 else 50,
                keyboardHeightDp = if (heightDp < 620) 112 else if (widthDp < 600) 126 else 148
            )
        }
    }
}

/** Standard 88-key piano: A0 through C8 (52 white and 36 black keys). */
internal object PianoViewport {
    const val OCTAVES = 7  // complete C1-B7 octaves between the two edge groups
    const val WHITE_PER_OCTAVE = 7
    const val BLACK_PER_OCTAVE = 5
    const val LEADING_WHITE_KEYS = 2  // A0 and B0
    const val TRAILING_WHITE_KEYS = 1 // C8
    const val LEADING_BLACK_KEYS = 1  // A#0
    const val LOWEST_MIDI = 21
    const val HIGHEST_MIDI = 108
    const val WHITE_KEYS = LEADING_WHITE_KEYS + OCTAVES * WHITE_PER_OCTAVE + TRAILING_WHITE_KEYS
    const val BLACK_KEYS = LEADING_BLACK_KEYS + OCTAVES * BLACK_PER_OCTAVE
    const val TOTAL_KEYS = WHITE_KEYS + BLACK_KEYS

    /** Centers a C1-C7 octave while accounting for the low and high end keys. */
    fun targetPx(octave: Int, viewportPx: Int, whiteKeyPx: Int): Int {
        require(viewportPx > 0 && whiteKeyPx > 0)
        val octaveIndex = (octave.coerceIn(1, OCTAVES) - 1)
        val octaveWidth = WHITE_PER_OCTAVE.toLong() * whiteKeyPx
        val center = (LEADING_WHITE_KEYS.toLong() * whiteKeyPx +
            octaveIndex * octaveWidth + octaveWidth / 2) - viewportPx / 2
        val end = (WHITE_KEYS.toLong() * whiteKeyPx - viewportPx).coerceAtLeast(0)
        return center.coerceIn(0L, end).toInt()
    }

    /** Returns the C1-C7 octave at the centre, even when A0-B0 or C8 is visible. */
    fun centreOctave(scrollPx: Int, viewportPx: Int, whiteKeyPx: Int): Int {
        require(viewportPx > 0 && whiteKeyPx > 0)
        val centre = scrollPx.toLong().coerceAtLeast(0) + viewportPx / 2 -
            LEADING_WHITE_KEYS.toLong() * whiteKeyPx
        return (centre / (WHITE_PER_OCTAVE.toLong() * whiteKeyPx) + 1L)
            .coerceIn(1L, OCTAVES.toLong()).toInt()
    }
}
