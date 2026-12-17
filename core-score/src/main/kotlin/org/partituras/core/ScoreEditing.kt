package org.partituras.core

import java.util.UUID

/** Entrada secuencial en la voz 1. No recoloca ni elimina los eventos existentes. */
data class EntryCursor(val measure: Int, val offset: Fraction)

object ScoreEditing {
    fun nextCursor(score: ScoreDocument, voiceNumber: Int = 1, staffId: String? = null): EntryCursor =
        ScoreVoices.nextCursor(score, voiceNumber, staffId)

    /** First-staff compatibility for already saved scores and existing operations. */
    internal fun withFirstStaff(score: ScoreDocument, transform: (Staff) -> Staff): ScoreDocument =
        ScoreStaffTargets.withStaff(score, null, transform)

    fun meterAt(score: ScoreDocument, measureNumber: Int): Meter =
        score.meterChanges.lastOrNull { it.at.measureNumber <= measureNumber }?.meter ?: score.initialMeter

    /** Playback capacity and editing limit. An anacrusis is shorter than its meter. */
    fun measureLength(score: ScoreDocument, measureNumber: Int): Fraction =
        if (measureNumber == 1) score.pickupLength ?: meterAt(score, measureNumber).quarterNoteLength
        else meterAt(score, measureNumber).quarterNoteLength

    /** Geometry only: use a shorter axis for the pickup, keep the visible meter. */
    fun layoutMeterAt(score: ScoreDocument, measureNumber: Int): Meter {
        val length = if (measureNumber == 1) score.pickupLength else null
        return if (length == null) meterAt(score, measureNumber)
            else Meter(length.numerator.toInt(), Math.multiplyExact(length.denominator.toInt(), 4))
    }

    fun keyAt(score: ScoreDocument, measureNumber: Int): KeySignature =
        score.keyChanges.lastOrNull { it.at.measureNumber <= measureNumber }?.key ?: score.initialKey

    /** The clef is a view/notation choice; sounding and written MIDI pitches stay unchanged. */
    fun clefAt(staff: Staff, measureNumber: Int): Clef =
        staff.clefChanges.lastOrNull { it.measureNumber <= measureNumber }?.clef ?: staff.clef

    fun clefAt(score: ScoreDocument, staffId: String, measureNumber: Int): Clef =
        clefAt(ScoreStaffTargets.staff(score, staffId), measureNumber)
}

data class AppendMusic(
    val writtenPitches: List<WrittenPitch>,
    val duration: Fraction,
    val atEpochMs: Long,
    val idFactory: () -> String = { UUID.randomUUID().toString() }
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument =
        AppendToVoice(ScoreVoices.FIRST, writtenPitches, duration, atEpochMs, idFactory).apply(current)
}

/** Sustituye una sola nota/acorde sin alterar ni adelantar el resto de la voz. */
data class ReplaceMusic(
    val eventId: String,
    val writtenPitches: List<WrittenPitch>,
    val atEpochMs: Long
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        require(writtenPitches.isNotEmpty())
        val staffId = ScoreStaffTargets.staffIdOfEvent(current, eventId)
        val instrument = ScoreStaffTargets.part(current, staffId).instrument?.transposition ?: InstrumentTransposition()
        val pitches = writtenPitches.map { NotatedPitch.fromWritten(it, instrument) }
        require(pitches.map { it.concert.midi }.distinct().size == pitches.size) { "Notas repetidas en el acorde" }
        var found = false
        val updated = ScoreStaffTargets.withStaff(current, staffId) { staff ->
            staff.copy(measures = staff.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.map { event ->
                        if (event.id != eventId) event else {
                            require(event is ScoreEvent.Note) { "Seleccione una nota, no un silencio" }
                            require(!event.tiedFromPrevious && !event.tiedToNext) {
                                "No se puede cambiar solo un fragmento ligado: elimine o deshaga la secuencia completa"
                            }
                            found = true
                            event.copy(pitches = pitches)
                        }
                    })
                })
            })
        }
        require(found) { "No se encuentra la nota seleccionada" }
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

/** Borrar conserva el hueco rítmico como silencio. Si hay ligadura, borra toda su cadena. */
data class EraseMusic(val eventId: String, val atEpochMs: Long) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val staffId = ScoreStaffTargets.staffIdOfEvent(current, eventId)
        val staff = ScoreStaffTargets.staff(current, staffId)
        val targetVoiceNumber = staff.measures.asSequence().flatMap { it.voices.asSequence() }
            .firstOrNull { voice -> voice.events.any { it.id == eventId } }?.number
            ?: throw IllegalArgumentException("No se encuentra el evento")
        val indexed = staff.measures.flatMap { measure ->
            measure.voices.firstOrNull { it.number == targetVoiceNumber }?.events.orEmpty()
        }
        val index = indexed.indexOfFirst { it.id == eventId }
        require(index >= 0) { "No se encuentra el evento" }
        val target = indexed[index]
        if (target is ScoreEvent.Rest) return current
        require(target is ScoreEvent.Note)
        val ids = mutableSetOf(eventId)
        var pos = index
        var node: ScoreEvent.Note = target
        while (node.tiedFromPrevious) {
            require(pos > 0)
            val previous = indexed[--pos]
            require(previous is ScoreEvent.Note && previous.tiedToNext && previous.pitches == node.pitches) {
                "Cadena de notas ligadas inconsistente"
            }
            ids.add(previous.id)
            node = previous
        }
        pos = index
        node = target
        while (node.tiedToNext) {
            require(pos < indexed.lastIndex)
            val next = indexed[++pos]
            require(next is ScoreEvent.Note && next.tiedFromPrevious && next.pitches == node.pitches) {
                "Cadena de notas ligadas inconsistente"
            }
            ids.add(next.id)
            node = next
        }
        val updated = ScoreStaffTargets.withStaff(current, staffId) { first ->
            first.copy(measures = first.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.map { event ->
                        if (event.id in ids) ScoreEvent.Rest(event.id, event.at, event.duration) else event
                    })
                })
            })
        }
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

/** Cambio de armadura SIN transponer: conserva alturas escritas y de concierto. */
data class ChangeKeyOnly(val newKey: KeySignature, val atEpochMs: Long) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument =
        current.copy(initialKey = newKey, modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
}

data class ChangeTempo(val newBpm: Int, val atEpochMs: Long) : ScoreCommand {
    init { require(newBpm in 20..400) }
    override fun apply(current: ScoreDocument): ScoreDocument =
        current.copy(initialTempoBpm = newBpm, modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
}
