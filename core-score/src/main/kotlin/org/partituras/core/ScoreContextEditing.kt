package org.partituras.core

/** Safe changes at bar boundaries; no notes are moved or deleted. */
data class ChangeMeterAt(val measure: Int, val newMeter: Meter, val atEpochMs: Long) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val maxMeasure = current.parts.maxOf { p -> p.staves.maxOf { it.measures.size } }
        require(measure in 1..maxMeasure) { "El compás seleccionado no existe" }
        val prev = if (measure > 1) ScoreEditing.meterAt(current, measure - 1) else null
        val changes = current.meterChanges.filterNot { it.at.measureNumber == measure }
        val updated = if (measure == 1) current.copy(initialMeter = newMeter, meterChanges = changes)
            else current.copy(meterChanges = (changes +
                listOfNotNull(if (newMeter != prev) MeterChange(MusicalMoment(measure), newMeter) else null))
                .sortedBy { it.at.measureNumber })
        // Unlike a reflow, this rejects any existing note that would overrun a shorter bar.
        try { ScoreValidator.requireValid(updated) } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("El cambio de compás no cabe con los eventos actuales: ${e.message}", e)
        }
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

data class ChangeTempoAt(val measure: Int, val newBpm: Int, val atEpochMs: Long) : ScoreCommand {
    init { require(newBpm in 20..400) }
    override fun apply(current: ScoreDocument): ScoreDocument {
        val maxMeasure = current.parts.maxOf { p -> p.staves.maxOf { it.measures.size } }
        require(measure in 1..maxMeasure) { "El compás seleccionado no existe" }
        val prev = if (measure > 1) current.tempoChanges
            .filter { it.at.measureNumber < measure }.maxByOrNull { it.at.measureNumber }?.bpm
            ?: current.initialTempoBpm else null
        val changes = current.tempoChanges.filterNot { it.at.measureNumber == measure }
        val updated = if (measure == 1) current.copy(initialTempoBpm = newBpm, tempoChanges = changes)
            else current.copy(tempoChanges = (changes +
                listOfNotNull(if (newBpm != prev) TempoChange(MusicalMoment(measure), newBpm) else null))
                .sortedBy { it.at.measureNumber })
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

data class ChangeStaffClefAt(
    val staffId: String, val measure: Int, val newClef: Clef, val atEpochMs: Long
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val staff = ScoreStaffTargets.staff(current, staffId)
        require(measure in 1..staff.measures.size) { "El compás seleccionado no existe en este pentagrama" }
        val prior = if (measure > 1) ScoreEditing.clefAt(staff, measure - 1) else null
        val updated = ScoreStaffTargets.withStaff(current, staffId) { original ->
            val changes = original.clefChanges.filterNot { it.measureNumber == measure }
            if (measure == 1) original.copy(clef = newClef, clefChanges = changes)
            else original.copy(clefChanges = (changes +
                listOfNotNull(if (newClef != prior) StaffClefChange(measure, newClef) else null))
                .sortedBy { it.measureNumber })
        }
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}


/** Anacrusa: shorten only the first written bar. Reject edits that would cut notes. */
data class ChangePickupLength(val newLength: Fraction?, val atEpochMs: Long) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val updated = current.copy(pickupLength = newLength)
        try { ScoreValidator.requireValid(updated) } catch (e: IllegalArgumentException) {
            throw IllegalArgumentException("La anacrusa no cabe con los eventos actuales: ${e.message}", e)
        }
        return updated.copy(modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}
