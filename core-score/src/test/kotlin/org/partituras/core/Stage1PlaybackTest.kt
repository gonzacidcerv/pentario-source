package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class Stage1PlaybackTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)

    @Test fun tempoChangesRespectFiveFourAndSoundTiming() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), bpm = 120, nowMs = 100L)
        score = AppendMusic(listOf(c), Fraction.of(5), 100L).apply(score)
        score = AppendMusic(listOf(c), Fraction.ONE, 100L).apply(score)
        score = score.copy(tempoChanges = listOf(TempoChange(MusicalMoment(2), 60)))
        val plan = ScorePlayback.plan(score)
        assertEquals(0.0, plan.measures[0].startSeconds, 1e-9)
        assertEquals(2.5, plan.measures[1].startSeconds, 1e-9)
        assertEquals(listOf(2.5, 1.0), plan.notes.map { it.durationSeconds })
        assertEquals(listOf(0.0, 2.5), plan.notes.map { it.startSeconds })
        assertEquals(2, plan.measureAt(4.0))
    }

    @Test fun tiedAcrossTempoChangeIsOneContinuousNote() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), bpm = 120, nowMs = 100L)
        score = AppendMusic(listOf(c), Fraction.of(6), 100L).apply(score)
        score = score.copy(tempoChanges = listOf(TempoChange(MusicalMoment(2), 60)))
        assertEquals(1, ScorePlayback.plan(score).notes.size)
        assertEquals(3.5, ScorePlayback.plan(score).notes.single().durationSeconds, 1e-9)
    }
}
