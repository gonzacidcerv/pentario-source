package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScorePrintPreviewTest {
    private fun score(bars: Int): ScoreDocument {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 1L)
        val pitch = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
        repeat(bars) { n ->
            score = AppendToVoice(1, listOf(pitch), Fraction.of(5), (n + 2).toLong()).apply(score)
        }
        return score
    }

    @Test fun singleMeasureIsNamedClearly() {
        val list = ScorePrintPreview.pages(ScorePrintLayout.plan(ScoreFactory.empty(nowMs = 1L)))
        assertEquals(1, list.size)
        assertEquals(1, list.first().number)
        assertEquals("compás 1", list.first().measureLabel)
        assertEquals(1, list.first().systemCount)
    }

    @Test fun pageSummariesMatchAllOriginalMeasuresWithoutGaps() {
        val planned = ScorePrintLayout.plan(score(55))
        val summaries = ScorePrintPreview.pages(planned)
        assertTrue(summaries.size >= 2)
        assertEquals((1..summaries.size).toList(), summaries.map { it.number })
        assertEquals(1, summaries.first().firstMeasure)
        assertEquals(55, summaries.last().lastMeasure)
        summaries.zipWithNext().forEach { (before, after) ->
            assertEquals(before.lastMeasure + 1, after.firstMeasure)
        }
        assertEquals(planned.pages.map { it.systems.size }, summaries.map { it.systemCount })
    }

    @Test fun forcedBreaksAreReflectedInPreview() {
        val summary = ScorePrintPreview.pages(ScorePrintLayout.plan(score(6),
            ScorePrintOptions(pageBreakBeforeMeasures = setOf(3, 5))))
        assertEquals(3, summary.size)
        assertEquals(1, summary[0].firstMeasure)
        assertEquals(2, summary[0].lastMeasure)
        assertEquals(3, summary[1].firstMeasure)
        assertEquals(4, summary[1].lastMeasure)
        assertEquals(5, summary[2].firstMeasure)
        assertEquals(6, summary[2].lastMeasure)
        assertEquals("compases 3–4", summary[1].measureLabel)
    }

    @Test fun detailedOutlineDoesNotMutateScore() {
        val original = score(7)
        val clone = original.copy()
        val layout = ScorePrintLayout.plan(original, ScorePrintOptions(
            paper = PrintPaper.LETTER, orientation = PrintOrientation.LANDSCAPE))
        assertTrue(ScorePrintPreview.pages(layout).isNotEmpty())
        assertEquals(clone, original)
    }
}
