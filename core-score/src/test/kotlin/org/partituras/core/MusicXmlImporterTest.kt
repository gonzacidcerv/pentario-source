package org.partituras.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MusicXmlImporterTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)
    private val g = WrittenPitch(SpelledPitchClass(NoteStep.G), 4)

    private fun xml(body: String, prefix: String = ""): ByteArray = buildString {
        append("<?xml version=\"1.0\" encoding=\"utf-8\"?>\n")
        if (prefix.isNotBlank()) append(prefix).append('\n')
        append("<score-partwise version=\"4.0\">")
        append("<movement-title>Prueba &amp; canción</movement-title>")
        append("<part-list><score-part id=\"P1\"><part-name>Piano</part-name></score-part></part-list>")
        append("<part id=\"P1\"><measure number=\"1\">")
        append("<attributes><divisions>960</divisions><key><fifths>0</fifths></key>")
        append("<time><beats>5</beats><beat-type>4</beat-type></time>")
        append("<clef><sign>G</sign><line>2</line></clef></attributes>")
        append(body)
        append("</measure></part></score-partwise>")
    }.toByteArray(Charsets.UTF_8)

    private fun note(step: String, ticks: Int = 960, voice: String = "1",
                     chord: Boolean = false): String = """
        <note>${if (chord) "<chord/>" else ""}<pitch><step>$step</step><octave>4</octave></pitch>
        <duration>$ticks</duration><voice>$voice</voice><type>quarter</type></note>
    """.trimIndent()

    private fun events(result: MusicXmlImportResult): List<ScoreEvent> =
        result.score.parts.first().staves.first().measures.first().voices.first().events

    @Test fun importExternalBasicScoreKeepsMeterTitleAndPitches() {
        val data = xml(note("C") + note("E"))
        val result = MusicXmlImporter.import(data, "example.xml", 42)
        assertEquals("Prueba & canción", result.score.title)
        assertEquals(Meter(5, 4), result.score.initialMeter)
        assertEquals(2, result.preview().noteCount)
        assertEquals(listOf(60, 64), events(result).map { (it as ScoreEvent.Note).pitches.single().concert.midi })
        assertEquals(42L, result.score.createdAtEpochMs)
        ScoreValidator.requireValid(result.score)
    }

    @Test fun exportedScoreRoundTripsAllPartsStavesAndVoicesWithSpellingAndContexts() {
        var score = ScoreFactory.empty(title = "Sonata & demo", meter = Meter(5, 4), nowMs = 1,
            instrument = InstrumentAssignment("Clarinete", 71, InstrumentTransposition(-2)))
        val partId = score.parts.first().id
        val upper = score.parts.first().staves.first().id
        score = AppendMusic(listOf(c, e), Fraction.of(6), 2).apply(score)
        score = AddStaff(partId, Clef.BASS, 3).apply(score)
        val lower = score.parts.first().staves.last().id
        score = EnableSecondVoice(4, staffId = upper).apply(score)
        score = InsertAtGap(1, Fraction.ZERO, listOf(g), Fraction.of(2), 5,
            voiceNumber = 2, staffId = upper).apply(score)
        score = AppendToVoice(1, listOf(c), Fraction.ONE, 6, staffId = lower).apply(score)
        score = AddPart("Violoncello", Clef.BASS, 7).apply(score)
        score = score.copy(composer = "Gonza", keyChanges = listOf(
            KeyChange(MusicalMoment(2), KeySignature(-2, Mode.MINOR))),
            meterChanges = listOf(MeterChange(MusicalMoment(2), Meter(3, 4))),
            tempoChanges = listOf(TempoChange(MusicalMoment(2), 84)))
        ScoreValidator.requireValid(score)
        val result = MusicXmlImporter.import(MusicXmlExporter.export(score), "sonata.musicxml", 9)
        assertEquals("Sonata & demo", result.score.title)
        assertEquals("Gonza", result.score.composer)
        assertEquals(2, result.score.parts.size)
        assertEquals(2, result.score.parts.first().staves.size)
        assertEquals(2, result.score.parts.first().staves.first().measures.first().voices.size)
        assertEquals(InstrumentTransposition(-2), result.score.parts.first().instrument!!.transposition)
        assertEquals(71, result.score.parts.first().instrument!!.gmProgramZeroBased)
        assertEquals(Meter(3, 4), result.score.meterChanges.single().meter)
        assertEquals(KeySignature(-2, Mode.MINOR), result.score.keyChanges.single().key)
        assertEquals(84, result.score.tempoChanges.single().bpm)
        val imported = result.score.parts.first().staves.first()
        val chord = imported.measures[0].voices.first().events[0] as ScoreEvent.Note
        assertEquals(2, chord.pitches.size)
        assertTrue(chord.tiedToNext)
        assertTrue((imported.measures[1].voices.first().events[0] as ScoreEvent.Note).tiedFromPrevious)
        assertEquals(58, chord.pitches.first().concert.midi)
        assertEquals("C", chord.pitches.first().written.pitchClass.step.toString())
        ScoreValidator.requireValid(result.score)
    }

    @Test fun chordWithThreePitchesIsAContinuousEvent() {
        val result = MusicXmlImporter.import(xml(note("C") + note("E", chord = true) + note("G", chord = true)))
        assertEquals(1, events(result).size)
        assertEquals(3, (events(result)[0] as ScoreEvent.Note).pitches.size)
    }

    @Test fun backupAndForwardCreateTwoIndependentVoices() {
        val score = MusicXmlImporter.import(xml("""
          ${note("C")}
          <forward><duration>3840</duration></forward>
          <backup><duration>4800</duration></backup>
          ${note("G", 4800, "2")}
        """))
        val voices = score.score.parts.first().staves.first().measures.first().voices
        assertEquals(2, voices.size)
        assertEquals(Fraction.ZERO, voices[1].events.single().at)
        assertEquals(Fraction.of(5), voices[1].events.single().duration)
        ScoreValidator.requireValid(score.score)
    }

    @Test fun standardExternalPublicDoctypeIsRemovedWithoutResolvingAnyNetwork() {
        val header = "<!DOCTYPE score-partwise PUBLIC \"-//Recordare//DTD MusicXML 4.0 Partwise//EN\" \"https://example.invalid/partwise.dtd\">"
        val result = MusicXmlImporter.import(xml(note("C"), header))
        assertEquals(1, result.preview().noteCount)
    }

    @Test fun privateEntityOrInternalDoctypeIsRejected() {
        val attack = "<!DOCTYPE score-partwise [<!ENTITY x SYSTEM \"file:///etc/passwd\">]>"
        assertTrue(runCatching { MusicXmlImporter.import(xml(note("C"), attack)) }.isFailure)
    }

    @Test fun compressedMxlContainerIsImportedFromDeclaredMainPart() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("META-INF/container.xml"))
            zip.write("""<?xml version="1.0"?><container><rootfiles><rootfile full-path="scores/main.musicxml"/></rootfiles></container>""".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("scores/main.musicxml"))
            zip.write(xml(note("D")))
            zip.closeEntry()
        }
        val result = MusicXmlImporter.import(out.toByteArray(), "sample.mxl")
        assertEquals(1, result.preview().noteCount)
        assertEquals(NoteStep.D, (events(result).single() as ScoreEvent.Note).pitches.single().written.pitchClass.step)
    }

    @Test fun compressedMxlPathTraversalIsRejected() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("../evil.xml")); zip.write(xml(note("C"))); zip.closeEntry()
        }
        assertTrue(runCatching { MusicXmlImporter.import(out.toByteArray(), "evil.mxl") }.isFailure)
    }

    @Test fun unpitchedAndGraceNotesAreRejectedRatherThanDropped() {
        val raw = note("C")
        assertTrue(runCatching { MusicXmlImporter.import(xml(raw.replace("<pitch>", "<grace/><pitch>"))) }.isFailure)
        assertTrue(runCatching { MusicXmlImporter.import(xml(raw.replace("<pitch><step>C</step><octave>4</octave></pitch>",
            "<unpitched><display-step>C</display-step></unpitched>"))) }.isFailure)
    }

    @Test fun inconsistentTupletRatiosAreRejectedBeforeSavingAnything() {
        val raw = note("C").replace("<type>", "<time-modification><actual-notes>3</actual-notes>" +
            "<normal-notes>2</normal-notes></time-modification><type>")
        // A nominal quarter of 960 ticks is NOT a valid 3:2 quarter (640 ticks).
        assertTrue(runCatching { MusicXmlImporter.import(xml(raw)) }.isFailure)
    }

    @Test fun repeatSignIsRejectedInsteadOfSilentlyPlayingOnce() {
        val raw = note("C") + "<barline><repeat direction=\"backward\"/></barline>"
        assertTrue(runCatching { MusicXmlImporter.import(xml(raw)) }.isFailure)
    }

    @Test fun sameVoiceOverlapsAreRejected() {
        val raw = note("C") + "<backup><duration>960</duration></backup>" + note("D")
        assertTrue(runCatching { MusicXmlImporter.import(xml(raw)) }.isFailure)
    }

    @Test fun thirdIndependentVoiceIsRejected() {
        val raw = note("C", voice = "uno") + "<backup><duration>960</duration></backup>" +
            note("D", voice = "dos") + "<backup><duration>960</duration></backup>" + note("E", voice = "tres")
        assertTrue(runCatching { MusicXmlImporter.import(xml(raw)) }.isFailure)
    }

    @Test fun midMeasureTempoChangeIsRejected() {
        val raw = note("C") + "<direction><sound tempo=\"90\"/></direction>"
        assertTrue(runCatching { MusicXmlImporter.import(xml(raw)) }.isFailure)
    }

    @Test fun maliciousOrBrokenInputNeverReturnsAValidDocument() {
        assertTrue(runCatching { MusicXmlImporter.import("abc".toByteArray()) }.isFailure)
        assertTrue(runCatching { MusicXmlImporter.import(byteArrayOf()) }.isFailure)
        assertTrue(runCatching { MusicXmlImporter.import(ByteArray(MusicXmlImporter.MAX_FILE_BYTES + 1)) }.isFailure)
    }
    @Test fun implicitFirstMeasureImportsAsAnacrusisWithoutLosingWrittenMeter() {
        val raw = xml(note("C")).toString(Charsets.UTF_8)
            .replace("<measure number=\"1\">", "<measure number=\"1\" implicit=\"yes\">")
        val imported = MusicXmlImporter.import(raw.toByteArray()).score
        assertEquals(Meter(5, 4), imported.initialMeter)
        assertEquals(Fraction.ONE, imported.pickupLength)
        assertEquals(1.0, ScorePlayback.plan(imported).totalSeconds * imported.initialTempoBpm / 60.0, 1e-8)
        assertTrue(MusicXmlExporter.toXml(imported).contains("implicit=\"yes\""))
    }

    @Test fun laterImplicitMeasureIsRejectedBecauseItIsNotAnInitialPickup() {
        val raw = xml(note("C")).toString(Charsets.UTF_8)
            .replace("</measure></part>", "</measure><measure implicit=\"yes\" number=\"2\">" +
                note("D") + "</measure></part>")
        assertTrue(runCatching { MusicXmlImporter.import(raw.toByteArray()) }.isFailure)
    }

    @Test fun orphanedTieIsRejectedBeforeDocumentCanBePersisted() {
        val raw = note("C").replace("<type>", "<tie type=\"start\"/><type>")
        val error = runCatching { MusicXmlImporter.import(xml(raw)) }.exceptionOrNull()
        assertTrue(error != null && error.message.orEmpty().contains("ligadura", ignoreCase = true))
    }

    @Test fun unsupportedOrnamentsTriggerVisiblePreviewWarning() {
        val raw = note("C").replace("</note>",
            "<notations><ornaments><trill-mark/></ornaments></notations></note>")
        val preview = MusicXmlImporter.import(xml(raw)).preview()
        assertTrue(preview.warnings.any { it.contains("ornamentos") })
        assertEquals(1, preview.noteCount)
    }

    @Test fun daCapoNavigationIsRejectedInsteadOfBeingSilentlySkipped() {
        val raw = note("C") + "<direction><sound dacapo=\"yes\"/></direction>"
        assertTrue(runCatching { MusicXmlImporter.import(xml(raw)) }.isFailure)
    }

    @Test fun transpositionIntroducedAfterFirstMeasureCannotChangeEarlierPitches() {
        val raw = xml(note("C")).toString(Charsets.UTF_8).replace("</part>",
            "<measure number=\"2\"><attributes><transpose><chromatic>-2</chromatic>" +
            "</transpose></attributes></measure></part>")
        assertTrue(runCatching { MusicXmlImporter.import(raw.toByteArray()) }.isFailure)
    }

}
