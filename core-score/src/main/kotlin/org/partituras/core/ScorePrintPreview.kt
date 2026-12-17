package org.partituras.core

/** Concise deterministic outline shown before exporting or printing a multi-page score. */
data class ScorePrintPageSummary(
    val number: Int,
    val firstMeasure: Int,
    val lastMeasure: Int,
    val systemCount: Int
) {
    val measureLabel: String
        get() = if (firstMeasure == lastMeasure) "compás $firstMeasure"
            else "compases $firstMeasure–$lastMeasure"
}

object ScorePrintPreview {
    fun pages(plan: ScorePrintPlan): List<ScorePrintPageSummary> = plan.pages.map { page ->
        val measures = page.systems.flatMap { it.bars }.map { it.measureNumber }
        require(measures.isNotEmpty()) { "La página ${page.number} no contiene compases." }
        ScorePrintPageSummary(page.number, measures.first(), measures.last(), page.systems.size)
    }
}
