package org.partituras.app.ui

import org.junit.Assert.*
import org.junit.Test

class EditorViewportTest {
    @Test fun splitWorkspaceOnlyWithUsableWidthAndHeight() {
        assertFalse("Compact/short windows stay single-pane", EditorViewport.forWindow(393, 852).splitWorkspace)
        assertFalse("Compact/short windows stay single-pane", EditorViewport.forWindow(720, 1280).splitWorkspace)
        assertTrue(EditorViewport.forWindow(800, 1280).splitWorkspace)
        assertTrue(EditorViewport.forWindow(1024, 640).splitWorkspace)
        assertFalse("Compact/short windows stay single-pane", EditorViewport.forWindow(1024, 460).splitWorkspace)
        assertEquals(278, EditorViewport.forWindow(800, 1280).sidebarWidthDp)
        assertEquals(308, EditorViewport.forWindow(1200, 800).sidebarWidthDp)
    }

    @Test fun fullPianoCountsAll88KeysFromA0ThroughC8() {
        assertEquals(7, PianoViewport.OCTAVES)
        assertEquals(52, PianoViewport.WHITE_KEYS)
        assertEquals(36, PianoViewport.BLACK_KEYS)
        assertEquals(88, PianoViewport.TOTAL_KEYS)
        assertEquals(21, PianoViewport.LOWEST_MIDI)
        assertEquals(108, PianoViewport.HIGHEST_MIDI)
        assertEquals(88, PianoViewport.HIGHEST_MIDI - PianoViewport.LOWEST_MIDI + 1)
        assertEquals(2, PianoViewport.LEADING_WHITE_KEYS)
        assertEquals(1, PianoViewport.LEADING_BLACK_KEYS)
        assertEquals(1, PianoViewport.TRAILING_WHITE_KEYS)
    }

    @Test fun jumpToOctaveKeepsValidScrollForDifferentWindowSizes() {
        for (whitePx in intArrayOf(44, 50, 80)) {
            for (viewport in intArrayOf(320, 540, 920, 4000)) {
                val end = (PianoViewport.WHITE_KEYS * whitePx - viewport).coerceAtLeast(0)
                for (octave in -10..20) {
                    val x = PianoViewport.targetPx(octave, viewport, whitePx)
                    assertTrue("Bad scroll=$x for $octave", x in 0..end)
                    if (octave in 2..6 && end > 0 && viewport < whitePx * 7 * 3) {
                        // Middle octaves stay in the viewport when enough content exists.
                        val octaveFromScroll = PianoViewport.centreOctave(x, viewport, whitePx)
                        assertEquals(octave, octaveFromScroll)
                    }
                }
            }
        }
    }

    @Test fun swipeIsIndependentAndClampedAtEnds() {
        assertEquals(1, PianoViewport.centreOctave(0, 250, 50))
        assertEquals(4, PianoViewport.centreOctave(PianoViewport.targetPx(4, 500, 50), 500, 50))
        assertEquals(7, PianoViewport.centreOctave(100000, 500, 50))
        assertTrue(PianoViewport.targetPx(7, 500, 50) > PianoViewport.targetPx(1, 500, 50))
    }
}
