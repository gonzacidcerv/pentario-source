package org.partituras.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class MidiImporterTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)
    private val g = WrittenPitch(SpelledPitchClass(NoteStep.G), 4)

    /** Test-only SMF writer: small valid type-0/type-1 files without network dependencies. */
    private fun midi(format: Int, ppq: Int = 960, tracks: List<ByteArray>): ByteArray {
        fun ByteArrayOutputStream.short(n: Int) { write(n ushr 8); write(n and 255) }
        fun ByteArrayOutputStream.int(n: Int) {
            write(n ushr 24); write(n ushr 16); write(n ushr 8); write(n)
        }
        return ByteArrayOutputStream().apply {
            write("MThd".toByteArray())
            int(6); short(format); short(tracks.size); short(ppq)
            tracks.forEach { track ->
                write("MTrk".toByteArray()); int(track.size); write(track)
            }
        }.toByteArray()
    }

    private fun track(vararg bytes: Int): ByteArray = bytes.map { it.toByte() }.toByteArray()
    private fun events(score: ScoreDocument): List<ScoreEvent.Note> =
        score.parts.flatMap { it.staves }.flatMap { it.measures }.flatMap { it.voices }
            .flatMap { it.events }.filterIsInstance<ScoreEvent.Note>()

    @Test fun exportedFiveFourReturnsEditableNotesAndMeter() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), bpm = 120, nowMs = 100L,
            instrument = InstrumentAssignment("Piano", 0))
        score = AppendMusic(listOf(c, e, g), Fraction.ONE, 101L).apply(score)
        score = AppendMusic(listOf(c), Fraction.of(4), 102L).apply(score)
        score = AppendMusic(listOf(g), Fraction.of(2), 103L).apply(score)
        score = score.copy(keyChanges = listOf(KeyChange(MusicalMoment(2), KeySignature(2, Mode.MAJOR))),
            tempoChanges = listOf(TempoChange(MusicalMoment(2), 100)))
        val data = MidiExporter.export(score)
        val preview = MidiImporter.preview(data, "ensayo.mid")
        assertEquals(1, preview.format)
        assertEquals(2, preview.trackCount)
        assertEquals(1, preview.partCount)
        assertEquals(Meter(5, 4), preview.initialMeter)
        assertEquals(5, preview.noteCount)
        assertEquals("ensayo", preview.recommendedTitle)
        val imported = MidiImporter.import(data, "Ensayo 5/4")
        val doc = imported.score
        ScoreValidator.requireValid(doc)
        assertEquals("Ensayo 5/4", doc.title)
        assertEquals(2, doc.parts[0].staves[0].measures.size)
        assertEquals(Meter(5, 4), doc.initialMeter)
        assertEquals(120, doc.initialTempoBpm)
        assertEquals(100, doc.tempoChanges.single().bpm)
        assertEquals(KeySignature(2, Mode.MAJOR), doc.keyChanges.single().key)
        assertEquals(listOf(60, 60, 64, 67, 67), events(doc).flatMap { it.pitches }.map { it.concert.midi }.sorted())
        assertEquals(MidiQuantization.QUARTER, imported.appliedQuantization)
        // Import is a real editable score: the existing notation exporter can reopen it.
        val secondPass = MidiImporter.import(MidiExporter.export(doc))
        assertEquals(preview.noteCount, events(secondPass.score).sumOf { it.pitches.size })
    }

    @Test fun typeZeroRunningStatusAndNoteOnVelocityZero() {
        // 5/4, one piano note 60 and one overlapping E4. Running NoteOn with no status byte.
        val data = midi(0, tracks = listOf(track(
            0, 0xFF, 0x58, 4, 5, 2, 24, 8,
            0, 0xFF, 0x59, 2, 0xFD, 1, // -3 flats, minor
            0, 0xC0, 4,
            0, 0x90, 60, 75,
            0, 64, 85,
            0x87, 0x40, 60, 0, // 960 ticks, note-on velocity 0 means off
            0, 64, 0,
            0, 0xFF, 0x2F, 0
        )))
        val preview = MidiImporter.preview(data)
        assertEquals(0, preview.format)
        assertEquals(Meter(5, 4), preview.initialMeter)
        assertEquals(KeySignature(-3, Mode.MINOR), preview.initialKey)
        assertEquals(2, preview.noteCount)
        val doc = MidiImporter.import(data).score
        assertEquals(1, doc.parts.size)
        assertEquals(4, doc.parts[0].instrument!!.gmProgramZeroBased)
        val firstNote = events(doc).single()
        assertEquals(Fraction.ONE, firstNote.duration)
        assertEquals(setOf(60, 64), firstNote.pitches.map { it.concert.midi }.toSet())
    }

    @Test fun overlappingNotesUseSeparateVoicesAndSplitAcrossBar() {
        // 4/4: C4 lasts 5 quarters and E4 starts one quarter later, for one quarter.
        val data = midi(0, tracks = listOf(track(
            0, 0x90, 60, 100,
            0x87, 0x40, 64, 100, // +960, E4 on
            0x87, 0x40, 64, 0,   // +960 E4 off
            0x96, 0x40, 60, 0,   // +2880 C4 off (5 beats total)
            0, 0xFF, 0x2F, 0
        )))
        val result = MidiImporter.import(data)
        val doc = result.score
        ScoreValidator.requireValid(doc)
        val measures = doc.parts.first().staves.first().measures
        assertEquals(2, measures.size)
        assertEquals(2, measures[0].voices.size)
        val c1 = measures[0].voices[0].events.filterIsInstance<ScoreEvent.Note>().first()
        val c2 = measures[1].voices[0].events.filterIsInstance<ScoreEvent.Note>().first()
        assertTrue(c1.tiedToNext)
        assertTrue(c2.tiedFromPrevious)
        assertEquals(Fraction.of(4), c1.duration)
        assertEquals(Fraction.ONE, c2.duration)
        assertEquals(Fraction.ONE, measures[0].voices[1].events.filterIsInstance<ScoreEvent.Note>().single().duration)
        val sounding = ScorePlayback.plan(doc).notes.sortedBy { it.midi }
        assertEquals(2, sounding.size)
        assertEquals(2.5, sounding[0].durationSeconds, 0.000001)
        assertEquals(0.5, sounding[1].durationSeconds, 0.000001)
    }

    @Test fun quantizationCanChooseThirtySecondForShortNotes() {
        // At t=0, C4 for 120/960 quarter (one 32nd note).
        val data = midi(0, tracks = listOf(track(
            0, 0x90, 60, 90, 120, 60, 0,
            0, 0xFF, 0x2F, 0
        )))
        val auto = MidiImporter.import(data)
        assertEquals(MidiQuantization.THIRTY_SECOND, auto.appliedQuantization)
        assertEquals(Fraction.of(1, 8), events(auto.score).single().duration)
        val coarse = MidiImporter.import(data, quantization = MidiQuantization.QUARTER)
        assertEquals(Fraction.ONE, events(coarse.score).single().duration)
        assertTrue(coarse.warnings.any { it.contains("ampliaron") })
    }

    @Test fun multitrackAndMultichannelYieldSeparateParts() {
        val conductor = track(0, 0xFF, 0x58, 4, 5, 2, 24, 8, 0, 0xFF, 0x2F, 0)
        val playing = track(
            0, 0xC0, 0, 0, 0xC1, 40,
            0, 0x90, 60, 100, 0, 0x91, 67, 100,
            0x87, 0x40, 0x80, 60, 0, 0, 0x81, 67, 0,
            0, 0xFF, 0x2F, 0
        )
        val doc = MidiImporter.import(midi(1, tracks = listOf(conductor, playing))).score
        assertEquals(2, doc.parts.size)
        assertEquals(0, doc.parts[0].instrument!!.gmProgramZeroBased)
        assertEquals(40, doc.parts[1].instrument!!.gmProgramZeroBased)
        assertEquals(Meter(5, 4), doc.initialMeter)
        assertEquals(2, ScorePlayback.plan(doc).notes.size)
    }

    @Test fun malformedMidiRejectsWithoutCreatingAnyScore() {
        val valid = midi(0, tracks = listOf(track(0, 0x90, 60, 90, 0x87, 0x40, 60, 0, 0, 0xFF, 0x2F, 0)))
        assertTrue(runCatching { MidiImporter.preview("not MIDI".toByteArray()) }.isFailure)
        assertTrue(runCatching { MidiImporter.import(valid.copyOf(valid.size - 2)) }.isFailure)
        assertTrue(runCatching { MidiImporter.import(midi(0, tracks = listOf(track(0, 0x90, 60, 90)))) }.isFailure)
        assertTrue(runCatching { MidiImporter.import(midi(0, tracks = listOf(track(0, 0x80, 60, 0)))) }.isFailure)
        assertTrue(runCatching { MidiImporter.import(midi(2, tracks = listOf(track(0, 0xFF, 0x2F, 0)))) }.isFailure)
    }

    @Test fun midbarMeterChangeIsExplicitlyRejected() {
        val input = midi(0, tracks = listOf(track(
            0, 0x90, 60, 90,
            0x87, 0x40, 0xFF, 0x58, 4, 5, 2, 24, 8, // at beat 2, not boundary
            0x87, 0x40, 60, 0,
            0, 0xFF, 0x2F, 0
        )))
        assertTrue(runCatching { MidiImporter.import(input) }.isFailure)
    }

    @Test fun tempoChangesAtBarBoundaryKeepTheTimeMap() {
        val data = midi(0, tracks = listOf(track(
            0, 0xFF, 0x58, 4, 4, 2, 24, 8,
            0, 0xFF, 0x51, 3, 0x07, 0xA1, 0x20, // 120
            0, 0x90, 60, 90,
            0x8F, 0, 60, 0, // 1920 ticks = 2 quarters
            0x8F, 0, 0xFF, 0x51, 3, 0x0F, 0x42, 0x40, // +1920 => bar 2, 60 bpm
            0, 0x90, 67, 95,
            0x87, 0x40, 67, 0,
            0, 0xFF, 0x2F, 0
        )))
        val doc = MidiImporter.import(data).score
        assertEquals(1, doc.tempoChanges.size)
        assertEquals(2, doc.tempoChanges.first().at.measureNumber)
        assertEquals(60, doc.tempoChanges.first().bpm)
        assertEquals(6.0, ScorePlayback.plan(doc).totalSeconds, 0.000001)
    }

    @Test fun threeSimultaneousIndependentDurationsNeverDisappearSilently() {
        val data = midi(0, tracks = listOf(track(
            0, 0x90, 60, 90, 0, 64, 80, 0, 67, 85,
            0x87, 0x40, 67, 0,
            0x87, 0x40, 64, 0,
            0x87, 0x40, 60, 0,
            0, 0xFF, 0x2F, 0
        )))
        val failure = runCatching { MidiImporter.import(data) }.exceptionOrNull()
        assertTrue(failure != null && failure.message.orEmpty().contains("más de dos voces"))
    }
}
