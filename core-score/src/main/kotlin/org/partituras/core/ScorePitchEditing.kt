package org.partituras.core

/**
 * Note-level editing for any visible measure/voice of the first staff.
 * Editing one pitch of a chord never destroys the other pitches. When the
 * selected note belongs to a cross-bar tie, changes are applied to the entire
 * linked chain in a single undoable command so the tie remains consistent.
 */
private object LinkedNoteLocator {
    data class Selection(val target: ScoreEvent.Note, val linkedIds: Set<String>, val staffId: String)

    fun find(score: ScoreDocument, eventId: String): Selection {
        val staffId = ScoreStaffTargets.staffIdOfEvent(score, eventId)
        val measures = ScoreStaffTargets.staff(score, staffId).measures
        val voiceNumber = measures.asSequence()
            .flatMap { it.voices.asSequence() }
            .firstOrNull { voice -> voice.events.any { it.id == eventId } }?.number
            ?: throw IllegalArgumentException("No existe la nota seleccionada")
        val line = measures.flatMap { measure ->
            measure.voices.firstOrNull { it.number == voiceNumber }?.events.orEmpty()
        }
        val index = line.indexOfFirst { it.id == eventId }
        val target = line.getOrNull(index) as? ScoreEvent.Note
            ?: throw IllegalArgumentException("Selecciona una nota")

        var first = index
        while ((line[first] as ScoreEvent.Note).tiedFromPrevious) {
            require(first > 0) { "Ligadura sin nota anterior" }
            val next = line[first] as ScoreEvent.Note
            val previous = line[first - 1] as? ScoreEvent.Note
                ?: throw IllegalArgumentException("Ligadura anterior inconsistente")
            require(previous.tiedToNext && previous.pitches == next.pitches) {
                "Ligadura anterior inconsistente"
            }
            first--
        }
        var last = index
        while ((line[last] as ScoreEvent.Note).tiedToNext) {
            require(last < line.lastIndex) { "Ligadura sin continuación" }
            val previous = line[last] as ScoreEvent.Note
            val next = line[last + 1] as? ScoreEvent.Note
                ?: throw IllegalArgumentException("Ligadura posterior inconsistente")
            require(next.tiedFromPrevious && next.pitches == previous.pitches) {
                "Ligadura posterior inconsistente"
            }
            last++
        }
        return Selection(target, line.subList(first, last + 1).map { it.id }.toSet(), staffId)
    }
}

/** Replace one head of a note/chord; preserves its rhythm, ID and other heads. */
data class ChangeSinglePitch(
    val eventId: String,
    val pitchIndex: Int,
    val written: WrittenPitch,
    val atEpochMs: Long
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val selection = LinkedNoteLocator.find(current, eventId)
        require(pitchIndex in selection.target.pitches.indices) { "Selecciona una nota del acorde" }
        val transposition = ScoreStaffTargets.part(current, selection.staffId).instrument?.transposition ?: InstrumentTransposition()
        val replacement = NotatedPitch.fromWritten(written, transposition)
        val pitches = selection.target.pitches.toMutableList().apply { set(pitchIndex, replacement) }
        require(pitches.map { it.concert.midi }.distinct().size == pitches.size) {
            "El acorde ya contiene esa nota"
        }
        val updated = ScoreStaffTargets.withStaff(current, selection.staffId) { staff ->
            staff.copy(measures = staff.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.map { event ->
                        if (event.id in selection.linkedIds) (event as ScoreEvent.Note).copy(pitches = pitches)
                        else event
                    })
                })
            })
        }
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

/**
 * Erase just one pitch in a chord (including linked fragments). Erasing the
 * final head leaves a rest of the same duration, as for EraseMusic.
 */
data class EraseSinglePitch(
    val eventId: String,
    val pitchIndex: Int,
    val atEpochMs: Long
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val selection = LinkedNoteLocator.find(current, eventId)
        require(pitchIndex in selection.target.pitches.indices) { "Selecciona una nota del acorde" }
        if (selection.target.pitches.size == 1) return EraseMusic(eventId, atEpochMs).apply(current)
        val pitches = selection.target.pitches.filterIndexed { index, _ -> index != pitchIndex }
        val updated = ScoreStaffTargets.withStaff(current, selection.staffId) { staff ->
            staff.copy(measures = staff.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.map { event ->
                        if (event.id in selection.linkedIds) (event as ScoreEvent.Note).copy(pitches = pitches)
                        else event
                    })
                })
            })
        }
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

/** Delete a rest without shifting later events; its duration becomes a free gap. */
data class RemoveRest(val eventId: String, val atEpochMs: Long) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        var found = false
        val staffId = ScoreStaffTargets.staffIdOfEvent(current, eventId)
        val updated = ScoreStaffTargets.withStaff(current, staffId) { staff ->
            staff.copy(measures = staff.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    val match = voice.events.firstOrNull { it.id == eventId }
                    if (match == null) voice else {
                        require(match is ScoreEvent.Rest) { "Selecciona un silencio" }
                        found = true
                        voice.copy(events = voice.events.filterNot { it.id == eventId })
                    }
                })
            })
        }
        require(found) { "No existe el silencio" }
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}
