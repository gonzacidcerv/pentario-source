package org.partituras.core

/**
 * Staff-independent geometry for chords and two voices. Coordinates are expressed
 * in multiples of the note-head displacement selected by each renderer.
 * Nothing here changes the score, the pitches, or their sounding duration.
 */
data class NotationHeadPlacement(
    val pitchIndex: Int,
    val staffStep: Int,
    /** -1 is left of the stem's normal head, 0 is normal, +1 is right. */
    val headColumn: Int,
    /** Zero is closest to the chord; null means that no accidental is needed. */
    val accidentalColumn: Int?
)

object NotationChordEngraving {
    fun diatonicStep(pitch: NotatedPitch): Int =
        pitch.written.octave * 7 + pitch.written.pitchClass.step.ordinal

    /**
     * Consecutive seconds alternate sides of the stem, regardless of the
     * order in which the user added notes to the chord. Identical staff steps
     * also alternate to avoid covering two distinct spellings.
     *
     * Accidentals receive separate columns when they are closer than four
     * diatonic steps (two staff spaces) to another accidental in that column.
     */
    fun layout(
        pitches: List<NotatedPitch>,
        stemUp: Boolean,
        needsAccidental: Set<Int> = emptySet()
    ): List<NotationHeadPlacement> {
        require(needsAccidental.all { it in pitches.indices })
        if (pitches.isEmpty()) return emptyList()
        val sorted = pitches.indices.sortedWith(
            compareBy<Int> { diatonicStep(pitches[it]) }.thenBy { it }
        )
        val columns = IntArray(pitches.size)
        var previousStep: Int? = null
        var alternate = false
        sorted.forEach { index ->
            val step = diatonicStep(pitches[index])
            alternate = if (previousStep != null && step - previousStep!! <= 1) !alternate else false
            columns[index] = if (alternate) (if (stemUp) -1 else 1) else 0
            previousStep = step
        }
        val accidentalColumns = mutableListOf<MutableList<Int>>()
        val lanes = arrayOfNulls<Int>(pitches.size)
        needsAccidental.sortedWith(
            compareByDescending<Int> { diatonicStep(pitches[it]) }.thenBy { it }
        ).forEach { index ->
            val step = diatonicStep(pitches[index])
            val column = accidentalColumns.indexOfFirst { existing ->
                existing.all { kotlin.math.abs(it - step) >= 4 }
            }.let { if (it >= 0) it else accidentalColumns.size }
            if (column == accidentalColumns.size) accidentalColumns.add(mutableListOf())
            accidentalColumns[column] += step
            lanes[index] = column
        }
        return pitches.indices.map { index ->
            NotationHeadPlacement(index, diatonicStep(pitches[index]), columns[index], lanes[index])
        }
    }

    /** Conservative width reservation across *all voices* at each onset. */
    fun accidentalColumnsNeeded(measure: Measure, key: KeySignature): Int =
        NotationAccidentalEngraving.plan(measure, key).maxColumns

    /** Identify notes of different voices at the same onset and written staff position. */
    fun sharedUnisonIds(voices: List<Voice>): Set<String> =
        sharedUnisonIdsForNotes(voices.flatMap { voice ->
            voice.events.filterIsInstance<ScoreEvent.Note>().map { note -> voice.number to note }
        })

    fun sharedUnisonIdsForNotes(candidates: List<Pair<Int, ScoreEvent.Note>>): Set<String> {
        return candidates.filter { (voice, note) ->
            val steps = note.pitches.map(::diatonicStep).toSet()
            candidates.any { (otherVoice, other) ->
                otherVoice != voice && other.at == note.at &&
                    other.pitches.any { diatonicStep(it) in steps }
            }
        }.map { it.second.id }.toSet()
    }

    /** Separates simultaneous unisons; the original two-voice offset is preserved otherwise. */
    fun voiceOffset(voiceNumber: Int, sharesUnison: Boolean,
                    secondVoiceOffset: Float, extraSpread: Float): Float =
        when (voiceNumber) {
            1 -> if (sharesUnison) -extraSpread else 0f
            2 -> secondVoiceOffset + if (sharesUnison) extraSpread else 0f
            else -> 0f
        }
}
