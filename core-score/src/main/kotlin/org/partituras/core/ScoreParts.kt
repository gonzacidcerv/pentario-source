package org.partituras.core

import java.util.UUID

/** Non-destructive part and staff management. These commands are undoable. */
object ScoreParts {
    fun isEmpty(staff: Staff): Boolean = staff.measures.all { measure ->
        measure.voices.all { it.events.isEmpty() }
    }

    fun emptyMeasures(count: Int, idFactory: () -> String): List<Measure> =
        (1..count).map { index ->
            Measure(idFactory(), index, listOf(Voice(idFactory(), 1, emptyList())))
        }
}

data class AddPart(
    val name: String,
    val clef: Clef,
    val atEpochMs: Long,
    val idFactory: () -> String = { UUID.randomUUID().toString() }
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Escribe el nombre de la parte" }
        require(current.parts.size < 32) { "Máximo 32 partes" }
        val count = current.parts.flatMap { it.staves }.maxOf { it.measures.size }
        val part = ScorePart(idFactory(), trimmed, null,
            listOf(Staff(idFactory(), clef, ScoreParts.emptyMeasures(count, idFactory))))
        return current.copy(parts = current.parts + part,
            modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

data class AddStaff(
    val partId: String,
    val clef: Clef,
    val atEpochMs: Long,
    val idFactory: () -> String = { UUID.randomUUID().toString() }
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val part = current.parts.firstOrNull { it.id == partId }
            ?: throw IllegalArgumentException("Parte no encontrada")
        require(part.staves.size < 4) { "Máximo 4 pentagramas por parte" }
        val count = current.parts.flatMap { it.staves }.maxOf { it.measures.size }
        val added = Staff(idFactory(), clef, ScoreParts.emptyMeasures(count, idFactory))
        return current.copy(parts = current.parts.map {
            if (it.id == partId) part.copy(staves = part.staves + added) else it
        }, modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

data class RenamePart(val partId: String, val name: String, val atEpochMs: Long) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Escribe el nombre de la parte" }
        require(current.parts.any { it.id == partId }) { "Parte no encontrada" }
        return current.copy(parts = current.parts.map { if (it.id == partId) it.copy(name = trimmed) else it },
            modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

data class ChangeStaffClef(val staffId: String, val clef: Clef, val atEpochMs: Long) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val updated = ScoreStaffTargets.withStaff(current, staffId) { it.copy(clef = clef) }
        return if (updated == current) current else updated.copy(
            modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

/** A user can only delete an empty part, never discard recorded music by mistake. */
data class RemoveEmptyPart(val partId: String, val atEpochMs: Long) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        require(current.parts.size > 1) { "No puedes eliminar la única parte" }
        val part = current.parts.firstOrNull { it.id == partId }
            ?: throw IllegalArgumentException("Parte no encontrada")
        require(part.staves.all(ScoreParts::isEmpty)) { "Esta parte contiene notas o silencios" }
        return current.copy(parts = current.parts.filterNot { it.id == partId },
            modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

/** Remove only an empty staff and preserve at least one staff per part. */
data class RemoveEmptyStaff(val staffId: String, val atEpochMs: Long) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val part = ScoreStaffTargets.part(current, staffId)
        require(part.staves.size > 1) { "La parte necesita un pentagrama como mínimo" }
        val staff = ScoreStaffTargets.staff(current, staffId)
        require(ScoreParts.isEmpty(staff)) { "Este pentagrama contiene notas o silencios" }
        return current.copy(parts = current.parts.map { p -> if (p.id == part.id) {
            p.copy(staves = p.staves.filterNot { it.id == staffId })
        } else p }, modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}

/** Select an offline timbre without silently retuning existing written or sounding notes.
 * Instrumental transposition is a separate musical operation.
 */
data class SetPartTimbre(
    val partId: String,
    val instrumentName: String?,
    val gmProgramZeroBased: Int?,
    val atEpochMs: Long
) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        require(current.parts.any { it.id == partId }) { "Parte no encontrada" }
        require(gmProgramZeroBased == null || gmProgramZeroBased in 0..127) { "Programa fuera de rango" }
        if (gmProgramZeroBased != null) require(!instrumentName.isNullOrBlank()) {
            "El instrumento debe tener nombre"
        }
        val parts = current.parts.map { part ->
            if (part.id != partId) part else {
                val previous = part.instrument
                val transposition = previous?.transposition ?: InstrumentTransposition()
                val assigned = when {
                    gmProgramZeroBased != null -> InstrumentAssignment(instrumentName!!.trim(),
                        gmProgramZeroBased, transposition)
                    // Preserve written vs sounding pitch relationship even if this part
                    // had been configured as a transposing instrument previously.
                    transposition.soundingMinusWritten != 0 ->
                        InstrumentAssignment("Sin timbre seleccionado", null, transposition)
                    else -> null
                }
                part.copy(instrument = assigned)
            }
        }
        return current.copy(parts = parts,
            modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
    }
}
