package org.partituras.core

/** Offline synthesis families. These remain separate from instrument transposition. */
enum class TimbreFamily {
    PIANO, BELLS, ORGAN, GUITAR, BASS, STRINGS, BRASS, REED, FLUTE, SYNTH, PERCUSSIVE
}

/** A distinct precomputed spectrum and envelope for each timbre shown in the editor.
 * These lightweight patches are synthesised, NOT General MIDI sample instruments.
 * Other MIDI programs fall back to their nearest family without changing their
 * stored GM program or the written/concert pitch relationship.
 */
enum class TimbrePatch(val family: TimbreFamily, val displayName: String, val gmProgram: Int?) {
    PIANO(TimbreFamily.PIANO, "Piano", 0),
    BELLS(TimbreFamily.BELLS, "Campanas", 9),
    ORGAN(TimbreFamily.ORGAN, "Órgano", 19),
    GUITAR(TimbreFamily.GUITAR, "Guitarra", 24),
    BASS(TimbreFamily.BASS, "Bajo", 33),
    VIOLIN(TimbreFamily.STRINGS, "Violín", 40),
    CELLO(TimbreFamily.STRINGS, "Violonchelo", 42),
    TRUMPET(TimbreFamily.BRASS, "Trompeta", 56),
    TROMBONE(TimbreFamily.BRASS, "Trombón", 57),
    SAX(TimbreFamily.REED, "Saxofón", 65),
    CLARINET(TimbreFamily.REED, "Clarinete", 71),
    FLUTE(TimbreFamily.FLUTE, "Flauta", 73),
    SYNTH(TimbreFamily.SYNTH, "Sintetizador", 80),
    PERCUSSIVE(TimbreFamily.PERCUSSIVE, "Percusión sintetizada", null)
}

object InstrumentTimbres {
    /** Single source for the preset selector; no duplicate, inconsistent UI mapping. */
    val selectablePresets: List<TimbrePatch> = TimbrePatch.entries.filter { it.gmProgram != null }

    fun family(programZeroBased: Int): TimbreFamily {
        require(programZeroBased in 0..127) { "Programa MIDI fuera de rango" }
        return when (programZeroBased / 8) {
            0 -> TimbreFamily.PIANO
            1, 13 -> TimbreFamily.BELLS
            2 -> TimbreFamily.ORGAN
            3 -> TimbreFamily.GUITAR
            4 -> TimbreFamily.BASS
            5, 6 -> TimbreFamily.STRINGS
            7 -> TimbreFamily.BRASS
            8 -> TimbreFamily.REED
            9 -> TimbreFamily.FLUTE
            10, 11, 12, 15 -> TimbreFamily.SYNTH
            else -> TimbreFamily.PERCUSSIVE
        }
    }

    fun patch(programZeroBased: Int): TimbrePatch = when (programZeroBased) {
        0 -> TimbrePatch.PIANO
        9 -> TimbrePatch.BELLS
        19 -> TimbrePatch.ORGAN
        24 -> TimbrePatch.GUITAR
        33 -> TimbrePatch.BASS
        40 -> TimbrePatch.VIOLIN
        42 -> TimbrePatch.CELLO
        56 -> TimbrePatch.TRUMPET
        57 -> TimbrePatch.TROMBONE
        65 -> TimbrePatch.SAX
        71 -> TimbrePatch.CLARINET
        73 -> TimbrePatch.FLUTE
        80 -> TimbrePatch.SYNTH
        else -> when (family(programZeroBased)) {
            TimbreFamily.PIANO -> TimbrePatch.PIANO
            TimbreFamily.BELLS -> TimbrePatch.BELLS
            TimbreFamily.ORGAN -> TimbrePatch.ORGAN
            TimbreFamily.GUITAR -> TimbrePatch.GUITAR
            TimbreFamily.BASS -> TimbrePatch.BASS
            TimbreFamily.STRINGS -> TimbrePatch.VIOLIN
            TimbreFamily.BRASS -> TimbrePatch.TRUMPET
            TimbreFamily.REED -> TimbrePatch.SAX
            TimbreFamily.FLUTE -> TimbrePatch.FLUTE
            TimbreFamily.SYNTH -> TimbrePatch.SYNTH
            TimbreFamily.PERCUSSIVE -> TimbrePatch.PERCUSSIVE
        }
    }
}
