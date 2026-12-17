package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class PlaybackFocusTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)
    private fun events(s: ScoreDocument, bar: Int, voice: Int = 1): List<ScoreEvent> =
        s.parts.first().staves.first().measures[bar - 1].voices.first { it.number == voice }.events

    @Test fun onlyAudibleNotesAreHighlightedNotRestsOrGaps() {
        var score = ScoreFactory.empty(meter = Meter(4, 4), bpm = 120, nowMs = 1L)
        score = AppendToVoice(1, listOf(c), Fraction.ONE, 2L).apply(score)
        score = AppendToVoice(1, emptyList(), Fraction.ONE, 3L).apply(score)
        score = AppendToVoice(1, listOf(e), Fraction.ONE, 4L).apply(score)
        val first = events(score, 1)[0].id
        val last = events(score, 1)[2].id
        val plan = ScorePlayback.plan(score)
        assertEquals(setOf(first), ScorePlaybackFocus.at(score, plan, 0.1).soundingEventIds)
        assertEquals(1.0, ScorePlaybackFocus.at(score, plan, 0.5).quarterOffset, 1e-9)
        assertEquals(emptySet<String>(), ScorePlaybackFocus.at(score, plan, 0.7).soundingEventIds)
        assertEquals(setOf(last), ScorePlaybackFocus.at(score, plan, 1.1).soundingEventIds)
        assertEquals(emptySet<String>(), ScorePlaybackFocus.at(score, plan, 1.8).soundingEventIds)
    }

    @Test fun connectedTieHighlightsCurrentBarNotOriginalFragment() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), bpm = 120, nowMs = 1L)
        score = AppendToVoice(1, listOf(c), Fraction.of(6), 2L).apply(score)
        val first = events(score, 1).single().id
        val second = events(score, 2).single().id
        val plan = ScorePlayback.plan(score)
        assertEquals(1, ScorePlaybackFocus.at(score, plan, 2.45).measureNumber)
        assertEquals(setOf(first), ScorePlaybackFocus.at(score, plan, 2.45).soundingEventIds)
        assertEquals(2, ScorePlaybackFocus.at(score, plan, 2.5).measureNumber)
        assertEquals(setOf(second), ScorePlaybackFocus.at(score, plan, 2.5).soundingEventIds)
        assertEquals(emptySet<String>(), ScorePlaybackFocus.at(score, plan, 3.1).soundingEventIds)
    }

    @Test fun parallelVoicesHighlightEverySoundingEventAndRespectOffsets() {
        var score = ScoreFactory.empty(meter = Meter(4, 4), bpm = 120, nowMs = 1L)
        score = AppendToVoice(1, listOf(c), Fraction.of(2), 2L).apply(score)
        score = AppendToVoice(2, listOf(e), Fraction.ONE, 3L).apply(score)
        val a = events(score, 1, 1).single().id
        val b = events(score, 1, 2).single().id
        val plan = ScorePlayback.plan(score)
        assertEquals(setOf(a, b), ScorePlaybackFocus.at(score, plan, 0.3).soundingEventIds)
        assertEquals(setOf(a), ScorePlaybackFocus.at(score, plan, 0.8).soundingEventIds)
        assertEquals(emptySet<String>(), ScorePlaybackFocus.at(score, plan, 1.8).soundingEventIds)
    }

    @Test fun timingUsesTempoMapAndDoesNotShowNotesAfterEnd() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), bpm = 120, nowMs = 1L)
        score = AppendToVoice(1, listOf(c), Fraction.of(5), 2L).apply(score)
        score = AppendToVoice(1, listOf(e), Fraction.ONE, 3L).apply(score)
        score = score.copy(tempoChanges = listOf(TempoChange(MusicalMoment(2), 60)))
        val second = events(score, 2).single().id
        val plan = ScorePlayback.plan(score)
        assertEquals(setOf(second), ScorePlaybackFocus.at(score, plan, 3.0).soundingEventIds)
        // At measure 2 (60 BPM), 0.5 seconds corresponds to half a quarter note.
        assertEquals(0.5, ScorePlaybackFocus.at(score, plan, 3.0).quarterOffset, 1e-9)
        assertEquals(emptySet<String>(), ScorePlaybackFocus.at(score, plan, 3.6).soundingEventIds)
        assertEquals(emptySet<String>(), ScorePlaybackFocus.at(score, plan, plan.totalSeconds).soundingEventIds)
    }

    @Test fun emptyScoreAndBeforeStartAreSafe() {
        val score = ScoreFactory.empty(nowMs = 1L)
        val plan = ScorePlayback.plan(score)
        assertEquals(PlaybackFocus(1, emptySet()), ScorePlaybackFocus.at(score, plan, -15.0))
    }
}
