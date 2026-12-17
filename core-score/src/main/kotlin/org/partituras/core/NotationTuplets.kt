package org.partituras.core

/** Triplet annotations are reconstructed from exact durations, requiring no schema migration.
 * Supports 3:2 of quarter, eighth, sixteenth, and thirty-second, including rests.
 * An incomplete run remains visible while the user is entering its notes. */
data class NotationTripletGroup(val voiceNumber: Int, val eventIds: List<String>,
                                val base: Fraction) {
    init { require(eventIds.isNotEmpty() && eventIds.size <= 3) }
    val complete: Boolean get() = eventIds.size == 3
}

object NotationTuplets {
    fun groups(measure: Measure): List<NotationTripletGroup> {
        val result = mutableListOf<NotationTripletGroup>()
        for (voice in measure.voices) {
            var pending = mutableListOf<ScoreEvent>()
            var previousEnd: Fraction? = null
            var base: Fraction? = null
            fun flush() {
                if (pending.isNotEmpty()) result += NotationTripletGroup(
                    voice.number, pending.map { it.id }, requireNotNull(base))
                pending = mutableListOf()
                previousEnd = null
                base = null
            }
            for (event in voice.events.sortedWith(compareBy<ScoreEvent> { it.at }.thenBy { it.id })) {
                val notation = NotationDurations.ofLength(event.duration)
                if (notation?.triplet != true) {
                    flush()
                    continue
                }
                if (pending.isNotEmpty() && (previousEnd != event.at || base != notation.base)) flush()
                pending += event
                base = notation.base
                previousEnd = event.at + event.duration
                if (pending.size == 3) flush()
            }
            flush()
        }
        return result
    }
}
