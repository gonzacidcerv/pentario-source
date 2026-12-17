package org.partituras.core

import kotlin.math.min

/** Pure viewport calculations shared by writing and playback follow. */
object ScoreEditorNavigation {
    /**
     * Keep the active note safely inside the horizontal viewport, without
     * jerking the score on every key press when it is already visible.
     */
    fun horizontalTarget(focusX: Float, scroll: Int, viewport: Int, maxScroll: Int): Int {
        require(viewport >= 0 && maxScroll >= 0)
        val current = scroll.coerceIn(0, maxScroll)
        if (viewport == 0 || maxScroll == 0 || !focusX.isFinite()) return current
        val margin = min(54f, viewport * 0.17f)
        val target = when {
            focusX < current + margin -> (focusX - viewport * 0.30f).toInt()
            focusX > current + viewport - margin -> (focusX - viewport * 0.67f).toInt()
            else -> current
        }
        return target.coerceIn(0, maxScroll)
    }

    /** Test staff visibility, not whole measure-card visibility (cards may be tall). */
    fun measureNeedsReveal(staffY: Int, viewportStart: Int,
                           viewportEnd: Int, desiredMargin: Int): Boolean {
        require(viewportEnd >= viewportStart && desiredMargin >= 0)
        val margin = min(desiredMargin, (viewportEnd - viewportStart) / 4)
        return staffY < viewportStart + margin || staffY > viewportEnd - margin
    }
}
