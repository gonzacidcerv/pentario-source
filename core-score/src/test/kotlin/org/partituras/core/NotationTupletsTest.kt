package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class NotationTupletsTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val d = WrittenPitch(SpelledPitchClass(NoteStep.D), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)

    private fun events(score: ScoreDocument) =
        score.parts.first().staves.first().measures.first().voices.first().events

    @Test fun exactTripletDurationsHaveTheCorrectWrittenFigure() {
        assertEquals(NotatedDuration(Fraction.ONE, 0, true),
            NotationDurations.ofLength(Fraction.of(2, 3)))
        assertEquals(NotatedDuration(Fraction.of(1, 2), 0, true),
            NotationDurations.ofLength(Fraction.of(1, 3)))
        assertEquals(NotatedDuration(Fraction.of(1, 4), 0, true),
            NotationDurations.ofLength(Fraction.of(1, 6)))
        assertEquals(Fraction.of(1, 12), NotationDurations.tripletLength(Fraction.of(1, 8)))
        assertTrue(runCatching { NotationDurations.tripletLength(Fraction.of(2)) }.isFailure)
        assertEquals(NotatedDuration(Fraction.of(1, 2), 1),
            NotationDurations.ofLength(Fraction.of(3, 4)))
    }

    @Test fun threeEighthTripletsOccupyOneQuarterWithoutRounding() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), bpm = 120, nowMs = 10)
        listOf(c, d, e).forEachIndexed { index, pitch ->
            score = AppendMusic(listOf(pitch), Fraction.of(1, 3), 11L + index).apply(score)
        }
        ScoreValidator.requireValid(score)
        val sequence = events(score)
        assertEquals(listOf(Fraction.ZERO, Fraction.of(1, 3), Fraction.of(2, 3)),
            sequence.map { it.at })
        assertEquals(Fraction.ONE, ScoreEditing.nextCursor(score).offset)
        assertEquals(1, NotationTuplets.groups(score.parts.first().staves.first().measures.first()).size)
        val group = NotationTuplets.groups(score.parts.first().staves.first().measures.first()).single()
        assertTrue(group.complete)
        assertEquals(sequence.map { it.id }, group.eventIds)
        assertEquals(listOf(0.0, 1.0 / 6, 1.0 / 3),
            ScorePlayback.plan(score).notes.map { it.startSeconds })
        assertEquals(320L, MidiExporter.ticks(Fraction.of(1, 3)))
    }

    @Test fun quarterTripletsAndRestsCanFormOneGroup() {
        var score = ScoreFactory.empty(meter = Meter(4, 4), nowMs = 10)
        score = AppendMusic(listOf(c), Fraction.of(2, 3), 11).apply(score)
        score = AppendMusic(emptyList(), Fraction.of(2, 3), 12).apply(score)
        score = AppendMusic(listOf(d), Fraction.of(2, 3), 13).apply(score)
        ScoreValidator.requireValid(score)
        val group = NotationTuplets.groups(score.parts.first().staves.first().measures.first()).single()
        assertTrue(group.complete)
        assertEquals(Fraction.ONE, group.base)
        assertEquals(Fraction.of(2), ScoreEditing.nextCursor(score).offset)
    }

    @Test fun incompleteGroupsAreShownButNeverMergedAcrossOrdinaryNotesOrGaps() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 10)
        score = AppendMusic(listOf(c), Fraction.of(1, 3), 11).apply(score)
        score = AppendMusic(listOf(d), Fraction.ONE, 12).apply(score)
        score = AppendMusic(listOf(e), Fraction.of(1, 3), 13).apply(score)
        val groups = NotationTuplets.groups(score.parts.first().staves.first().measures.first())
        assertEquals(2, groups.size)
        assertTrue(groups.all { !it.complete && it.eventIds.size == 1 })
    }

    @Test fun musicXmlRoundTripPreservesRealTimeAndTupletLabels() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 10)
        repeat(3) { score = AppendMusic(listOf(c), Fraction.of(1, 3), 11L + it).apply(score) }
        val xml = MusicXmlExporter.toXml(score)
        assertEquals(3, Regex("<actual-notes>3</actual-notes>").findAll(xml).count())
        assertEquals(3, Regex("<normal-type>eighth</normal-type>").findAll(xml).count())
        assertTrue(xml.contains("<duration>320</duration><voice>1</voice><type>eighth</type>"))
        val imported = MusicXmlImporter.import(xml.toByteArray(), "triplet.musicxml", 20)
        assertEquals(events(score).map { it.duration }, events(imported.score).map { it.duration })
        assertEquals(events(score).map { it.at }, events(imported.score).map { it.at })
        assertEquals(1, NotationTuplets.groups(imported.score.parts.first().staves.first().measures.first()).size)
    }

    @Test fun importingExternalTripletsChecksWrittenTypeAndRatio() {
        val xml = """<?xml version="1.0"?><score-partwise version="4.0">
            <part-list><score-part id="P1"><part-name>Flauta</part-name></score-part></part-list>
            <part id="P1"><measure number="1"><attributes><divisions>960</divisions>
            <time><beats>4</beats><beat-type>4</beat-type></time></attributes>
            <note><pitch><step>C</step><octave>4</octave></pitch><duration>320</duration>
            <type>eighth</type><time-modification><actual-notes>3</actual-notes>
            <normal-notes>2</normal-notes></time-modification></note></measure></part></score-partwise>""".trimIndent()
        val imported = MusicXmlImporter.import(xml.toByteArray(), "external.musicxml", 20)
        assertEquals(Fraction.of(1, 3), events(imported.score).single().duration)
        val bad = xml.replace("<normal-notes>2</normal-notes>", "<normal-notes>4</normal-notes>")
        assertTrue(runCatching { MusicXmlImporter.import(bad.toByteArray(), "bad.xml") }.isFailure)
        val badType = xml.replace("<type>eighth</type>", "<type>quarter</type>")
        assertTrue(runCatching { MusicXmlImporter.import(badType.toByteArray(), "bad.xml") }.isFailure)
    }

    @Test fun undoAndClipboardKeepTripletRhythmWithoutChangingNativeSchema() {
        val score = ScoreFactory.empty(meter = Meter(4, 4), nowMs = 10)
        val history = ScoreHistory(score)
        repeat(3) { history.execute(AppendMusic(listOf(c), Fraction.of(1, 3), 11L + it)) }
        val ids = events(history.current).map { it.id }.toSet()
        val fragment = ScoreSelection.copy(history.current, ids)
        assertEquals(Fraction.ONE, fragment.length)
        assertEquals(3, fragment.events.size)
        assertTrue(fragment.events.all { it.duration == Fraction.of(1, 3) })
        history.undo()
        assertEquals(2, events(history.current).size)
        history.redo()
        assertEquals(3, events(history.current).size)
        assertEquals(1, history.current.schemaVersion)
    }
}
