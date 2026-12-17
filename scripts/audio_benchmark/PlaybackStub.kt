package org.partituras.core
object ScoreExpression { const val DEFAULT_VELOCITY = 90 }
data class ScheduledNote(val midi: Int, val startSeconds: Double, val durationSeconds: Double,
 val sourceEventId: String, val measureNumber: Int, val gmProgramZeroBased: Int = 0,
 val velocity: Int = ScoreExpression.DEFAULT_VELOCITY)
data class MetronomeClick(val startSeconds: Double, val accent: Boolean)
data class PlaybackPlan(val notes: List<ScheduledNote>, val measures: List<Any>, val totalSeconds: Double,
 val clicks: List<MetronomeClick> = emptyList())
