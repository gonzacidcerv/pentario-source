package org.partituras.core

import kotlin.math.abs

/**
 * Choose a conventional written note for a MIDI key without changing the sound.
 * This is ONLY applied when the user enters from the piano, imports MIDI, asks to
 * normalise, or transposes. Existing explicitly spelled notes are never silently
 * reinterpreted while rendering, saving or exporting MusicXML.
 *
 * Chromatic pitches have no unique spelling without harmony. The key signature,
 * requested enharmonic preference and (for transposition) intended scale degree
 * supply deterministic defaults; users can still override the resulting spelling.
 */
object ContextualSpelling {
    private data class Candidate(
        val pitch: WrittenPitch,
        val differenceFromKey: Int,
        val doubleAccidental: Int,
        val orientationPenalty: Int,
        val distanceFromDegree: Int,
        val absoluteAccidental: Int
    )

    fun forMidi(
        midi: Int,
        key: KeySignature,
        preference: EnharmonicPreference = EnharmonicPreference.AUTOMATIC,
        intendedDiatonic: Int? = null
    ): WrittenPitch {
        require(midi in 0..127) { "Altura MIDI fuera de rango" }
        val desiredSign = when (preference) {
            EnharmonicPreference.SHARPS -> 1
            EnharmonicPreference.FLATS -> -1
            EnharmonicPreference.AUTOMATIC -> key.fifths.compareTo(0)
        }
        val candidates = buildList {
            for (octave in -1..9) for (step in NoteStep.entries) for (alteration in -2..2) {
                val pitch = WrittenPitch(SpelledPitchClass(step, alteration), octave)
                if (pitch.chromaticMidi != midi) continue
                val expected = KeyAccidentals.alteration(key, step)
                add(Candidate(
                    pitch = pitch,
                    differenceFromKey = abs(alteration - expected),
                    doubleAccidental = if (abs(alteration) > 1) 1 else 0,
                    orientationPenalty = if (desiredSign != 0 && alteration * desiredSign < 0) 1 else 0,
                    distanceFromDegree = intendedDiatonic?.let { abs(octave * 7 + step.ordinal - it) } ?: 0,
                    absoluteAccidental = abs(alteration)
                ))
            }
        }
        // Never prefer double sharps/flats merely to preserve a diatonic letter.
        // Prefer spellings included in the key signature (e.g. Bb in Bb major).
        // For equally plausible chromatic notes use the key's flat/sharp family.
        return candidates.minWithOrNull(compareBy<Candidate>(
            { it.differenceFromKey },
            { it.doubleAccidental },
            { it.orientationPenalty },
            { it.distanceFromDegree },
            { it.absoluteAccidental },
            { it.pitch.pitchClass.step.ordinal }
        ))?.pitch ?: throw IllegalArgumentException("No se puede escribir MIDI $midi")
    }
}
