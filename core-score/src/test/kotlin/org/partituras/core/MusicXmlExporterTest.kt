package org.partituras.core

import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element
import org.w3c.dom.Document
import javax.xml.parsers.DocumentBuilderFactory

class MusicXmlExporterTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)

    private fun parse(score: ScoreDocument): Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        factory.isExpandEntityReferences = false
        return factory.newDocumentBuilder().parse(MusicXmlExporter.export(score).inputStream())
    }

    private fun count(doc: Document, tag: String): Int = doc.getElementsByTagName(tag).length
    private fun texts(doc: Document, tag: String): List<String> =
        (0 until count(doc, tag)).map { doc.getElementsByTagName(tag).item(it).textContent }

    @Test fun musicXml40PreservesTitleComposerMeasureAndDottedChord() {
        var score = ScoreFactory.empty(title = "Sol & Luna <ensayo>", meter = Meter(5, 4), nowMs = 1)
        score = score.copy(composer = "A & B")
        score = AppendMusic(listOf(c, e), Fraction.of(3, 2), 2).apply(score)
        val doc = parse(score)
        assertEquals("score-partwise", doc.documentElement.tagName)
        assertEquals("4.0", doc.documentElement.getAttribute("version"))
        assertEquals("Sol & Luna <ensayo>", texts(doc, "movement-title").single())
        assertEquals("A & B", texts(doc, "creator").single())
        assertEquals(listOf("5"), texts(doc, "beats"))
        assertEquals(listOf("4"), texts(doc, "beat-type"))
        assertEquals(2, count(doc, "note"))
        assertEquals(1, count(doc, "chord"))
        assertEquals(2, count(doc, "dot"))
        assertEquals(listOf("1440", "1440"), texts(doc, "duration").filter { it == "1440" })
        assertEquals(1, count(doc, "part"))
    }

    @Test fun tiedAcrossFiveFourBarWritesTwoMatchingTies() {
        val score = AppendMusic(listOf(c), Fraction.of(7), 2).apply(
            ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1))
        val doc = parse(score)
        assertEquals(2, count(doc, "measure"))
        assertEquals(2, count(doc, "tie"))
        assertEquals(2, count(doc, "tied"))
        assertEquals(listOf("4800", "1920"), texts(doc, "note").map { elem ->
            // Whole note subtree; count comes from 5/4 + 2/4 split.
            if (elem.contains("4800")) "4800" else "1920"
        })
        assertEquals("start", (doc.getElementsByTagName("tie").item(0) as Element).getAttribute("type"))
        assertEquals("stop", (doc.getElementsByTagName("tie").item(1) as Element).getAttribute("type"))
    }

    @Test fun twoVoicesAndMultipleStavesProduceBackupsAndIndependentMusic() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1)
        val partId = score.parts.first().id
        val upper = score.parts.first().staves.first().id
        score = AddStaff(partId, Clef.BASS, 2).apply(score)
        val lower = score.parts.first().staves.last().id
        score = AppendToVoice(1, listOf(c), Fraction.ONE, 3, staffId = upper).apply(score)
        score = EnableSecondVoice(4, staffId = upper).apply(score)
        score = InsertAtGap(1, Fraction.ONE, listOf(e), Fraction.of(1, 2), 5,
            voiceNumber = 2, staffId = upper).apply(score)
        score = AppendToVoice(1, listOf(c), Fraction.ONE, 6, staffId = lower).apply(score)
        val doc = parse(score)
        assertEquals(2, count(doc, "clef"))
        assertEquals(1, count(doc, "staves"))
        assertEquals(3, count(doc, "note"))
        assertEquals(2, count(doc, "backup"))
        assertEquals(1, count(doc, "part"))
        assertTrue(texts(doc, "voice").contains("3"))
        assertTrue(texts(doc, "staff").containsAll(listOf("1", "2")))
    }

    @Test fun contextChangesAreExportedAtMeasureBoundaries() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1)
        score = AppendMusic(listOf(c), Fraction.of(6), 2).apply(score)
        score = score.copy(
            keyChanges = listOf(KeyChange(MusicalMoment(2), KeySignature(-2, Mode.MINOR))),
            meterChanges = listOf(MeterChange(MusicalMoment(2), Meter(3, 4))),
            tempoChanges = listOf(TempoChange(MusicalMoment(2), 84))
        )
        val doc = parse(score)
        assertEquals(listOf("5", "3"), texts(doc, "beats"))
        assertEquals(listOf("4", "4"), texts(doc, "beat-type"))
        assertEquals(listOf("0", "-2"), texts(doc, "fifths"))
        assertEquals(listOf("120", "84"), texts(doc, "per-minute"))
    }

    @Test fun instrumentTranspositionIsNotAppliedTwiceToWrittenNote() {
        val score = AppendMusic(listOf(c), Fraction.ONE, 2).apply(
            ScoreFactory.empty(instrument = InstrumentAssignment("Clarinete en Si bemol", 71,
                InstrumentTransposition(-2)), nowMs = 1))
        val doc = parse(score)
        assertEquals(listOf("-2"), texts(doc, "chromatic"))
        assertEquals(listOf("C"), texts(doc, "step"))
        assertEquals(listOf("4"), texts(doc, "octave"))
        assertEquals(listOf("72"), texts(doc, "midi-program"))
    }

    @Test fun exportRefusesUnrepresentableFractionsRatherThanRounding() {
        val score = ScoreFactory.empty(nowMs = 1)
        val staff = score.parts.first().staves.first()
        val measure = staff.measures.first()
        val voice = measure.voices.first().copy(events = listOf(
            ScoreEvent.Rest("odd-duration", Fraction.ZERO, Fraction.of(1, 9973))))
        val altered = score.copy(parts = score.parts.map { p -> p.copy(staves = listOf(
            staff.copy(measures = listOf(measure.copy(voices = listOf(voice)))))) })
        assertTrue(runCatching { MusicXmlExporter.export(altered) }.isFailure)
        assertEquals(1, altered.parts.first().staves.first().measures.first().voices.first().events.size)
    }
}
