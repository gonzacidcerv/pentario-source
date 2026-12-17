package org.partituras.core

/** Shared, precise timing for the offline synthesizer and standard MIDI expansion. */
data class ScheduledNote(
    val midi: Int,
    val startSeconds: Double,
    val durationSeconds: Double,
    val sourceEventId: String,
    val measureNumber: Int,
    /** General MIDI program of the sounding part; default keeps old callers compatible. */
    val gmProgramZeroBased: Int = 0,
    val velocity: Int = ScoreExpression.DEFAULT_VELOCITY
)

data class MeasureMarker(val number: Int, val startSeconds: Double)
/** Clicks follow the written denominator: 5/4 has five quarter clicks,
 * 7/8 seven eighth clicks; the first of each bar is accented.
 */
data class MetronomeClick(val startSeconds: Double, val accent: Boolean)

data class PlaybackPlan(
    val notes: List<ScheduledNote>,
    /** A measure number can occur TWICE when the score contains |: :| or volta brackets. */
    val measures: List<MeasureMarker>,
    val totalSeconds: Double,
    /** Empty unless the user enabled the metronome. */
    val clicks: List<MetronomeClick> = emptyList()
) {
    fun measureAt(seconds: Double): Int =
        measures.lastOrNull { it.startSeconds <= seconds + 0.000001 }?.number ?: 1
}

object ScorePlayback {
    /** The FIRST visit is used for play-from-cursor in a repeated passage. */
    fun firstVisitSeconds(plan: PlaybackPlan, measureNumber: Int): Double =
        plan.measures.firstOrNull { it.number == measureNumber }?.startSeconds
            ?: throw IllegalArgumentException("El compás $measureNumber no está en la reproducción")

    /** Exact cursor seek, based on the tempo of the first matching play-order visit. */
    fun secondsAt(score: ScoreDocument, plan: PlaybackPlan,
                  measureNumber: Int, quarterOffset: Fraction): Double {
        val marker = firstVisitSeconds(plan, measureNumber)
        require(quarterOffset >= Fraction.ZERO &&
            quarterOffset < ScoreEditing.measureLength(score, measureNumber)) {
            "El cursor está fuera del compás"
        }
        val bpm = score.tempoChanges.lastOrNull { it.at.measureNumber <= measureNumber }?.bpm
            ?: score.initialTempoBpm
        return marker + quarterOffset.toDouble() * 60.0 / bpm
    }

    /** Build the entire expanded score or a rehearsal range of WRITTEN measures.
     * A range preserves repeat visits which fall inside it, but never includes
     * material outside its bounds. A loop repeats this finite plan in the player.
     */
    fun plan(score: ScoreDocument, range: IntRange? = null, metronome: Boolean = false): PlaybackPlan {
        ScoreValidator.requireValid(score)
        val fullOrder = ScoreRepeats.playOrder(score)
        if (range != null) {
            require(range.first >= 1 && range.last >= range.first &&
                range.last <= fullOrder.maxOrNull()!!) { "Intervalo de ensayo fuera de la partitura" }
        }
        val order = if (range == null) fullOrder else fullOrder.filter { it in range }
        require(order.isNotEmpty()) { "No hay compases para reproducir" }
        val markers = ArrayList<MeasureMarker>(order.size)
        val tempos = ArrayList<Int>(order.size)
        var cursorSeconds = 0.0
        for (number in order) {
            markers += MeasureMarker(number, cursorSeconds)
            val bpm = score.tempoChanges.lastOrNull { it.at.measureNumber <= number }?.bpm
                ?: score.initialTempoBpm
            tempos += bpm
            cursorSeconds += ScoreEditing.measureLength(score, number).toDouble() * 60.0 / bpm
        }
        val clicks = if (metronome) buildList {
            for ((slot, number) in order.withIndex()) {
                val meter = ScoreEditing.meterAt(score, number)
                val bpm = tempos[slot]
                val beatLength = 4.0 / meter.denominator
                for (beat in 0 until meter.numerator) {
                    val beatOffset = beat * beatLength
                    if (beatOffset < ScoreEditing.measureLength(score, number).toDouble() - 1e-10)
                        add(MetronomeClick(markers[slot].startSeconds +
                            beatOffset * 60.0 / bpm, beat == 0))
                }
            }
        } else emptyList()
        val notes = mutableListOf<ScheduledNote>()
        score.parts.forEach { part ->
            part.staves.forEach { staff ->
                val voices = staff.measures.flatMap { it.voices }.map { it.number }.distinct()
                for (voiceNumber in voices) {
                    val sustained = mutableMapOf<Int, Int>() // MIDI note -> note index
                    var currentDynamic: DynamicMark? = null
                    for ((slot, number) in order.withIndex()) {
                        if (slot > 0 && number != order[slot - 1] + 1) sustained.clear()
                        val secondsPerQuarter = 60.0 / tempos[slot]
                        val measureStart = markers[slot].startSeconds
                        val events = staff.measures.getOrNull(number - 1)?.voices
                            ?.firstOrNull { it.number == voiceNumber }?.events.orEmpty()
                        events.sortedBy { it.at }.forEach { event ->
                            when (event) {
                                is ScoreEvent.Rest -> sustained.clear()
                                is ScoreEvent.Note -> {
                                    if (event.dynamic != null) currentDynamic = event.dynamic
                                    val velocity = ScoreExpression.velocity(currentDynamic, event.articulations)
                                    val start = measureStart + event.at.toDouble() * secondsPerQuarter
                                    val length = event.duration.toDouble() * secondsPerQuarter
                                    if (!event.tiedFromPrevious) sustained.clear()
                                    event.pitches.forEach { pitch ->
                                        val midi = pitch.concert.midi
                                        val prior = if (event.tiedFromPrevious) sustained[midi] else null
                                        if (prior != null) {
                                            val old = notes[prior]
                                            notes[prior] = old.copy(durationSeconds = start + length - old.startSeconds)
                                        } else {
                                            sustained[midi] = notes.size
                                            notes += ScheduledNote(midi, start,
                                                length * ScoreExpression.gate(event), event.id, number,
                                                part.instrument?.gmProgramZeroBased ?: 0, velocity)
                                        }
                                    }
                                    if (!event.tiedToNext) sustained.clear()
                                }
                            }
                        }
                    }
                }
            }
        }
        return PlaybackPlan(notes.sortedWith(compareBy({ it.startSeconds }, { it.midi })),
            markers, cursorSeconds, clicks)
    }
}

fun Fraction.toDouble(): Double = numerator.toDouble() / denominator.toDouble()
