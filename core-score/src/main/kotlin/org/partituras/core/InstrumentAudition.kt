package org.partituras.core

/**
 * A/B preview in the actual tessitura of each instrument rather than always
 * playing middle C and G. No score or stored instrument is changed by a preview.
 * Fixed note pairs keep recordings and wavetable mode directly comparable.
 */
object InstrumentAudition {
    fun notesFor(programZeroBased: Int): Pair<Int, Int> {
        require(programZeroBased in 0..127) { "Programa MIDI fuera de rango" }
        return when (InstrumentTimbres.patch(programZeroBased)) {
            TimbrePatch.BELLS -> 72 to 79  // C5 -> G5
            TimbrePatch.GUITAR -> 52 to 59 // E3 -> B3
            TimbrePatch.BASS -> 40 to 47   // E2 -> B2
            TimbrePatch.VIOLIN -> 64 to 71 // E4 -> B4
            TimbrePatch.CELLO -> 48 to 55  // C3 -> G3
            TimbrePatch.TROMBONE -> 48 to 55
            TimbrePatch.SAX -> 57 to 64    // A3 -> E4
            TimbrePatch.FLUTE -> 72 to 79
            else -> 60 to 67              // C4 -> G4
        }
    }

    fun planFor(programZeroBased: Int): PlaybackPlan {
        val (first, second) = notesFor(programZeroBased)
        return PlaybackPlan(listOf(
            ScheduledNote(first, 0.0, 0.48, "timbre-1", 1, programZeroBased, 105),
            ScheduledNote(second, 0.56, 0.38, "timbre-2", 1, programZeroBased, 98)
        ), emptyList(), 1.0)
    }
}
