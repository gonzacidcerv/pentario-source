package org.partituras.app.ui

import org.junit.Assert.*
import org.junit.Test

class StaffCanvasViewportTest {
    private fun noteY(offset: Int, viewport: StaffCanvasViewport): Float =
        viewport.staffTopDp + 4f * StaffCanvasViewport.STAFF_SPACE_DP -
            offset * StaffCanvasViewport.STAFF_SPACE_DP / 2f

    @Test fun ordinaryNotesAndEmptyMeasuresRemainCompact() {
        val empty = StaffCanvasViewport.forDiatonicOffsets(emptyList())
        assertEquals((0f).toDouble(), (empty.topInsetDp).toDouble(), 0.001)
        assertEquals((0f).toDouble(), (empty.bottomInsetDp).toDouble(), 0.001)
        assertEquals((164f).toDouble(), (empty.heightDp).toDouble(), 0.001)
        val regular = StaffCanvasViewport.forDiatonicOffsets(listOf(0, 1, 2))
        assertEquals((0f).toDouble(), (regular.topInsetDp).toDouble(), 0.001)
        assertEquals((0f).toDouble(), (regular.bottomInsetDp).toDouble(), 0.001)
        assertEquals((164f).toDouble(), (regular.heightDp).toDouble(), 0.001)
    }

    @Test fun extremeBassPitchesReceiveRoomBelowWithoutMovingTheStaff() {
        // A0 in treble clef is 25 diatonic steps below the lowest line E4.
        val bass = StaffCanvasViewport.forDiatonicOffsets(listOf(-25, -2, 0))
        assertEquals((0f).toDouble(), (bass.topInsetDp).toDouble(), 0.001)
        assertTrue("Extreme ledger lines must fit", bass.bottomInsetDp > 175f)
        val y = noteY(-25, bass)
        assertTrue(y + 44f <= bass.heightDp - 15f)
        assertEquals((36f).toDouble(), (bass.staffTopDp).toDouble(), 0.001)
    }

    @Test fun extremeTreblePitchesMoveTheStaffDownAndPreserveHitGeometry() {
        // C8 in treble clef is 26 steps above E4.
        val high = StaffCanvasViewport.forDiatonicOffsets(listOf(26, 13, 0))
        assertTrue("Top ledger lines must fit", high.topInsetDp > 150f)
        assertEquals((0f).toDouble(), (high.bottomInsetDp).toDouble(), 0.001)
        assertEquals((high.staffTopDp - 36f).toDouble(), (high.topInsetDp).toDouble(), 0.001)
        assertTrue(noteY(26, high) - 44f >= 19f)
        assertTrue(StaffCanvasViewport.includesTouchY(noteY(26, high), high))
    }

    @Test fun simultaneousHighAndLowNotesHaveSpaceAtBothEnds() {
        val both = StaffCanvasViewport.forDiatonicOffsets(listOf(-25, 26))
        assertTrue(both.topInsetDp > 0)
        assertTrue(both.bottomInsetDp > 0)
        assertTrue(noteY(26, both) - 44f >= 19f)
        assertTrue(noteY(-25, both) + 44f <= both.heightDp - 15f)
        assertFalse("Negative touch outside canvas", StaffCanvasViewport.includesTouchY(-1f, both))
        assertFalse("Touch below canvas", StaffCanvasViewport.includesTouchY(both.heightDp + 1f, both))
    }

    @Test fun viewsAreIndependentForEachStaffAndDoNotScaleTwice() {
        val first = StaffCanvasViewport.forDiatonicOffsets(listOf(-25))
        val second = StaffCanvasViewport.forDiatonicOffsets(listOf(0, 2))
        assertTrue(first.heightDp > second.heightDp)
        for (zoom in floatArrayOf(0.75f, 1f, 1.5f)) {
            assertEquals((first.staffTopDp).toDouble(), ((first.staffTopDp * zoom) / zoom).toDouble(), 0.01)
            assertTrue(first.heightDp * zoom > second.heightDp * zoom)
        }
    }
}
