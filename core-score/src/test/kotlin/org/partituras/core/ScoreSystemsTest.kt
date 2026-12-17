package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScoreSystemsTest {
    @Test fun allPartsAndStavesKeepTheirOrderAndIdentity() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1L)
        score = AddStaff(score.parts.first().id, Clef.BASS, 2L).apply(score)
        score = AddPart("Flauta", Clef.TREBLE, 3L).apply(score)
        val rows = ScoreSystems.staffRows(score)
        assertEquals(3, rows.size)
        assertEquals(listOf(1, 2, 1), rows.map { it.staffNumber })
        assertEquals(listOf("Parte 1", "Parte 1", "Flauta"), rows.map { it.partName })
        assertEquals(score.parts.flatMap { it.staves }.map { it.id }, rows.map { it.staff.id })
    }

    @Test fun scoreSystemUsesLongestStaffWithoutInventingPersistentMeasures() {
        val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1L)
        score = AddStaff(score.parts.first().id, Clef.BASS, 2L).apply(score)
        val secondId = score.parts.first().staves[1].id
        score = AppendToVoice(1, listOf(c), Fraction.of(11), 3L, staffId = secondId).apply(score)
        assertEquals((1..3).toList(), ScoreSystems.measureNumbers(score).toList())
        val first = score.parts.first().staves.first()
        assertNull(ScoreSystems.measure(first, 3))
        val second = ScoreStaffTargets.staff(score, secondId)
        assertTrue(ScoreSystems.measure(second, 3) != null)
        assertEquals(1, first.measures.size)
        ScoreValidator.requireValid(score)
    }

    @Test fun systemDoesNotDependOnTempoOrPlaybackAndHasNoSideEffects() {
        val original = ScoreFactory.empty(nowMs = 1L)
        val rows = ScoreSystems.staffRows(original)
        val measures = ScoreSystems.measureNumbers(original)
        assertEquals(1, rows.size)
        assertEquals(1, measures.last)
        assertEquals(original.parts.first().staves.first().measures.first(),
            ScoreSystems.measure(rows.first().staff, 1))
        assertEquals(original, original.copy())
    }
}
