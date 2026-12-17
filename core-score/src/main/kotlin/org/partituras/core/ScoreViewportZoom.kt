package org.partituras.core

import kotlin.math.roundToInt

/** Pure zoom/viewport geometry: the musical model and saved document never change. */
object ScoreViewportZoom {
    const val MIN = 0.75f
    const val MAX = 2.25f
    const val STEP = 0.25f

    fun clamp(candidate: Float): Float = if (candidate.isFinite()) {
        candidate.coerceIn(MIN, MAX)
    } else 1f

    fun pinch(current: Float, factor: Float): Float =
        if (factor.isFinite() && factor > 0f) clamp(clamp(current) * factor) else clamp(current)

    fun button(current: Float, steps: Int): Float =
        clamp((clamp(current) + steps * STEP).let { (it * 100f).roundToInt() / 100f })

    /** Hit test in logical score coordinates while drawing the same glyphs enlarged. */
    fun logicalCoordinate(displayCoordinate: Float, zoom: Float): Float =
        displayCoordinate / clamp(zoom)

    fun screenCoordinate(logicalCoordinate: Float, zoom: Float): Float =
        logicalCoordinate * clamp(zoom)

    /** Preserve the point under the pinch centroid within a horizontal viewport. */
    fun anchoredScroll(oldScroll: Int, oldZoom: Float, newZoom: Float,
                       focalPointInViewport: Float, maxScroll: Int): Int {
        if (maxScroll <= 0) return 0
        val old = clamp(oldZoom)
        val next = clamp(newZoom)
        if (!focalPointInViewport.isFinite()) return oldScroll.coerceIn(0, maxScroll)
        val logicalPoint = (oldScroll.coerceAtLeast(0) + focalPointInViewport) / old
        return (logicalPoint * next - focalPointInViewport).roundToInt().coerceIn(0, maxScroll)
    }
}
