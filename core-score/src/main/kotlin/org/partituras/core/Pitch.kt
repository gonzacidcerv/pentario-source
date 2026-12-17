package org.partituras.core

enum class NoteStep(val semitonesFromC: Int, val solfege: String) {
    C(0, "Do"), D(2, "Re"), E(4, "Mi"), F(5, "Fa"),
    G(7, "Sol"), A(9, "La"), B(11, "Si")
}

data class SpelledPitchClass(val step: NoteStep, val alteration: Int = 0) {
    init { require(alteration in -2..2) { "Use explicit semitone alterations (-2..2)" } }
    val pitchClass: Int get() = Math.floorMod(step.semitonesFromC + alteration, 12)
    val spanishName: String get() = step.solfege + when (alteration) {
        -2 -> "♭♭"; -1 -> "♭"; 0 -> ""; 1 -> "♯"; else -> "♯♯"
    }
}

/** Written pitch retains the actual letter and accidental; it is NOT reconstructed from MIDI. */
data class WrittenPitch(val pitchClass: SpelledPitchClass, val octave: Int) {
    init { require(octave in -1..9) { "Unsupported octave" } }
    val chromaticMidi: Int get() = (octave + 1) * 12 +
        pitchClass.step.semitonesFromC + pitchClass.alteration
}

/** MIDI pitch after instrument transposition; independent of written spelling. */
data class ConcertPitch(val midi: Int) {
    init { require(midi in 0..127) { "Concert pitch out of MIDI range" } }
}

/** Sounding semitones minus written semitones: Bb clarinet = -2. */
data class InstrumentTransposition(val soundingMinusWritten: Int = 0) {
    init { require(soundingMinusWritten in -48..48) }
}

data class NotatedPitch(val written: WrittenPitch, val concert: ConcertPitch) {
    companion object {
        fun fromWritten(written: WrittenPitch, instrument: InstrumentTransposition): NotatedPitch =
            NotatedPitch(written, ConcertPitch(written.chromaticMidi + instrument.soundingMinusWritten))
    }
}

enum class Mode { MAJOR, MINOR }

/** The pair (fifths, mode) preserves conventional enharmonic spelling of the tonic. */
data class KeySignature(val fifths: Int, val mode: Mode) {
    init { require(fifths in -7..7) { "A conventional signature has -7..+7 fifths" } }
    val tonic: SpelledPitchClass get() = KeyCatalog.tonic(this)
}

object KeyCatalog {
    private val major = listOf(
        SpelledPitchClass(NoteStep.C, -1), SpelledPitchClass(NoteStep.G, -1),
        SpelledPitchClass(NoteStep.D, -1), SpelledPitchClass(NoteStep.A, -1),
        SpelledPitchClass(NoteStep.E, -1), SpelledPitchClass(NoteStep.B, -1),
        SpelledPitchClass(NoteStep.F), SpelledPitchClass(NoteStep.C),
        SpelledPitchClass(NoteStep.G), SpelledPitchClass(NoteStep.D),
        SpelledPitchClass(NoteStep.A), SpelledPitchClass(NoteStep.E),
        SpelledPitchClass(NoteStep.B), SpelledPitchClass(NoteStep.F, 1),
        SpelledPitchClass(NoteStep.C, 1)
    )
    private val minor = listOf(
        SpelledPitchClass(NoteStep.A, -1), SpelledPitchClass(NoteStep.E, -1),
        SpelledPitchClass(NoteStep.B, -1), SpelledPitchClass(NoteStep.F),
        SpelledPitchClass(NoteStep.C), SpelledPitchClass(NoteStep.G),
        SpelledPitchClass(NoteStep.D), SpelledPitchClass(NoteStep.A),
        SpelledPitchClass(NoteStep.E), SpelledPitchClass(NoteStep.B),
        SpelledPitchClass(NoteStep.F, 1), SpelledPitchClass(NoteStep.C, 1),
        SpelledPitchClass(NoteStep.G, 1), SpelledPitchClass(NoteStep.D, 1),
        SpelledPitchClass(NoteStep.A, 1)
    )

    fun tonic(key: KeySignature): SpelledPitchClass =
        (if (key.mode == Mode.MAJOR) major else minor)[key.fifths + 7]

    fun name(key: KeySignature): String =
        "${tonic(key).spanishName} ${if (key.mode == Mode.MAJOR) "mayor" else "menor"}"

    fun allKeys(): List<KeySignature> = Mode.entries.flatMap { mode ->
        (-7..7).map { KeySignature(it, mode) }
    }
}
