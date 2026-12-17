package org.partituras.core

/** Locate a part, staff or event by stable ID; legacy calls default to the first staff. */
object ScoreStaffTargets {
    fun staff(score: ScoreDocument, staffId: String? = null): Staff =
        if (staffId == null) score.parts.first().staves.first()
        else score.parts.asSequence().flatMap { it.staves.asSequence() }
            .firstOrNull { it.id == staffId }
            ?: throw IllegalArgumentException("No existe el pentagrama seleccionado")

    fun part(score: ScoreDocument, staffId: String? = null): ScorePart =
        if (staffId == null) score.parts.first()
        else score.parts.firstOrNull { part -> part.staves.any { it.id == staffId } }
            ?: throw IllegalArgumentException("No existe la parte seleccionada")

    /** Event IDs are globally unique (validated by ScoreValidator). */
    fun staffIdOfEvent(score: ScoreDocument, eventId: String): String =
        score.parts.asSequence().flatMap { it.staves.asSequence() }.firstOrNull { staff ->
            staff.measures.any { m -> m.voices.any { v -> v.events.any { it.id == eventId } } }
        }?.id ?: throw IllegalArgumentException("No existe el evento seleccionado")

    fun withStaff(score: ScoreDocument, staffId: String? = null, transform: (Staff) -> Staff): ScoreDocument {
        val targetId = staff(score, staffId).id
        return score.copy(parts = score.parts.map { part ->
            part.copy(staves = part.staves.map { staff ->
                if (staff.id == targetId) transform(staff) else staff
            })
        })
    }
}
