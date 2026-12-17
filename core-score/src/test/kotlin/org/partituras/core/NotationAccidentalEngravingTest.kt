package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class NotationAccidentalEngravingTest {
    private val majorC = KeySignature(0, Mode.MAJOR)
    private fun pitch(step: NoteStep, alteration: Int = 0, octave: Int = 4) =
        NotatedPitch.fromWritten(WrittenPitch(SpelledPitchClass(step, alteration), octave),
            InstrumentTransposition())
    private fun note(id: String, at: Fraction, vararg pitches: NotatedPitch) =
        ScoreEvent.Note(id, at, Fraction.ONE, pitches.toList())
    private fun voice(number: Int, vararg events: ScoreEvent) =
        Voice("v$number", number, events.toList())
    private fun measure(vararg voices: Voice) = Measure("m", 1, voices.toList())

    @Test fun closeAccidentalsInDifferentVoicesUseSeparateLanes() {
        val m = measure(voice(1, note("c", Fraction.ZERO, pitch(NoteStep.C, 1))),
            voice(2, note("d", Fraction.ZERO, pitch(NoteStep.D, 1))))
        val plan = NotationAccidentalEngraving.plan(m, majorC)
        assertEquals(2, plan.maxColumns)
        assertNotEquals(plan.column("c", 0), plan.column("d", 0))
        assertEquals(2, NotationChordEngraving.accidentalColumnsNeeded(m, majorC))
    }

    @Test fun identicalUnisonsAcrossVoicesPrintOneAccidental() {
        val m = measure(voice(1, note("top", Fraction.ZERO, pitch(NoteStep.F, 1))),
            voice(2, note("bottom", Fraction.ZERO, pitch(NoteStep.F, 1))))
        val p = NotationAccidentalEngraving.plan(m, majorC)
        assertEquals(1, p.maxColumns)
        assertEquals(0, p.column("top", 0))
        assertEquals(null, p.column("bottom", 0))
    }

    @Test fun accidentalStateCarriesFromOneVoiceToTheOtherInSameMeasure() {
        val m = measure(voice(1, note("first", Fraction.ZERO, pitch(NoteStep.C, 1))),
            voice(2, note("second", Fraction.ONE, pitch(NoteStep.C, 1))))
        val p = NotationAccidentalEngraving.plan(m, majorC)
        assertEquals(0, p.column("first", 0))
        assertEquals(null, p.column("second", 0))
    }

    @Test fun simultaneousOpposingAlterationsAreExplicitAndNextOnsetIsCautious() {
        val m = measure(voice(1,
                note("sharp", Fraction.ZERO, pitch(NoteStep.C, 1)),
                note("later", Fraction.ONE, pitch(NoteStep.C, 0))),
            voice(2, note("natural", Fraction.ZERO, pitch(NoteStep.C, 0))))
        val p = NotationAccidentalEngraving.plan(m, majorC)
        assertEquals(2, p.maxColumns)
        assertNotEquals(null, p.column("sharp", 0))
        assertNotEquals(null, p.column("natural", 0))
        assertNotEquals(p.column("sharp", 0), p.column("natural", 0))
        assertNotEquals(null, p.column("later", 0))
    }

    @Test fun orderOfInputVoicesAndEventsDoesNotChangeAccidentalLanes() {
        val a = note("a", Fraction.ZERO, pitch(NoteStep.C, 1))
        val b = note("b", Fraction.ZERO, pitch(NoteStep.D, 1))
        val c = note("c", Fraction.ONE, pitch(NoteStep.C, 1))
        val forward = listOf(1 to a, 2 to b, 1 to c)
        val reverse = listOf(1 to c, 2 to b, 1 to a)
        val p = NotationAccidentalEngraving.planEvents(forward, majorC)
        assertEquals(p, NotationAccidentalEngraving.planEvents(reverse, majorC))
    }

    @Test fun octaveAccidentalStateIsIndependent() {
        val m = measure(voice(1,
            note("low", Fraction.ZERO, pitch(NoteStep.G, 1, 3)),
            note("high", Fraction.ONE, pitch(NoteStep.G, 1, 4))))
        val p = NotationAccidentalEngraving.plan(m, majorC)
        assertEquals(0, p.column("low", 0))
        assertEquals(0, p.column("high", 0))
    }

    @Test fun keySignatureNaturalAndReturnToKeyAreHandled() {
        val key = KeySignature(1, Mode.MAJOR) // F# in signature
        val m = measure(voice(1,
            note("natural", Fraction.ZERO, pitch(NoteStep.F)),
            note("sharp", Fraction.ONE, pitch(NoteStep.F, 1)),
            note("repeat", Fraction.of(2), pitch(NoteStep.F, 1))))
        val p = NotationAccidentalEngraving.plan(m, key)
        assertNotEquals(null, p.column("natural", 0))
        assertNotEquals(null, p.column("sharp", 0))
        assertEquals(null, p.column("repeat", 0))
    }

    @Test fun distantVerticalAccidentalsCanShareLane() {
        val m = measure(voice(1, note("low", Fraction.ZERO, pitch(NoteStep.C, 1))),
            voice(2, note("high", Fraction.ZERO, pitch(NoteStep.A, 1))))
        val p = NotationAccidentalEngraving.plan(m, majorC)
        assertEquals(1, p.maxColumns)
        assertEquals(p.column("low", 0), p.column("high", 0))
    }

    @Test fun restsDoNotAffectAccidentalsOrMutateInput() {
        val rest = ScoreEvent.Rest("r", Fraction.ZERO, Fraction.ONE)
        val m = measure(voice(1, rest), voice(2, note("n", Fraction.ONE, pitch(NoteStep.E, 1))))
        val before = m.copy()
        val p = NotationAccidentalEngraving.plan(m, majorC)
        assertEquals(1, p.maxColumns)
        assertEquals(null, p.column("r", 0))
        assertEquals(before, m)
    }
}
