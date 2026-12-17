package org.partituras.core

import kotlin.math.roundToInt

/**
 * Map a one-finger vertical drag to a chromatic pitch change. Coordinates are
 * visual pixels, not staff lines: one step ALWAYS represents one semitone.
 * Nothing is written to a score until the pointer is released successfully.
 */
object ScorePitchDrag {
    const val LOWEST_MIDI = 21  // A0
    const val HIGHEST_MIDI = 108 // C8

    fun semitones(startMidi: Int, verticalDistancePx: Float, pixelsPerSemitone: Float): Int {
        require(startMidi in 0..127)
        require(pixelsPerSemitone.isFinite() && pixelsPerSemitone > 0f)
        if (!verticalDistancePx.isFinite()) return 0
        val requested = (-verticalDistancePx / pixelsPerSemitone).roundToInt()
        // Scores imported from MIDI can contain pitches beyond the piano range.
        // Never teleport such a pitch just because the user touches it.
        val minMidi = minOf(LOWEST_MIDI, startMidi)
        val maxMidi = maxOf(HIGHEST_MIDI, startMidi)
        return requested.coerceIn(minMidi - startMidi, maxMidi - startMidi)
    }

    fun preview(original: WrittenPitch, distancePx: Float, pixelsPerSemitone: Float,
                key: KeySignature): WrittenPitch {
        val offset = semitones(original.chromaticMidi, distancePx, pixelsPerSemitone)
        return if (offset == 0) original
            else ContextualSpelling.forMidi(original.chromaticMidi + offset, key)
    }
}
