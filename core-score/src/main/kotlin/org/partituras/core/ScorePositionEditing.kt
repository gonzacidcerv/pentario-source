package org.partituras.core

import java.util.UUID

/** An unoccupied interval in the first staff's primary voice, expressed in quarter notes. */
data class EntryGap(val measure: Int, val start: Fraction, val length: Fraction,
                    val voiceNumber: Int = 1, val staffId: String? = null)

object PositionEditing {
    fun gaps(score: ScoreDocument, measureNumber: Int, voiceNumber: Int = 1,
             staffId: String? = null): List<EntryGap> {
        val measure = ScoreStaffTargets.staff(score, staffId).measures.firstOrNull { it.number == measureNumber }
            ?: return emptyList()
        val events = (measure.voices.firstOrNull { it.number == voiceNumber } ?: return emptyList()).events.sortedBy { it.at }
        val capacity = ScoreEditing.measureLength(score, measureNumber)
        val result = mutableListOf<EntryGap>()
        var cursor = Fraction.ZERO
        for (event in events) {
            require(event.at >= cursor) { "Solapamiento en el compás" }
            if (event.at > cursor) result += EntryGap(measureNumber, cursor, event.at - cursor, voiceNumber, staffId)
            cursor = event.at + event.duration
        }
        if (cursor < capacity) result += EntryGap(measureNumber, cursor, capacity - cursor, voiceNumber, staffId)
        return result
    }
}

/** Inserts at an explicit vacant position, without shifting any existing event. */
data class InsertAtGap(
    val measureNumber: Int,
    val offset: Fraction,
    val writtenPitches: List<WrittenPitch>,
    val duration: Fraction,
    val atEpochMs: Long,
    val idFactory: () -> String = { UUID.randomUUID().toString() },
    val voiceNumber: Int = 1,
    val staffId: String? = null
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        require(duration > Fraction.ZERO) { "La duración debe ser positiva" }
        require(writtenPitches.distinct() == writtenPitches) { "Acorde con alturas repetidas" }
        val gap = PositionEditing.gaps(current, measureNumber, voiceNumber, staffId)
            .firstOrNull { offset >= it.start && offset + duration <= it.start + it.length }
            ?: throw IllegalArgumentException("No cabe en el hueco seleccionado")
        require(offset >= gap.start)
        val instrument = ScoreStaffTargets.part(current, staffId).instrument?.transposition ?: InstrumentTransposition()
        val pitches = writtenPitches.map { NotatedPitch.fromWritten(it, instrument) }
        require(pitches.map { it.concert.midi }.distinct().size == pitches.size) { "Acorde con notas sonoras repetidas" }
        val event: ScoreEvent = if (pitches.isEmpty()) ScoreEvent.Rest(idFactory(), offset, duration)
            else ScoreEvent.Note(idFactory(), offset, duration, pitches)
        val updated = ScoreStaffTargets.withStaff(current, staffId) { staff ->
            staff.copy(measures = staff.measures.map { measure ->
                if (measure.number != measureNumber) measure else {
                    val index = measure.voices.indexOfFirst { it.number == voiceNumber }
                    require(index >= 0) { "La voz $voiceNumber no existe" }
                    measure.copy(voices = measure.voices.mapIndexed { i, voice ->
                        if (i == index) voice.copy(events = (voice.events + event).sortedBy { it.at }) else voice
                    })
                }
            })
        }
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}
