package org.partituras.core

/** A beamed run of adjacent notes, wholly inside one notated beat, in one voice. */
data class NotationBeamGroup(
    val voiceNumber: Int,
    val noteIds: List<String>,
    /** Beam levels for each note: eighth=1, sixteenth=2, thirty-second=3. */
    val levels: List<Int>
) {
    init {
        require(noteIds.size >= 2 && noteIds.size == levels.size)
        require(levels.all { it in 1..3 })
    }
}

/**
 * Deterministic engraving groups, kept separate from sounding rhythm and from the
 * serialized score. Irregular meters use a documented default grouping rather
 * than silently changing the time signature. Future versions may customize it.
 */
object NotationBeams {
    fun beamLevel(duration: Fraction): Int {
        val base = NotationDurations.ofLength(duration)?.base ?: return 0
        return when (base) {
            Fraction.of(1, 2) -> 1
            Fraction.of(1, 4) -> 2
            Fraction.of(1, 8) -> 3
            else -> 0
        }
    }

    /** Exact beat-group lengths expressed in quarter notes. */
    fun beatGroups(meter: Meter): List<Fraction> {
        val numerator = meter.numerator
        val denominator = meter.denominator
        val unit = Fraction.of(4, denominator.toLong())
        val counts: List<Int> = when {
            denominator == 8 && numerator == 5 -> listOf(3, 2)
            denominator == 8 && numerator == 7 -> listOf(2, 2, 3)
            denominator == 8 && numerator >= 6 && numerator % 3 == 0 -> List(numerator / 3) { 3 }
            denominator == 8 && numerator == 3 -> listOf(3)
            denominator == 8 -> List(numerator / 2) { 2 } + if (numerator % 2 == 1) listOf(1) else emptyList()
            denominator == 16 && numerator == 5 -> listOf(2, 3)
            denominator == 16 && numerator == 7 -> listOf(2, 2, 3)
            denominator == 16 -> List(numerator / 4) { 4 } +
                if (numerator % 4 != 0) listOf(numerator % 4) else emptyList()
            else -> List(numerator) { 1 }
        }
        return counts.map { unit * Fraction.of(it.toLong()) }
    }

    /** Returns contiguous runs. An intervening rest, gap, or beat boundary breaks the beam. */
    fun groups(measure: Measure, meter: Meter): List<NotationBeamGroup> {
        val ranges = mutableListOf<Pair<Fraction, Fraction>>()
        var cursor = Fraction.ZERO
        beatGroups(meter).forEach { length ->
            val next = cursor + length
            ranges += cursor to next
            cursor = next
        }
        val result = mutableListOf<NotationBeamGroup>()
        measure.voices.forEach { voice ->
            val pending = mutableListOf<ScoreEvent.Note>()
            val pendingLevels = mutableListOf<Int>()
            var previousEnd: Fraction? = null
            var previousRange: Int? = null
            fun flush() {
                if (pending.size >= 2) result += NotationBeamGroup(
                    voice.number, pending.map { it.id }, pendingLevels.toList())
                pending.clear()
                pendingLevels.clear()
                previousEnd = null
                previousRange = null
            }
            voice.events.sortedWith(compareBy<ScoreEvent> { it.at }.thenBy { it.id }).forEach { event ->
                val level = beamLevel(event.duration)
                val range = ranges.indexOfFirst { (start, end) ->
                    event.at >= start && event.at < end && event.at + event.duration <= end
                }
                if (event !is ScoreEvent.Note || level == 0 || range < 0) {
                    flush()
                } else {
                    if (pending.isNotEmpty() && (previousEnd != event.at || previousRange != range)) flush()
                    pending += event
                    pendingLevels += level
                    previousEnd = event.at + event.duration
                    previousRange = range
                }
            }
            flush()
        }
        return result
    }
}
