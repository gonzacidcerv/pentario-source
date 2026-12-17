package org.partituras.core

import kotlin.math.abs
import kotlin.math.roundToInt

/** A valid and precisely quantized touch-to-write target, independent of Android UI. */
data class StaffTouchTarget(val at: Fraction, val pitch: WrittenPitch)

/**
 * Converts a touch on a staff into an editable pitch and an empty rhythmic slot.
 * It NEVER overwrites an existing event. The existing InsertAtGap command remains
 * the authority that validates the placement and adds a single undoable note.
 */
object ScoreTouchEditing {
    private val sharpOrder = listOf(NoteStep.F, NoteStep.C, NoteStep.G, NoteStep.D, NoteStep.A, NoteStep.E, NoteStep.B)
    private val flatOrder = listOf(NoteStep.B, NoteStep.E, NoteStep.A, NoteStep.D, NoteStep.G, NoteStep.C, NoteStep.F)

    /** Map staff half-spaces to written notes; key signature determines the natural alteration. */
    fun pitchAt(y: Float, top: Float, space: Float, clef: Clef, key: KeySignature): WrittenPitch? {
        if (!y.isFinite() || !top.isFinite() || !space.isFinite() || space <= 0f) return null
        val bottom = top + 4f * space
        // Support a modest number of ledger lines, but do not insert on labels or controls.
        if (y < top - 4f * space || y > bottom + 4f * space) return null
        val bottomStep = when (clef) {
            Clef.TREBLE -> 4 * 7 + NoteStep.E.ordinal
            Clef.BASS -> 2 * 7 + NoteStep.G.ordinal
            Clef.ALTO -> 3 * 7 + NoteStep.F.ordinal
        }
        val diatonic = bottomStep + ((bottom - y) * 2f / space).roundToInt()
        val step = NoteStep.entries[Math.floorMod(diatonic, 7)]
        val octave = Math.floorDiv(diatonic, 7)
        if (octave !in -1..9) return null
        val alteration = if (key.fifths > 0 && step in sharpOrder.take(key.fifths)) 1
            else if (key.fifths < 0 && step in flatOrder.take(-key.fifths)) -1 else 0
        return WrittenPitch(SpelledPitchClass(step, alteration), octave)
    }

    /**
     * Choose the closest rhythmically quantized position that fits entirely in a vacant gap.
     * For dotted figures the denominator of the chosen duration provides the subdivision.
     * User taps in occupied intervals must not overwrite those notes or move later music.
     */
    fun at(
        x: Float, y: Float, left: Float, right: Float, top: Float, space: Float,
        clef: Clef, key: KeySignature, meter: Meter, duration: Fraction,
        onsets: Collection<Fraction>, gaps: List<EntryGap>
    ): StaffTouchTarget? {
        if (!x.isFinite() || !y.isFinite() || !left.isFinite() || !right.isFinite() || right <= left) return null
        if (x < left - 12f || x > right + 12f || duration <= Fraction.ZERO || gaps.isEmpty()) return null
        val pitch = pitchAt(y, top, space, clef, key) ?: return null
        val meterLength = meter.quarterNoteLength
        val denominator = duration.denominator.coerceIn(1L, 16L)
        val grid = Fraction.of(1, denominator)
        val points = linkedSetOf<Fraction>()
        // Both conventional bar-aligned positions and starts of existing gaps.
        // Gap-relative points allow picking up material imported off the usual grid.
        for (gap in gaps) {
            if (gap.start < Fraction.ZERO || gap.start + gap.length > meterLength) continue
            val end = gap.start + gap.length
            points += gap.start
            var at = Fraction.ZERO
            var steps = 0
            while (at + duration <= meterLength && steps++ < 4096) {
                if (at >= gap.start && at + duration <= end) points += at
                at += grid
            }
            at = gap.start + grid
            steps = 0
            while (at + duration <= end && steps++ < 4096) {
                points += at
                at += grid
            }
        }
        // Minimum distance measured on the SAME notation axis the score uses on screen.
        val axis = NotationSpacing.positions(onsets, meter, left, right, 0f)
        val nearest = points.filter { candidate ->
            gaps.any { candidate >= it.start && candidate + duration <= it.start + it.length }
        }.minByOrNull { candidate -> abs(NotationSpacing.xAt(candidate.toDouble(), meter, left, right, axis) - x) }
            ?: return null
        // Do not jump to another vacant interval if the user touched an occupied pulse.
        val snappedX = NotationSpacing.xAt(nearest.toDouble(), meter, left, right, axis)
        val gridPixels = (right - left) * (grid.toDouble() / meterLength.toDouble()).toFloat()
        val maxDistance = (gridPixels * 0.7f).coerceIn(18f, 60f)
        if (abs(snappedX - x) > maxDistance) return null
        return StaffTouchTarget(nearest, pitch)
    }
}
