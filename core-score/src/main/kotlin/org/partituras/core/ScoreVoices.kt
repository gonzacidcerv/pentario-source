package org.partituras.core

import java.util.UUID

/**
 * Two rhythmically independent voices on the first staff. The existing JSON v1
 * already stores a list of voices in each measure; no file-format migration is needed.
 * Voice numbers, not list indices, are the durable identity used by the editor.
 */
object ScoreVoices {
    const val FIRST = 1
    const val SECOND = 2

    fun exists(score: ScoreDocument, voiceNumber: Int, staffId: String? = null): Boolean =
        ScoreStaffTargets.staff(score, staffId).measures.any { measure ->
            measure.voices.any { it.number == voiceNumber }
        }

    /** Append follows the LAST event of this voice, never another voice's tail. */
    fun nextCursor(score: ScoreDocument, voiceNumber: Int, staffId: String? = null): EntryCursor {
        require(voiceNumber in FIRST..SECOND) { "Solo se editan las voces 1 y 2" }
        val measures = ScoreStaffTargets.staff(score, staffId).measures
        val lastOccupied = measures.lastOrNull { measure ->
            measure.voices.firstOrNull { it.number == voiceNumber }?.events?.isNotEmpty() == true
        } ?: return EntryCursor(1, Fraction.ZERO)
        val voice = lastOccupied.voices.first { it.number == voiceNumber }
        val end = voice.events.maxOf { it.at + it.duration }
        val capacity = ScoreEditing.measureLength(score, lastOccupied.number)
        require(end <= capacity) { "La voz supera la duración del compás" }
        return if (end == capacity) EntryCursor(lastOccupied.number + 1, Fraction.ZERO)
        else EntryCursor(lastOccupied.number, end)
    }
}

/**
 * Enables an independent second voice in every existing measure without touching
 * the notes or IDs of voice 1. This is reversible through ScoreHistory.
 */
data class EnableSecondVoice(
    val atEpochMs: Long,
    val idFactory: () -> String = { UUID.randomUUID().toString() },
    val staffId: String? = null
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val updated = ScoreStaffTargets.withStaff(current, staffId) { staff ->
            staff.copy(measures = staff.measures.map { measure ->
                if (measure.voices.any { it.number == ScoreVoices.SECOND }) measure
                else measure.copy(voices = (measure.voices + Voice(idFactory(), ScoreVoices.SECOND, emptyList()))
                    .sortedBy { it.number })
            })
        }
        return if (updated == current) current else updated.copy(
            modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs)
        )
    }
}

/**
 * Inserts sequentially in the selected voice. Crossing a bar creates tied fragments
 * only in that voice. All other voices retain their content and stable event IDs.
 * A new measure contains the same voice numbers as its predecessor.
 */
data class AppendToVoice(
    val voiceNumber: Int,
    val writtenPitches: List<WrittenPitch>,
    val duration: Fraction,
    val atEpochMs: Long,
    val idFactory: () -> String = { UUID.randomUUID().toString() },
    val staffId: String? = null
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        require(voiceNumber in ScoreVoices.FIRST..ScoreVoices.SECOND) { "Solo se editan dos voces" }
        require(duration > Fraction.ZERO && duration <= Fraction.of(64)) { "Duración no admitida" }
        require(writtenPitches.distinct().size == writtenPitches.size) { "Acorde con alturas duplicadas" }
        val transposition = ScoreStaffTargets.part(current, staffId).instrument?.transposition ?: InstrumentTransposition()
        val pitches = writtenPitches.map { NotatedPitch.fromWritten(it, transposition) }
        require(pitches.map { it.concert.midi }.distinct().size == pitches.size) {
            "El acorde contiene alturas sonoras repetidas"
        }
        val ready = if (voiceNumber == ScoreVoices.SECOND) {
            EnableSecondVoice(atEpochMs, idFactory, staffId).apply(current)
        } else current
        val newStaff = ScoreStaffTargets.withStaff(ready, staffId) { staff ->
            val measures = staff.measures.toMutableList()
            var remaining = duration
            var position = ScoreVoices.nextCursor(ready, voiceNumber, staffId)
            while (remaining > Fraction.ZERO) {
                if (position.measure > measures.size) {
                    require(position.measure == measures.size + 1) { "Posición de continuación fuera de rango" }
                    val previous = measures.last()
                    measures += Measure(
                        idFactory(), position.measure,
                        previous.voices.map { Voice(idFactory(), it.number, emptyList()) }
                    )
                }
                val index = position.measure - 1
                val measure = measures[index]
                val voiceIndex = measure.voices.indexOfFirst { it.number == voiceNumber }
                require(voiceIndex >= 0) { "La voz $voiceNumber no existe en el compás ${measure.number}" }
                val voice = measure.voices[voiceIndex]
                val available = ScoreEditing.measureLength(ready, position.measure) - position.offset
                require(available >= Fraction.ZERO) { "Posición rítmica fuera del compás" }
                if (available == Fraction.ZERO) {
                    position = EntryCursor(position.measure + 1, Fraction.ZERO)
                    continue
                }
                val nextEvent = voice.events.filter { it.at >= position.offset }.minByOrNull { it.at }
                require(nextEvent == null) { "La inserción invadiría notas de la voz $voiceNumber" }
                val piece = minOf(remaining, available)
                val firstPiece = remaining == duration
                val lastPiece = piece == remaining
                val event: ScoreEvent = if (pitches.isEmpty()) {
                    ScoreEvent.Rest(idFactory(), position.offset, piece)
                } else ScoreEvent.Note(
                    idFactory(), position.offset, piece, pitches,
                    tiedFromPrevious = !firstPiece, tiedToNext = !lastPiece
                )
                val changedVoice = voice.copy(events = (voice.events + event).sortedBy { it.at })
                measures[index] = measure.copy(voices = measure.voices.mapIndexed { i, v ->
                    if (i == voiceIndex) changedVoice else v
                })
                remaining -= piece
                position = EntryCursor(position.measure + 1, Fraction.ZERO)
            }
            staff.copy(measures = measures)
        }
        return newStaff.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}
