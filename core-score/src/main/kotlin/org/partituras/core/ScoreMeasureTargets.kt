package org.partituras.core

/** An explicit measure is never allowed to fall back to appending at score end. */
sealed interface MeasureWritingTarget {
    data class ReplaceRest(val eventId: String, val at: Fraction) : MeasureWritingTarget
    data class InsertGap(val at: Fraction) : MeasureWritingTarget
}

object ScoreMeasureTargets {
    /** Earliest writable slot in the requested voice; no notes are overwritten. */
    fun firstAvailable(score: ScoreDocument, staffId: String, voiceNumber: Int,
                       measureNumber: Int, duration: Fraction): MeasureWritingTarget? {
        require(duration > Fraction.ZERO)
        val measure = ScoreStaffTargets.staff(score, staffId).measures.firstOrNull {
            it.number == measureNumber
        } ?: return null
        val rest = measure.voices.firstOrNull { it.number == voiceNumber }?.events.orEmpty()
            .filterIsInstance<ScoreEvent.Rest>()
            .filter { it.duration >= duration }
            .minByOrNull { it.at }
        val gap = PositionEditing.gaps(score, measureNumber, voiceNumber, staffId)
            .filter { it.length >= duration }.minByOrNull { it.start }
        return when {
            rest == null && gap == null -> null
            rest != null && (gap == null || rest.at <= gap.start) ->
                MeasureWritingTarget.ReplaceRest(rest.id, rest.at)
            else -> MeasureWritingTarget.InsertGap(gap!!.start)
        }
    }
}
