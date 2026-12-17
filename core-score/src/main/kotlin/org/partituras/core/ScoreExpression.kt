package org.partituras.core

/** Shared performance model for PCM and MIDI; no external samples required. */
object ScoreExpression {
    const val DEFAULT_VELOCITY = 90

    fun velocity(mark: DynamicMark?, articulations: Set<NoteArticulation>): Int {
        val base = mark?.midiVelocity ?: DEFAULT_VELOCITY
        return (base + if (NoteArticulation.ACCENT in articulations) 15 else 0).coerceIn(1, 127)
    }

    /** A note's notated duration does not change; only its sounding gate does.
     * Tied segments are never shortened, so a sustained phrase remains continuous. */
    fun gate(note: ScoreEvent.Note): Double = when {
        note.tiedFromPrevious || note.tiedToNext -> 1.0
        NoteArticulation.STACCATO in note.articulations -> 0.50
        NoteArticulation.TENUTO in note.articulations -> 0.97
        else -> 1.0
    }
}

/** One undoable operation edits a chord/event without modifying its pitches or rhythms. */
data class ChangeNoteExpression(
    val eventId: String,
    val articulations: Set<NoteArticulation>,
    val dynamic: DynamicMark?,
    val atEpochMs: Long
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        require(NoteArticulation.STACCATO !in articulations || NoteArticulation.TENUTO !in articulations) {
            "Staccato y tenuto no se pueden aplicar simultáneamente"
        }
        val staffId = ScoreStaffTargets.staffIdOfEvent(current, eventId)
        var found = false
        val result = ScoreStaffTargets.withStaff(current, staffId) { staff ->
            staff.copy(measures = staff.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.map { event ->
                        if (event.id != eventId) event else {
                            require(event is ScoreEvent.Note) { "La expresión solo se aplica a notas" }
                            found = true
                            event.copy(articulations = articulations, dynamic = dynamic)
                        }
                    })
                })
            })
        }
        require(found)
        return result.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}
