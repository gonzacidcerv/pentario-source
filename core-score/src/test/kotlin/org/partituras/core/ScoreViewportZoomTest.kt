package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScoreViewportZoomTest {
    @Test fun startsAtActualSize() {
        assertEquals(1.0, ScoreViewportZoom.clamp(1f).toDouble(), 0.001)
    }
    @Test fun pinchZoomIsClampedAtBothEnds() {
        assertEquals(2.25, ScoreViewportZoom.pinch(2f, 4f).toDouble(), 0.001)
        assertEquals(0.75, ScoreViewportZoom.pinch(1f, 0.1f).toDouble(), 0.001)
    }
    @Test fun invalidScaleDoesNotCorruptZoom() {
        assertEquals(1.5, ScoreViewportZoom.pinch(1.5f, Float.NaN).toDouble(), 0.001)
        assertEquals(1.5, ScoreViewportZoom.pinch(1.5f, -2f).toDouble(), 0.001)
    }
    @Test fun buttonsAdvanceInQuarterStepsAndRespectLimits() {
        assertEquals(1.25, ScoreViewportZoom.button(1f, 1).toDouble(), 0.001)
        assertEquals(1.0, ScoreViewportZoom.button(1.25f, -1).toDouble(), 0.001)
        assertEquals(0.75, ScoreViewportZoom.button(1f, -100).toDouble(), 0.001)
    }
    @Test fun touchAndDrawingUseSameTransform() {
        val screenX = ScoreViewportZoom.screenCoordinate(167f, 1.75f)
        assertEquals(167.0, ScoreViewportZoom.logicalCoordinate(screenX, 1.75f).toDouble(), 0.001)
    }
    @Test fun zoomAroundFingerKeepsTheSameMusicalPointVisible() {
        // 300px viewport, finger at x=120px, original horizontal scroll=240px.
        assertEquals(600, ScoreViewportZoom.anchoredScroll(240, 1f, 2f, 120f, 1200))
    }
    @Test fun anchorRespectsTheScrollLimits() {
        assertEquals(0, ScoreViewportZoom.anchoredScroll(0, 1f, .75f, 150f, 300))
        assertEquals(250, ScoreViewportZoom.anchoredScroll(1000, 1f, 2f, 140f, 250))
    }
    @Test fun invalidAnchorDoesNotCrashTheEditor() {
        assertEquals(70, ScoreViewportZoom.anchoredScroll(70, 1f, 2f, Float.NaN, 300))
    }
}
