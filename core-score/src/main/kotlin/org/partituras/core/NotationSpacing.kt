package org.partituras.core

/**
 * Pixel-independent-of-Android horizontal placement for a single measure.
 * It preserves musical time order and prevents short rhythmic values from
 * collapsing on top of one another. All staves of a system share one onset set.
 */
object NotationSpacing {
    fun positions(
        onsets: Collection<Fraction>, meter: Meter, left: Float, right: Float,
        minimumGap: Float,
        /** Space to the LEFT of each later onset for its accidental columns. */
        accidentalClearance: Map<Fraction, Float> = emptyMap()
    ): Map<Fraction, Float> {
        require(right > left && minimumGap >= 0f)
        val moments = onsets.filter { it >= Fraction.ZERO && it < meter.quarterNoteLength }
            .distinct().sorted()
        if (moments.isEmpty()) return emptyMap()
        val length = meter.quarterNoteLength.toDouble()
        val width = right - left
        val desiredGaps = moments.indices.map { index ->
            if (index == 0) 0f
            else maxOf(minimumGap, accidentalClearance[moments[index]] ?: 0f)
        }
        val wantedTotal = desiredGaps.sum()
        val compression = if (wantedTotal <= width) 1f else width / wantedTotal
        val placed = moments.map { at ->
            left + width * (0.035f + 0.93f * (at.toDouble() / length).toFloat())
        }.toMutableList()
        for (i in 1 until placed.size) {
            placed[i] = maxOf(placed[i], placed[i - 1] + desiredGaps[i] * compression)
        }
        if (placed.last() > right) {
            placed[placed.lastIndex] = right
            for (i in placed.lastIndex - 1 downTo 0) {
                placed[i] = minOf(placed[i], placed[i + 1] - desiredGaps[i + 1] * compression)
            }
        }
        return moments.indices.associate { moments[it] to placed[it] }
    }

    /** The playback cursor also follows spacing adjustments, not a second time axis. */
    fun xAt(beat: Double, meter: Meter, left: Float, right: Float,
            positions: Map<Fraction, Float>): Float {
        val length = meter.quarterNoteLength.toDouble()
        val at = beat.coerceIn(0.0, length)
        val base = left + (right - left) * (0.035 + 0.93 * at / length).toFloat()
        if (positions.isEmpty()) return base
        val entries = positions.entries.sortedBy { it.key }
        val leftAnchor = left + (right - left) * 0.035f
        val rightAnchor = left + (right - left) * 0.965f
        var prevTime = 0.0
        var prevX = minOf(leftAnchor, entries.first().value)
        for ((time, pointX) in entries) {
            val nextTime = time.toDouble()
            if (at <= nextTime) {
                if (nextTime <= prevTime) return pointX
                val ratio = ((at - prevTime) / (nextTime - prevTime)).toFloat()
                return prevX + (pointX - prevX) * ratio
            }
            prevTime = nextTime
            prevX = pointX
        }
        if (at <= prevTime) return prevX
        val ratio = ((at - prevTime) / (length - prevTime)).toFloat().coerceIn(0f, 1f)
        return prevX + (maxOf(prevX, rightAnchor) - prevX) * ratio
    }
}
