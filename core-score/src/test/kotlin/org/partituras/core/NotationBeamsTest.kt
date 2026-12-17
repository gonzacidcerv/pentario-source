package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class NotationBeamsTest {
    private fun note(id: String, start: Fraction, duration: Fraction): ScoreEvent.Note =
        ScoreEvent.Note(id, start, duration, emptyList())
    private fun rest(id: String, start: Fraction, duration: Fraction): ScoreEvent.Rest =
        ScoreEvent.Rest(id, start, duration)
    private fun measure(vararg voices: Voice) = Measure("m", 1, voices.toList())
    private fun voice(number: Int, vararg events: ScoreEvent) = Voice("voice-$number", number, events.toList())
    private val e = Fraction.of(1, 2)
    private val s = Fraction.of(1, 4)

    @Test fun eighthsGroupInsideQuarterBeatsButNeverAcrossBeatBoundary() {
        val m = measure(voice(1,
            note("a", Fraction.ZERO, e), note("b", e, e),
            note("c", Fraction.ONE, e), note("d", Fraction.of(3, 2), e)))
        val groups = NotationBeams.groups(m, Meter(4, 4))
        assertEquals(listOf(listOf("a", "b"), listOf("c", "d")), groups.map { it.noteIds })
        assertEquals(listOf(listOf(1, 1), listOf(1, 1)), groups.map { it.levels })
    }

    @Test fun sixEightIsDividedIntoTwoDottedQuarterGroups() {
        val notes = (0..5).map { note("n$it", e * Fraction.of(it.toLong()), e) }
        val m = measure(voice(1, *notes.toTypedArray()))
        // Construct explicitly to verify exact boundaries with rational arithmetic.
        assertEquals(listOf(Fraction.of(3, 2), Fraction.of(3, 2)), NotationBeams.beatGroups(Meter(6, 8)))
        assertEquals(listOf(listOf("n0", "n1", "n2"), listOf("n3", "n4", "n5")),
            NotationBeams.groups(m, Meter(6, 8)).map { it.noteIds })
    }

    @Test fun fiveFourAndSevenEightUsePredictableButDifferentBeats() {
        assertEquals(List(5) { Fraction.ONE }, NotationBeams.beatGroups(Meter(5, 4)))
        assertEquals(listOf(Fraction.ONE, Fraction.ONE, Fraction.of(3, 2)), NotationBeams.beatGroups(Meter(7, 8)))
        val beats = (0..6).map { note("n$it", e * Fraction.of(it.toLong()), e) }
        assertEquals(listOf(listOf("n0", "n1"), listOf("n2", "n3"), listOf("n4", "n5", "n6")),
            NotationBeams.groups(measure(voice(1, *beats.toTypedArray())), Meter(7, 8)).map { it.noteIds })
    }

    @Test fun restsGapsAndVoicesMustNeverMergeIntoOtherGroups() {
        val m = measure(
            voice(1, note("a", Fraction.ZERO, s), note("b", s, s),
                rest("r", e, s), note("c", Fraction.of(3, 4), s),
                note("d", Fraction.ONE, e)),
            voice(2, note("v2a", Fraction.ZERO, e), note("v2b", e, e))
        )
        val groups = NotationBeams.groups(m, Meter(4, 4))
        assertEquals(listOf(listOf("a", "b"), listOf("v2a", "v2b")), groups.map { it.noteIds })
        assertEquals(listOf(1, 2), groups.map { it.voiceNumber })
    }

    @Test fun mixedSixteenthsAndDottedFiguresRetainCorrectBeamLevels() {
        val dotted = Fraction.of(3, 4)
        val m = measure(voice(1, note("a", Fraction.ZERO, dotted), note("b", dotted, s)))
        val group = NotationBeams.groups(m, Meter(4, 4)).single()
        assertEquals(listOf("a", "b"), group.noteIds)
        assertEquals(listOf(1, 2), group.levels)
        assertEquals(0, NotationBeams.beamLevel(Fraction.of(5, 8)))
        assertEquals(3, NotationBeams.beamLevel(Fraction.of(1, 8)))
    }

    @Test fun eventsAtLaterMeasuresCanBeGroupedWithoutChangingData() {
        val before = measure(voice(1, note("a", Fraction.ZERO, e), note("b", e, e)))
        val after = NotationBeams.groups(before, Meter(3, 4))
        assertEquals(listOf("a", "b"), after.single().noteIds)
        assertEquals(2, before.voices.single().events.size)
        assertTrue(NotationBeams.groups(measure(voice(1, rest("r", Fraction.ZERO, Fraction.ONE))), Meter(3, 4)).isEmpty())
    }
}
