package org.partituras.core

/** Which measure and written note events must be highlighted at an audible instant. */
data class PlaybackFocus(
    val measureNumber: Int,
    val soundingEventIds: Set<String>,
    /** Playhead position from the start of this measure, expressed in quarter notes. */
    val quarterOffset: Double = 0.0
)

/**
 * Resolve playback to the actual NOTATED fragments in the current measure.
 * A note tied across a bar is one sound in [PlaybackPlan] but has a different
 * engraved ID on each side of the bar; highlighting those individual fragments
 * is intentional. Rests and free gaps never light up.
 *
 * Both the synthesizer and this cursor use the same per-measure tempo markers.
 * Keeping the calculation in the music core makes its timing testable off-device.
 */
object ScorePlaybackFocus {
    fun at(score: ScoreDocument, plan: PlaybackPlan, seconds: Double): PlaybackFocus {
        if (plan.measures.isEmpty()) return PlaybackFocus(1, emptySet())
        val safeSeconds = seconds.coerceIn(0.0, plan.totalSeconds)
        // Repeat visits have the SAME written measure number but DIFFERENT time spans.
        // Resolve by the timeline index, never indexOfFirst(number).
        val index = plan.measures.indexOfLast { it.startSeconds <= safeSeconds + 0.000001 }
        if (index < 0) return PlaybackFocus(1, emptySet())
        val measureNumber = plan.measures[index].number
        if (safeSeconds >= plan.totalSeconds) return PlaybackFocus(measureNumber, emptySet())
        val start = plan.measures[index].startSeconds
        val end = plan.measures.getOrNull(index + 1)?.startSeconds ?: plan.totalSeconds
        if (end <= start) return PlaybackFocus(measureNumber, emptySet())

        val length = ScoreEditing.measureLength(score, measureNumber).toDouble()
        val beat = ((safeSeconds - start) / (end - start)) * length
        val sounding = score.parts.asSequence()
            .flatMap { it.staves.asSequence() }
            .mapNotNull { staff -> staff.measures.firstOrNull { it.number == measureNumber } }
            .flatMap { measure -> measure.voices.asSequence() }
            .flatMap { voice -> voice.events.asSequence() }
            .filterIsInstance<ScoreEvent.Note>()
            .filter { note ->
                // Half-open intervals: at a note boundary, only the NEW note lights up.
                val begin = note.at.toDouble()
                val finish = (note.at + note.duration).toDouble()
                beat >= begin - 1e-8 && beat < finish - 1e-8
            }
            .map { it.id }
            .toSet()
        return PlaybackFocus(measureNumber, sounding, beat.coerceIn(0.0, length))
    }
}
