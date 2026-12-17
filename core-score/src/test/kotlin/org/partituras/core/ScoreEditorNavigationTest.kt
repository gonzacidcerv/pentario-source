package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScoreEditorNavigationTest {
    @Test fun noJumpWhenWritingCursorIsVisible() {
        assertEquals(120, ScoreEditorNavigation.horizontalTarget(270f, 120, 330, 700))
    }
    @Test fun scrollFollowsCursorBeyondRightMargin() {
        val target = ScoreEditorNavigation.horizontalTarget(489f, 120, 330, 700)
        assertTrue(target > 120)
        assertTrue(target <= 700)
    }
    @Test fun scrollBackwardsWhenCursorMovesToEarlierNotes() {
        assertTrue(ScoreEditorNavigation.horizontalTarget(35f, 200, 320, 700) < 200)
    }
    @Test fun avoidOvershootingOnLastVisibleNotes() {
        assertEquals(350, ScoreEditorNavigation.horizontalTarget(1500f, 300, 330, 350))
    }
    @Test fun noScrollOnNarrowOrInvalidViewport() {
        assertEquals(0, ScoreEditorNavigation.horizontalTarget(100f, 0, 0, 0))
    }
    @Test fun verticalRevealUsesStaffPositionInsteadOfCardHeight() {
        assertTrue(!ScoreEditorNavigation.measureNeedsReveal(170, 0, 300, 35))
        assertTrue(ScoreEditorNavigation.measureNeedsReveal(290, 0, 300, 35))
        assertTrue(ScoreEditorNavigation.measureNeedsReveal(-10, 0, 300, 35))
    }
}
