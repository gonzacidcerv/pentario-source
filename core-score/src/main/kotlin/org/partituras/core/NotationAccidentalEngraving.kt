package org.partituras.core

import kotlin.math.abs

/**
 * A single accidental plan for all voices of a staff in one measure.
 * Accidental state is shared by voices, but simultaneous notes are evaluated
 * before updating it. This prevents event iteration order from changing the
 * printed score. The result is engraving-only and does not change note pitch.
 */
data class NotationAccidentalPlan(
    val columnsByEvent: Map<String, List<Int?>>,
    val maxColumns: Int,
    /** Largest number of overlapping accidental lanes required at each onset. */
    val columnsAtOnset: Map<Fraction, Int> = emptyMap()
) {
    fun column(eventId: String, pitchIndex: Int): Int? =
        columnsByEvent[eventId]?.getOrNull(pitchIndex)
}

object NotationAccidentalEngraving {
    private data class Candidate(
        val voice: Int,
        val note: ScoreEvent.Note,
        val index: Int
    ) {
        val pitch: NotatedPitch get() = note.pitches[index]
        val position: Pair<NoteStep, Int> get() =
            pitch.written.pitchClass.step to pitch.written.octave
        val alteration: Int get() = pitch.written.pitchClass.alteration
        val staffStep: Int get() = NotationChordEngraving.diatonicStep(pitch)
    }

    fun plan(measure: Measure, key: KeySignature): NotationAccidentalPlan =
        planEvents(measure.voices.flatMap { v -> v.events.map { v.number to it } }, key)

    fun planEvents(events: List<Pair<Int, ScoreEvent>>, key: KeySignature): NotationAccidentalPlan {
        val notes = events.mapNotNull { (voice, event) ->
            (event as? ScoreEvent.Note)?.let { voice to it }
        }
        val columns = notes.associate { (_, note) ->
            note.id to MutableList<Int?>(note.pitches.size) { null }
        }.toMutableMap()
        val current = mutableMapOf<Pair<NoteStep, Int>, Int>()
        // Two different spellings at the same staff position leave its later
        // accidental context ambiguous; force an explicit sign on the next beat.
        val forceNext = mutableSetOf<Pair<NoteStep, Int>>()
        var maximum = 0
        val columnsAtOnset = mutableMapOf<Fraction, Int>()
        notes.groupBy { it.second.at }.toSortedMap().forEach { (beat, atOnset) ->
            val candidates = atOnset.flatMap { (voice, note) ->
                note.pitches.indices.map { index -> Candidate(voice, note, index) }
            }
            val alterations = candidates.groupBy { it.position }.mapValues { (_, entries) ->
                entries.map { it.alteration }.toSet()
            }
            val needed = candidates.filter { candidate ->
                val position = candidate.position
                val expected = current[position] ?:
                    KeyAccidentals.alteration(key, position.first)
                candidate.alteration != expected || position in forceNext ||
                    alterations.getValue(position).size > 1
            }
            // Identical spellings at the same onset in two voices share one
            // glyph. Different alterations at the same written step do not.
            val unique = needed.sortedWith(compareBy<Candidate> { it.voice }
                .thenBy { it.note.id }.thenBy { it.index })
                .distinctBy { it.position to it.alteration }
                .sortedWith(compareByDescending<Candidate> { it.staffStep }
                    .thenBy { it.voice }.thenBy { it.note.id }.thenBy { it.index })
            val lanes = mutableListOf<MutableList<Int>>()
            unique.forEach { candidate ->
                val lane = lanes.indexOfFirst { existing ->
                    existing.all { abs(it - candidate.staffStep) >= 4 }
                }.let { if (it >= 0) it else lanes.size }
                if (lane == lanes.size) lanes.add(mutableListOf())
                lanes[lane] += candidate.staffStep
                columns.getValue(candidate.note.id)[candidate.index] = lane
            }
            maximum = maxOf(maximum, lanes.size)
            columnsAtOnset[beat] = lanes.size
            alterations.forEach { (position, values) ->
                if (values.size == 1) {
                    current[position] = values.single()
                    forceNext.remove(position)
                } else {
                    current.remove(position)
                    forceNext.add(position)
                }
            }
        }
        return NotationAccidentalPlan(columns.mapValues { it.value.toList() }, maximum,
            columnsAtOnset.toMap())
    }
}
