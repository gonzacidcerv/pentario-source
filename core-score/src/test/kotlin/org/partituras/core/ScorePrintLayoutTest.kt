package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScorePrintLayoutTest {
    private fun score(bars: Int): ScoreDocument {
        var result = ScoreFactory.empty(title = "Prueba impresión", meter = Meter(5, 4), nowMs = 1L)
        val pitch = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
        repeat(bars) { n -> result = AppendToVoice(1, listOf(pitch), Fraction.of(5), (n + 2).toLong()).apply(result) }
        return result
    }

    @Test fun oneBarA4PortraitHasOnePage() {
        val s = ScoreFactory.empty(nowMs = 1L)
        val result = ScorePrintLayout.plan(s)
        assertEquals(595, result.widthPt)
        assertEquals(842, result.heightPt)
        assertEquals(1, result.pageCount)
        assertEquals(listOf(1), result.pages.first().systems.flatMap { it.bars }.map { it.measureNumber })
        assertEquals(1, result.rows.size)
    }

    @Test fun pageSizeAndOrientationArePhysicalAndDoNotModifyScore() {
        val s = score(4)
        val original = s.copy()
        val print = ScorePrintLayout.plan(s, ScorePrintOptions(paper = PrintPaper.LETTER,
            orientation = PrintOrientation.LANDSCAPE))
        assertEquals(792, print.widthPt)
        assertEquals(612, print.heightPt)
        assertEquals(original, s)
    }

    @Test fun allMeasuresArePrintedExactlyOnceInChronologicalOrder() {
        val s = score(48)
        val print = ScorePrintLayout.plan(s)
        assertTrue(print.pageCount >= 2)
        val all = print.pages.flatMap { it.systems }.flatMap { it.bars }.map { it.measureNumber }
        assertEquals((1..48).toList(), all) // A completed final bar is not followed by a phantom bar.
        assertEquals(print.pageCount, print.pages.last().number)
    }

    @Test fun forcedBreakStartsRequestedMeasureOnNewPage() {
        val s = score(4)
        val print = ScorePrintLayout.plan(s, ScorePrintOptions(pageBreakBeforeMeasures = setOf(2, 4)))
        assertTrue(print.pageCount >= 3)
        assertEquals(2, print.pages[1].systems.first().bars.first().measureNumber)
        assertEquals(4, print.pages[2].systems.first().bars.first().measureNumber)
    }

    @Test fun staffRowsRemainAlignedAcrossParts() {
        var s = score(5)
        s = AddStaff(s.parts[0].id, Clef.BASS, 60L).apply(s)
        s = AddPart("Flauta", Clef.TREBLE, 61L).apply(s)
        val print = ScorePrintLayout.plan(s)
        assertEquals(3, print.rows.size)
        assertEquals(listOf("Parte 1", "Parte 1", "Flauta"), print.rows.map { it.partName })
        print.pages.forEach { page ->
            page.systems.forEach { system ->
                assertTrue(system.top + print.systemHeight <= print.heightPt - 46f + 0.01f)
                assertEquals(print.left.toDouble(), system.bars.first().xStart.toDouble(), 0.01)
                assertEquals(print.right.toDouble(), system.bars.last().xEnd.toDouble(), 0.01)
            }
        }
    }

    @Test fun selectedPartsFilterRowsButNeverChangeSource() {
        var s = ScoreFactory.empty(nowMs = 1L)
        s = AddPart("Violín", Clef.TREBLE, 2L).apply(s)
        val id = s.parts[1].id
        val print = ScorePrintLayout.plan(s, ScorePrintOptions(selectedPartIds = setOf(id)))
        assertEquals(listOf("Violín"), print.rows.map { it.partName })
        assertEquals(2, s.parts.size)
    }

    @Test fun invalidSettingsAreRejectedRatherThanSilentlyIgnored() {
        val s = score(3)
        assertFails { ScorePrintLayout.plan(s, ScorePrintOptions(staffScale = 0.3f)) }
        assertFails { ScorePrintLayout.plan(s, ScorePrintOptions(selectedPartIds = setOf("missing"))) }
        assertFails { ScorePrintLayout.plan(s, ScorePrintOptions(pageBreakBeforeMeasures = setOf(99))) }
        assertFails { ScorePrintLayout.plan(s, ScorePrintOptions(pageBreakBeforeMeasures = setOf(1))) }
    }

    @Test fun tinyPageWithTooManyStavesFailsLoudly() {
        var s = ScoreFactory.empty(nowMs = 1L)
        repeat(10) { n -> s = AddPart("Parte ${n + 2}", Clef.TREBLE, (n + 2).toLong()).apply(s) }
        assertFails {
            ScorePrintLayout.plan(s, ScorePrintOptions(orientation = PrintOrientation.LANDSCAPE,
                staffScale = 1.25f))
        }
    }

    @Test fun printingExtremeLedgerNotesIncreasesRowHeight() {
        val s = ScoreFactory.empty(nowMs = 1L)
        val low = WrittenPitch(SpelledPitchClass(NoteStep.C), 1)
        val next = AppendToVoice(1, listOf(low), Fraction.ONE, 2L).apply(s)
        assertTrue(ScorePrintLayout.plan(next).rowHeight > ScorePrintLayout.plan(s).rowHeight)
    }

    @Test fun expressiveScoreReservesVerticalSpaceWithoutChangingPlainScores() {
        var score = ScoreFactory.empty(nowMs = 1L)
        score = AppendMusic(listOf(WrittenPitch(SpelledPitchClass(NoteStep.E), 4)),
            Fraction.ONE, 2L).apply(score)
        val plain = ScorePrintLayout.plan(score)
        val id = score.parts[0].staves[0].measures[0].voices[0].events.first().id
        val changed = ChangeNoteExpression(id,
            setOf(NoteArticulation.ACCENT, NoteArticulation.STACCATO), DynamicMark.F, 3L).apply(score)
        val print = ScorePrintLayout.plan(changed)
        assertTrue(print.rowHeight > plain.rowHeight)
        assertEquals(plain.pages.flatMap { it.systems }.flatMap { it.bars }.map { it.measureNumber },
            print.pages.flatMap { it.systems }.flatMap { it.bars }.map { it.measureNumber })
    }

    private fun assertFails(action: () -> Unit) {
        var threw = false
        try { action() } catch (_: IllegalArgumentException) { threw = true }
        assertTrue(threw)
    }
}
