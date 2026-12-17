package org.partituras.core

/** Layout-only references: the underlying measures and event IDs are not copied or altered. */
data class NotationStaffRow(
    val partId: String,
    val partName: String,
    val staffNumber: Int,
    val staff: Staff
)

/** A common time-axis for displaying all parts as one notated system. */
object ScoreSystems {
    fun staffRows(score: ScoreDocument): List<NotationStaffRow> =
        score.parts.flatMap { part ->
            part.staves.mapIndexed { index, staff ->
                NotationStaffRow(part.id, part.name, index + 1, staff)
            }
        }

    /** Other staves need not contain the measure yet; render missing ones blank. */
    fun measureNumbers(score: ScoreDocument): IntRange =
        1..score.parts.flatMap { it.staves }.maxOf { staff ->
            staff.measures.lastOrNull()?.number ?: 1
        }

    fun measure(staff: Staff, number: Int): Measure? =
        staff.measures.firstOrNull { it.number == number }
}
