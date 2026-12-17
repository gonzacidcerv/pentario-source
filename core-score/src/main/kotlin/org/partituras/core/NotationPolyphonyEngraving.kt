package org.partituras.core

import kotlin.math.abs

/**
 * Pure, staff-size-independent positions used by both the Android editor and PDF.
 * Y is measured in STAFF SPACES from the top line, not in screen pixels.
 * Changing these plans never changes sounding notes or the native score schema.
 */
object NotationPolyphonyEngraving {
    private fun staffBottom(clef: Clef): Int = when (clef) {
        Clef.TREBLE -> 4 * 7 + NoteStep.E.ordinal
        Clef.BASS -> 2 * 7 + NoteStep.G.ordinal
        Clef.ALTO -> 3 * 7 + NoteStep.F.ordinal
    }

    fun headYSpaces(pitch: NotatedPitch, clef: Clef): Float {
        val step = NotationChordEngraving.diatonicStep(pitch)
        return 4f - (step - staffBottom(clef)) / 2f
    }

    /**
     * Put opposing-voice rests above/below the centre and move them away from
     * notes at the same onset. Unlike a constant vertical offset, this works
     * for unisons, chords and both treble/bass/alto clefs.
     *
     * Only other-voice events AT THE SAME ONSET can collide horizontally with
     * the rest glyph. A held note starting on another beat has a different X.
     */
    fun restYSpaces(rest: ScoreEvent.Rest, voiceNumber: Int,
                    events: List<Pair<Int, ScoreEvent>>, clef: Clef): Float {
        // Whole rests hang from the second staff line; half rests sit on the
        // centre line. Other symbols are centred about the middle of the staff.
        val base = NotationDurations.ofLength(rest.duration)?.base ?: rest.duration
        val defaultY = if (base >= Fraction.of(4)) 1f else 2f
        val polyphonic = events.any { (voice, event) -> voice != voiceNumber && event.at == rest.at }
        if (!polyphonic) return defaultY
        val candidates = if (voiceNumber == 1) {
            if (base >= Fraction.of(4)) listOf(1f, 0f, -1f, -2f, 2f, 3f)
            else listOf(1.5f, 0.5f, -0.5f, -1.5f, 2.5f, 3.5f)
        } else {
            listOf(3.0f, 4.0f, 5.0f, 6.0f, 2.0f, 1.0f)
        }
        val occupiedYs = events.asSequence()
            .filter { (voice, event) -> voice != voiceNumber && event.at == rest.at }
            .flatMap { (_, event) ->
                when (event) {
                    is ScoreEvent.Note -> event.pitches.asSequence().map { headYSpaces(it, clef) }
                    is ScoreEvent.Rest -> sequenceOf(if (voiceNumber == 1) 3.0f else 1.5f)
                }
            }.toList()
        // Rest symbols are wider/taller than a note head, so reserve a staff space.
        return candidates.firstOrNull { candidate ->
            occupiedYs.all { abs(it - candidate) >= 1.0f }
        } ?: candidates.maxByOrNull { candidate ->
            occupiedYs.minOfOrNull { abs(it - candidate) } ?: Float.MAX_VALUE
        } ?: defaultY
    }

    /**
     * A tie curves away from the stem; add clearance if a chord tone one or
     * two diatonic steps away is on the bend side (seconds and thirds).
     */
    fun tieOffsetSpaces(note: ScoreEvent.Note, pitchIndex: Int, voiceNumber: Int): Float {
        require(pitchIndex in note.pitches.indices)
        val step = NotationChordEngraving.diatonicStep(note.pitches[pitchIndex])
        val bendDown = voiceNumber == 1
        val cramped = note.pitches.indices.any { otherIndex ->
            if (otherIndex == pitchIndex) false else {
                val diff = NotationChordEngraving.diatonicStep(note.pitches[otherIndex]) - step
                if (bendDown) diff in -2..-1 else diff in 1..2
            }
        }
        val magnitude = if (cramped) 0.80f else 0.50f
        return if (bendDown) magnitude else -magnitude
    }
}
