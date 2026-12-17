package org.partituras.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

class MusicXmlCompressedExportTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val d = WrittenPitch(SpelledPitchClass(NoteStep.D), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)

    private fun entries(data: ByteArray): List<Pair<ZipEntry, ByteArray>> {
        val result = mutableListOf<Pair<ZipEntry, ByteArray>>()
        ZipInputStream(ByteArrayInputStream(data)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                result += entry to zip.readBytes()
                zip.closeEntry()
            }
        }
        return result
    }

    @Test fun mxlHasStandardMimetypeFirstAndDeclaresMainMusicXmlFile() {
        val score = ScoreFactory.empty("Prueba comprimida", nowMs = 1)
        val zipBytes = MusicXmlExporter.exportCompressed(score)
        val contents = entries(zipBytes)
        assertEquals(listOf("mimetype", "META-INF/container.xml", "score.musicxml"),
            contents.map { it.first.name })
        assertEquals(ZipEntry.STORED, contents.first().first.method)
        assertEquals("application/vnd.recordare.musicxml", contents.first().second.toString(Charsets.US_ASCII))
        assertTrue(contents[1].second.toString(Charsets.UTF_8).contains("full-path=\"score.musicxml\""))
        assertTrue(contents[2].second.contentEquals(MusicXmlExporter.export(score)))
        assertTrue(MusicXmlExporter.exportCompressed(score).contentEquals(zipBytes))
    }

    @Test fun mxlRoundTripKeepsFiveFourTieTripletAndRepeatTiming() {
        var score = ScoreFactory.empty("5/4 y tresillos", meter = Meter(5, 4), nowMs = 1)
        score = AppendMusic(listOf(c), Fraction.of(3), 2).apply(score)
        score = AppendMusic(listOf(c), Fraction.of(2), 3).apply(score)
        val firstNote = score.parts.first().staves.first().measures.first()
            .voices.first().events.first().id
        score = ToggleTieWithNext(firstNote, 4).apply(score)
        repeat(3) { i ->
            score = AppendMusic(listOf(if (i == 0) c else if (i == 1) d else e),
                Fraction.of(1, 3), 5L + i).apply(score)
        }
        ScoreValidator.requireValid(score)
        val imported = MusicXmlImporter.import(MusicXmlExporter.exportCompressed(score), "test.mxl", 99)
        val source = score.parts.first().staves.first().measures.flatMap { it.voices.first().events }
        val dest = imported.score.parts.first().staves.first().measures.flatMap { it.voices.first().events }
        assertEquals(source.map { it.duration }, dest.map { it.duration })
        assertEquals(source.filterIsInstance<ScoreEvent.Note>().map { it.tiedToNext },
            dest.filterIsInstance<ScoreEvent.Note>().map { it.tiedToNext })
        assertEquals(ScorePlayback.plan(score).notes.map { it.startSeconds },
            ScorePlayback.plan(imported.score).notes.map { it.startSeconds })
        assertEquals(ScorePlayback.plan(score).notes.map { it.durationSeconds },
            ScorePlayback.plan(imported.score).notes.map { it.durationSeconds })
        assertEquals(Meter(5, 4), imported.score.initialMeter)
        assertEquals("5/4 y tresillos", imported.score.title)
    }

    @Test fun importerRejectsDamagedZipInsteadOfReturningAnEmptyScore() {
        val zipped = MusicXmlExporter.exportCompressed(ScoreFactory.empty(nowMs = 1))
        assertTrue(runCatching { MusicXmlImporter.import(zipped.copyOf(40), "broken.mxl") }.isFailure)
    }
}
