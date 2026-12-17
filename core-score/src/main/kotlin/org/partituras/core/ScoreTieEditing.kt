package org.partituras.core

/**
 * A prolongation tie joins consecutive, contiguous notes with identical written and
 * sounding pitches in one staff/voice. It works both within a bar and across the
 * next barline; it is not a slur between different pitches.
 */
object ScoreTieEditing {
    data class Neighbour(val current: ScoreEvent.Note, val next: ScoreEvent.Note,
                         val currentMeasure: Int, val nextMeasure: Int, val alreadyTied: Boolean)

    /** True only when the chosen note is the LAST event of its staff/voice.
     * Never inserts a new tied fragment into the middle of existing music.
     */
    fun canAppendContinuation(score: ScoreDocument, eventId: String): Boolean =
        continuationSource(score, eventId) != null

    internal data class ContinuationSource(
        val staffId: String, val voiceNumber: Int, val note: ScoreEvent.Note
    )

    internal fun continuationSource(score: ScoreDocument, eventId: String): ContinuationSource? {
        val staffId = runCatching { ScoreStaffTargets.staffIdOfEvent(score, eventId) }
            .getOrNull() ?: return null
        val staff = ScoreStaffTargets.staff(score, staffId)
        for (measure in staff.measures) for (voice in measure.voices) {
            val source = voice.events.firstOrNull { it.id == eventId } as? ScoreEvent.Note
                ?: continue
            if (source.tiedToNext) return null // Select the LAST link of an existing chain.
            val last = staff.measures.asReversed().asSequence()
                .mapNotNull { m -> m.voices.firstOrNull { it.number == voice.number }
                    ?.events?.maxByOrNull { it.at + it.duration } }
                .firstOrNull()
            if (last?.id != eventId) return null
            val capacity = ScoreEditing.measureLength(score, measure.number)
            val expected = if (source.at + source.duration == capacity)
                EntryCursor(measure.number + 1, Fraction.ZERO)
                else EntryCursor(measure.number, source.at + source.duration)
            if (ScoreVoices.nextCursor(score, voice.number, staffId) != expected) return null
            return ContinuationSource(staffId, voice.number, source)
        }
        return null
    }

    /** One linear pass, even for long phrases crossing many barlines.
     * This is called after an editor change, never inside the PCM render loop.
     */
    fun chainTip(score: ScoreDocument, eventId: String): String? {
        val staffId = runCatching { ScoreStaffTargets.staffIdOfEvent(score, eventId) }
            .getOrNull() ?: return null
        val staff = ScoreStaffTargets.staff(score, staffId)
        val voiceNumber = staff.measures.asSequence().flatMap { it.voices.asSequence() }
            .firstOrNull { voice -> voice.events.any { it.id == eventId } }?.number ?: return null
        val line = staff.measures.flatMap { measure ->
            measure.voices.firstOrNull { it.number == voiceNumber }?.events.orEmpty()
                .sortedBy { it.at }.map { measure.number to it }
        }
        var index = line.indexOfFirst { it.second.id == eventId }
        if (index < 0) return null
        val initialIndex = index
        while (index < line.lastIndex) {
            val (leftBar, leftEvent) = line[index]
            val (rightBar, rightEvent) = line[index + 1]
            val before = leftEvent as? ScoreEvent.Note ?: break
            val after = rightEvent as? ScoreEvent.Note ?: break
            if (!before.tiedToNext || !after.tiedFromPrevious || before.pitches != after.pitches) break
            val adjacent = if (leftBar == rightBar) before.at + before.duration == after.at
                else rightBar == leftBar + 1 && after.at == Fraction.ZERO &&
                    before.at + before.duration == ScoreEditing.measureLength(score, leftBar)
            if (!adjacent) break
            index++
        }
        return line[index].second.id.takeIf { index > initialIndex }
    }

    fun neighbour(score: ScoreDocument, eventId: String): Neighbour? {
        val staffId = ScoreStaffTargets.staffIdOfEvent(score, eventId)
        val staff = ScoreStaffTargets.staff(score, staffId)
        val voiceNumber = staff.measures.asSequence()
            .flatMap { it.voices.asSequence() }
            .firstOrNull { voice -> voice.events.any { it.id == eventId } }?.number ?: return null
        val line = staff.measures.flatMap { measure ->
            measure.voices.firstOrNull { it.number == voiceNumber }?.events.orEmpty()
                .sortedBy { it.at }.map { measure.number to it }
        }
        val position = line.indexOfFirst { it.second.id == eventId }
        if (position < 0 || position >= line.lastIndex) return null
        val (leftBar, leftEvent) = line[position]
        val (rightBar, rightEvent) = line[position + 1]
        val left = leftEvent as? ScoreEvent.Note ?: return null
        val right = rightEvent as? ScoreEvent.Note ?: return null
        if (left.pitches != right.pitches) return null
        val adjacent = if (leftBar == rightBar) left.at + left.duration == right.at
            else rightBar == leftBar + 1 && right.at == Fraction.ZERO &&
                left.at + left.duration == ScoreEditing.measureLength(score, leftBar)
        if (!adjacent) return null
        // Reject inconsistent states rather than silently disrupting another chain.
        if (left.tiedToNext != right.tiedFromPrevious) return null
        return Neighbour(left, right, leftBar, rightBar, left.tiedToNext)
    }
}

/** A single undoable link/unlink of the selected note to its immediate successor. */
data class ToggleTieWithNext(val eventId: String, val atEpochMs: Long) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val pair = ScoreTieEditing.neighbour(current, eventId)
            ?: throw IllegalArgumentException(
                "Para ligar, la siguiente nota debe ser inmediata, de la misma altura y voz")
        val staffId = ScoreStaffTargets.staffIdOfEvent(current, eventId)
        val newValue = !pair.alreadyTied
        val changed = ScoreStaffTargets.withStaff(current, staffId) { staff ->
            staff.copy(measures = staff.measures.map { measure ->
                if (measure.number != pair.currentMeasure && measure.number != pair.nextMeasure) measure
                else measure.copy(voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.map { event ->
                        when (event.id) {
                            pair.current.id -> (event as ScoreEvent.Note).copy(tiedToNext = newValue)
                            pair.next.id -> (event as ScoreEvent.Note).copy(tiedFromPrevious = newValue)
                            else -> event
                        }
                    })
                })
            })
        }
        return changed.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

/**
 * One undoable operation: write the following note/chord with the SAME written pitches
 * and join it to the last note in the voice. AppendToVoice handles barlines and ties
 * any additional fragments it creates; ToggleTieWithNext joins the source to the first.
 * An invalid selection never alters the document or creates a dangling tie.
 */
data class AppendTiedContinuation(
    val sourceEventId: String,
    val duration: Fraction,
    val atEpochMs: Long,
    val idFactory: () -> String = { java.util.UUID.randomUUID().toString() }
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val source = ScoreTieEditing.continuationSource(current, sourceEventId)
            ?: throw IllegalArgumentException(
                "Selecciona la ultima nota de la voz para añadir una continuacion ligada")
        require(duration > Fraction.ZERO && duration <= Fraction.of(64)) {
            "Duracion de ligadura no admitida"
        }
        val withNote = AppendToVoice(
            source.voiceNumber,
            source.note.pitches.map { it.written },
            duration, atEpochMs, idFactory, source.staffId
        ).apply(current)
        // If a valid link is impossible, the whole command fails WITHOUT committing
        // the intermediate appended note to ScoreHistory.
        val neighbour = ScoreTieEditing.neighbour(withNote, sourceEventId)
            ?: throw IllegalStateException("No se ha podido enlazar la continuacion")
        require(!neighbour.alreadyTied) { "La nota ya esta ligada con la siguiente" }
        return ToggleTieWithNext(sourceEventId, atEpochMs).apply(withNote)
    }
}
