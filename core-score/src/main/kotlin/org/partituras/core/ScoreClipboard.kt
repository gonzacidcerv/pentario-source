package org.partituras.core

import java.util.UUID

/** A portable, in-memory musical fragment; no file/Android clipboard permissions needed. */
data class CopiedEvent(
    val relativeAt: Fraction,
    val duration: Fraction,
    val writtenPitches: List<WrittenPitch>,
    val tiedFromPrevious: Boolean = false,
    val tiedToNext: Boolean = false,
    val articulations: Set<NoteArticulation> = emptySet(),
    val dynamic: DynamicMark? = null
)

data class ScoreExcerpt(val events: List<CopiedEvent>, val length: Fraction) {
    init {
        require(events.isNotEmpty()) { "No hay notas seleccionadas" }
        require(length > Fraction.ZERO)
        require(events.all { it.relativeAt >= Fraction.ZERO && it.duration > Fraction.ZERO &&
            it.relativeAt + it.duration <= length })
    }
}

/** Absolute score-time mapping in QUARTER NOTE units, including meter changes. */
object ScoreTimeline {
    fun absoluteAt(score: ScoreDocument, measure: Int, offset: Fraction): Fraction {
        require(measure in 1..10000) { "Número de compás fuera de rango" }
        require(offset >= Fraction.ZERO && offset < ScoreEditing.measureLength(score, measure)) {
            "El pulso está fuera del compás"
        }
        var result = Fraction.ZERO
        for (number in 1 until measure) {
            result += ScoreEditing.measureLength(score, number)
        }
        return result + offset
    }

    fun momentAt(score: ScoreDocument, absolute: Fraction): MusicalMoment {
        require(absolute >= Fraction.ZERO) { "El tiempo no puede ser negativo" }
        var elapsed = Fraction.ZERO
        for (number in 1..10000) {
            val duration = ScoreEditing.measureLength(score, number)
            if (absolute < elapsed + duration) return MusicalMoment(number, absolute - elapsed)
            elapsed += duration
        }
        throw IllegalArgumentException("El fragmento supera el límite de compases")
    }
}

/** Selection is deliberately confined to one staff and one voice for this version. */
object ScoreSelection {
    private data class Located(
        val staffId: String, val voiceNumber: Int, val time: Fraction, val event: ScoreEvent
    )

    private fun events(score: ScoreDocument): List<Located> =
        score.parts.flatMap { part ->
            part.staves.flatMap { staff ->
                staff.measures.flatMap { measure ->
                    val start = ScoreTimeline.absoluteAt(score, measure.number, Fraction.ZERO)
                    measure.voices.flatMap { voice -> voice.events.map { event ->
                        Located(staff.id, voice.number, start + event.at, event)
                    } }
                }
            }
        }

    /** Pick every event from one endpoint to the other, inclusive, in one voice/staff. */
    fun range(score: ScoreDocument, startId: String, endId: String): Set<String> {
        val all = events(score)
        val first = all.singleOrNull { it.event.id == startId }
            ?: throw IllegalArgumentException("No se encuentra la primera nota del rango")
        val last = all.singleOrNull { it.event.id == endId }
            ?: throw IllegalArgumentException("No se encuentra la última nota del rango")
        require(first.staffId == last.staffId && first.voiceNumber == last.voiceNumber) {
            "El rango debe estar en una sola voz y pentagrama"
        }
        val start = minOf(first.time, last.time)
        val end = maxOf(first.time, last.time)
        val selected = all.filter { it.staffId == first.staffId && it.voiceNumber == first.voiceNumber &&
            it.time >= start && it.time <= end }.map { it.event.id }.toSet()
        return withCompleteTies(score, selected)
    }

    /** Select one complete measure in one voice, automatically including external tied segments. */
    fun measure(score: ScoreDocument, staffId: String, voiceNumber: Int, number: Int): Set<String> {
        require(number > 0)
        require(score.parts.any { part -> part.staves.any { it.id == staffId } }) {
            "No se encuentra el pentagrama"
        }
        val beginning = ScoreTimeline.absoluteAt(score, number, Fraction.ZERO)
        val finish = beginning + ScoreEditing.measureLength(score, number)
        val selected = events(score).filter {
            it.staffId == staffId && it.voiceNumber == voiceNumber && it.time >= beginning && it.time < finish
        }.map { it.event.id }.toSet()
        return if (selected.isEmpty()) emptySet() else withCompleteTies(score, selected)
    }

    /** A selection must never leave a tie pointing to an unselected segment. */
    private fun withCompleteTies(score: ScoreDocument, initial: Set<String>): Set<String> {
        val all = events(score)
        val first = all.firstOrNull { it.event.id in initial } ?: return emptySet()
        val ordered = all.filter { it.staffId == first.staffId && it.voiceNumber == first.voiceNumber }
            .sortedWith(compareBy<Located> { it.time }.thenBy { it.event.id })
        val selected = initial.toMutableSet()
        for (index in ordered.indices) {
            val here = ordered[index]
            if (here.event.id !in selected) continue
            var at = index
            var note = ordered[at].event as? ScoreEvent.Note ?: continue
            while (note.tiedFromPrevious) {
                require(at > 0) { "Cadena ligada incompleta" }
                val previous = ordered[at - 1]
                require(previous.event is ScoreEvent.Note && previous.event.tiedToNext &&
                    previous.event.pitches == note.pitches &&
                    previous.time + previous.event.duration == ordered[at].time) {
                    "Cadena ligada inconsistente"
                }
                selected += previous.event.id
                at--
                note = previous.event as ScoreEvent.Note
            }
            at = index
            note = ordered[at].event as? ScoreEvent.Note ?: continue
            while (note.tiedToNext) {
                require(at < ordered.lastIndex) { "Cadena ligada incompleta" }
                val next = ordered[at + 1]
                require(next.event is ScoreEvent.Note && next.event.tiedFromPrevious &&
                    next.event.pitches == note.pitches &&
                    ordered[at].time + note.duration == next.time) {
                    "Cadena ligada inconsistente"
                }
                selected += next.event.id
                at++
                note = next.event as ScoreEvent.Note
            }
        }
        // Re-run the existing copier validation, so any future tie rules apply equally.
        copy(score, selected)
        return selected
    }

    fun copy(score: ScoreDocument, selectedIds: Set<String>): ScoreExcerpt {
        require(selectedIds.isNotEmpty()) { "Selecciona al menos una nota o silencio" }
        val all = events(score)
        val picked = all.filter { it.event.id in selectedIds }
        require(picked.size == selectedIds.size) { "La selección contiene eventos que ya no existen" }
        val first = picked.first()
        require(picked.all { it.staffId == first.staffId && it.voiceNumber == first.voiceNumber }) {
            "Selecciona eventos de una sola voz y pentagrama"
        }
        val orderedVoice = all.filter { it.staffId == first.staffId && it.voiceNumber == first.voiceNumber }
            .sortedWith(compareBy<Located> { it.time }.thenBy { it.event.id })
        // Never create a dangling tie by copying only a portion of the logical note.
        orderedVoice.forEachIndexed { index, located ->
            if (located.event.id !in selectedIds) return@forEachIndexed
            val note = located.event as? ScoreEvent.Note ?: return@forEachIndexed
            if (note.tiedFromPrevious) {
                val previous = orderedVoice.getOrNull(index - 1)
                require(previous != null && previous.event.id in selectedIds &&
                    previous.event is ScoreEvent.Note && previous.event.tiedToNext &&
                    previous.event.pitches == note.pitches &&
                    previous.time + previous.event.duration == located.time) {
                    "Selecciona también el inicio de la nota ligada"
                }
            }
            if (note.tiedToNext) {
                val next = orderedVoice.getOrNull(index + 1)
                require(next != null && next.event.id in selectedIds &&
                    next.event is ScoreEvent.Note && next.event.tiedFromPrevious &&
                    next.event.pitches == note.pitches &&
                    located.time + note.duration == next.time) {
                    "Selecciona también el final de la nota ligada"
                }
            }
        }
        val selection = picked.sortedWith(compareBy<Located> { it.time }.thenBy { it.event.id })
        val start = selection.first().time
        val end = selection.maxOf { it.time + it.event.duration }
        val raw = selection.map { located ->
            val note = located.event as? ScoreEvent.Note
            CopiedEvent(located.time - start, located.event.duration,
                note?.pitches?.map { it.written }.orEmpty(),
                note?.tiedFromPrevious ?: false, note?.tiedToNext ?: false,
                note?.articulations ?: emptySet(), note?.dynamic)
        }
        // Coalesce a whole tied phrase into its logical note. Otherwise moving
        // a 5/4 phrase into 3/4 would retain unnecessary internal source bars.
        val normalized = mutableListOf<CopiedEvent>()
        raw.forEach { item ->
            val previous = normalized.lastOrNull()
            if (previous != null && previous.tiedToNext && item.tiedFromPrevious &&
                previous.writtenPitches.isNotEmpty() && previous.writtenPitches == item.writtenPitches &&
                previous.relativeAt + previous.duration == item.relativeAt) {
                normalized[normalized.lastIndex] = previous.copy(
                    duration = previous.duration + item.duration, tiedToNext = item.tiedToNext)
            } else normalized += item
        }
        return ScoreExcerpt(normalized, end - start)
    }
}

/**
 * One undoable paste. Preserves rhythmic gaps, chords and full tie chains; never
 * shifts or overwrites pre-existing notes. Cross-bar events are split safely.
 */
data class PasteExcerpt(
    val excerpt: ScoreExcerpt,
    val measureNumber: Int,
    val offset: Fraction,
    val voiceNumber: Int,
    val atEpochMs: Long,
    val staffId: String? = null,
    val idFactory: () -> String = { UUID.randomUUID().toString() }
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        require(voiceNumber in 1..2) { "Solo se admiten las voces 1 y 2" }
        require(excerpt.events.size <= 10000 && excerpt.length <= Fraction.of(10000)) {
            "El fragmento es demasiado largo"
        }
        // Validate the target before creating anything; a failed command changes no document.
        val origin = ScoreTimeline.absoluteAt(current, measureNumber, offset)
        val ready = if (voiceNumber == 2) EnableSecondVoice(atEpochMs, idFactory, staffId).apply(current)
            else current
        val transposition = ScoreStaffTargets.part(ready, staffId).instrument?.transposition
            ?: InstrumentTransposition()
        val generated = mutableMapOf<Int, MutableList<ScoreEvent>>()
        excerpt.events.forEach { copied ->
            require(copied.duration > Fraction.ZERO && copied.relativeAt >= Fraction.ZERO)
            val pitches = copied.writtenPitches.map { NotatedPitch.fromWritten(it, transposition) }
            require(pitches.map { it.concert.midi }.distinct().size == pitches.size) {
                "El acorde contiene alturas sonoras repetidas"
            }
            var remaining = copied.duration
            var at = origin + copied.relativeAt
            var firstPiece = true
            while (remaining > Fraction.ZERO) {
                val position = ScoreTimeline.momentAt(ready, at)
                val free = ScoreEditing.measureLength(ready, position.measureNumber) - position.offset
                val amount = minOf(free, remaining)
                val lastPiece = amount == remaining
                val event = if (pitches.isEmpty()) ScoreEvent.Rest(idFactory(), position.offset, amount)
                else ScoreEvent.Note(idFactory(), position.offset, amount, pitches,
                    tiedFromPrevious = copied.tiedFromPrevious || !firstPiece,
                    tiedToNext = copied.tiedToNext || !lastPiece,
                    articulations = if (firstPiece) copied.articulations else emptySet(),
                    dynamic = if (firstPiece) copied.dynamic else null)
                generated.getOrPut(position.measureNumber) { mutableListOf() } += event
                at += amount
                remaining -= amount
                firstPiece = false
            }
        }
        val updated = ScoreStaffTargets.withStaff(ready, staffId) { staff ->
            val measures = staff.measures.toMutableList()
            val last = generated.keys.maxOrNull() ?: return@withStaff staff
            while (measures.size < last) {
                val previous = measures.last()
                measures += Measure(idFactory(), measures.size + 1,
                    previous.voices.map { Voice(idFactory(), it.number, emptyList()) })
            }
            staff.copy(measures = measures.map { measure ->
                val pieces = generated[measure.number].orEmpty()
                if (pieces.isEmpty()) measure else measure.copy(voices = measure.voices.map { voice ->
                    if (voice.number != voiceNumber) voice else {
                        val combined = (voice.events + pieces).sortedWith(
                            compareBy<ScoreEvent> { it.at }.thenBy { it.id })
                        var end = Fraction.ZERO
                        combined.forEach { event ->
                            require(event.at >= end) {
                                "El fragmento se solapa con notas del compás ${measure.number}; no se ha pegado nada"
                            }
                            end = event.at + event.duration
                        }
                        voice.copy(events = combined)
                    }
                })
            })
        }
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

/** Erases full selected chords as rests, and removes selected rests as editable gaps. */
data class EraseSelectedEvents(
    val selectedIds: Set<String>, val atEpochMs: Long
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        // The same closure check as copy protects tie chains from being left dangling.
        ScoreSelection.copy(current, selectedIds)
        val staffId = ScoreStaffTargets.staffIdOfEvent(current, selectedIds.first())
        return ScoreStaffTargets.withStaff(current, staffId) { staff ->
            staff.copy(measures = staff.measures.map { measure ->
                measure.copy(voices = measure.voices.map { voice ->
                    voice.copy(events = voice.events.mapNotNull { event ->
                        if (event.id !in selectedIds) event else when (event) {
                            is ScoreEvent.Note -> ScoreEvent.Rest(event.id, event.at, event.duration)
                            is ScoreEvent.Rest -> null
                        }
                    })
                })
            })
        }.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}
