package org.partituras.core

import java.util.UUID
import kotlin.math.abs

/** Editing operations that never move or overwrite any later material. */
data class ChangeEventDuration(
    val eventId: String,
    val newDuration: Fraction,
    val atEpochMs: Long
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        require(newDuration > Fraction.ZERO) { "La duración debe ser positiva" }
        var found = false
        val staffId = ScoreStaffTargets.staffIdOfEvent(current, eventId)
        val updated = ScoreStaffTargets.withStaff(current, staffId) { staff ->
            staff.copy(measures = staff.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    val index = voice.events.indexOfFirst { it.id == eventId }
                    if (index < 0) voice else {
                        val event = voice.events[index]
                        require(event !is ScoreEvent.Note || (!event.tiedFromPrevious && !event.tiedToNext)) {
                            "No se puede cambiar la duración de un fragmento ligado" 
                        }
                        val next = voice.events.filter { it.at > event.at }.minByOrNull { it.at }
                        val limit = next?.at ?: ScoreEditing.measureLength(current, measure.number)
                        require(event.at + newDuration <= limit) {
                            "La duración invadiría la siguiente nota o sobrepasaría el compás"
                        }
                        found = true
                        voice.copy(events = voice.events.map { original ->
                            if (original.id != eventId) original else when (original) {
                                is ScoreEvent.Note -> original.copy(duration = newDuration)
                                is ScoreEvent.Rest -> original.copy(duration = newDuration)
                            }
                        })
                    }
                })
            })
        }
        require(found) { "No existe el evento seleccionado" }
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

/** Fill a selected rest without shifting later events. A remainder stays a rest. */
data class FillRestWithNote(
    val eventId: String,
    val writtenPitches: List<WrittenPitch>,
    val duration: Fraction,
    val atEpochMs: Long,
    val idFactory: () -> String = { UUID.randomUUID().toString() }
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        require(duration > Fraction.ZERO) { "La duración debe ser positiva" }
        require(writtenPitches.isNotEmpty() && writtenPitches.distinct().size == writtenPitches.size) {
            "Selecciona una o varias notas diferentes" 
        }
        val instrument = ScoreStaffTargets.part(current, ScoreStaffTargets.staffIdOfEvent(current, eventId)).instrument?.transposition ?: InstrumentTransposition()
        val pitches = writtenPitches.map { NotatedPitch.fromWritten(it, instrument) }
        require(pitches.map { it.concert.midi }.distinct().size == pitches.size)
        var found = false
        val staffId = ScoreStaffTargets.staffIdOfEvent(current, eventId)
        val updated = ScoreStaffTargets.withStaff(current, staffId) { staff ->
            staff.copy(measures = staff.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    val replacement = mutableListOf<ScoreEvent>()
                    voice.events.forEach { event ->
                        if (event.id != eventId) replacement.add(event) else {
                            require(event is ScoreEvent.Rest) { "Solo se puede rellenar un silencio seleccionado" }
                            require(duration <= event.duration) { "La nota no cabe en el silencio" }
                            found = true
                            replacement.add(ScoreEvent.Note(event.id, event.at, duration, pitches))
                            if (duration < event.duration) {
                                replacement.add(ScoreEvent.Rest(idFactory(), event.at + duration, event.duration - duration))
                            }
                        }
                    }
                    voice.copy(events = replacement)
                })
            })
        }
        require(found) { "No existe el silencio seleccionado" }
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

/** Return alternate written spellings for the SAME sounding pitch (no transposition). */
object Enharmonics {
    fun alternatives(original: WrittenPitch): List<WrittenPitch> {
        val midi = original.chromaticMidi
        return buildList {
            for (octave in -1..9) for (step in NoteStep.entries) for (alteration in -2..2) {
                if ((octave + 1) * 12 + step.semitonesFromC + alteration == midi) {
                    val candidate = WrittenPitch(SpelledPitchClass(step, alteration), octave)
                    if (candidate != original) add(candidate)
                }
            }
        }.sortedWith(compareBy({ abs(it.pitchClass.alteration) }, { abs(it.octave - original.octave) },
            { it.pitchClass.step.ordinal }))
    }
}

data class RespellNote(
    val eventId: String,
    val pitchIndex: Int,
    val newWritten: WrittenPitch,
    val atEpochMs: Long
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        var found = false
        val staffId = ScoreStaffTargets.staffIdOfEvent(current, eventId)
        val updated = ScoreStaffTargets.withStaff(current, staffId) { staff ->
            staff.copy(measures = staff.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.map { event ->
                        if (event.id != eventId) event else {
                            require(event is ScoreEvent.Note) { "Selecciona una nota" }
                            require(pitchIndex in event.pitches.indices) { "Índice de nota incorrecto" }
                            // A tie contains a succession of spellings; changing just one would break it.
                            require(!event.tiedFromPrevious && !event.tiedToNext) {
                                "No se puede cambiar aisladamente la enarmonía de una ligadura"
                            }
                            val old = event.pitches[pitchIndex]
                            require(newWritten.chromaticMidi == old.written.chromaticMidi) {
                                "La enarmonía no debe cambiar la altura sonora"
                            }
                            found = true
                            val changed = event.pitches.toMutableList()
                            changed[pitchIndex] = old.copy(written = newWritten)
                            event.copy(pitches = changed)
                        }
                    })
                })
            })
        }
        require(found) { "No existe la nota seleccionada" }
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}
