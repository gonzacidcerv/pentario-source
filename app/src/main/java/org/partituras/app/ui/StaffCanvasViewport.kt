package org.partituras.app.ui

/**
 * Vertical space for an editable musical staff. The drawing and touch targets
 * share the same translated origin; offsets are expressed in *unzoomed* dp.
 *
 * A staff contains five lines with 16 dp spacing, the top line is normally at
 * 36 dp and the bottom line at 100 dp. High/low notes may sit far outside that
 * area, so fixed-height canvases cut off their ledger lines and touch targets.
 * This viewport expands only as much as the actual pitches require.
 */
internal data class StaffCanvasViewport(
    val topInsetDp: Float,
    val bottomInsetDp: Float
) {
    val heightDp: Float get() = BASE_HEIGHT_DP + topInsetDp + bottomInsetDp
    val staffTopDp: Float get() = STAFF_TOP_DP + topInsetDp

    companion object {
        const val BASE_HEIGHT_DP = 164f
        const val STAFF_TOP_DP = 36f
        const val STAFF_SPACE_DP = 16f
        private const val HEAD_AND_STEM_CLEARANCE_DP = 44f
        private const val TOP_CLEARANCE_DP = 20f
        private const val BOTTOM_CLEARANCE_DP = 16f
        private const val BOTTOM_LINE_DP = STAFF_TOP_DP + 4f * STAFF_SPACE_DP

        /**
         * Offsets are diatonic steps relative to the lowest staff line.
         * For treble clef, E4 = 0, C4 = -2, G5 = 9, A0 = -25, C8 = 26.
         * This deliberately uses *written* pitches: accidentals do not change
         * the vertical position. Empty measures retain the compact base height.
         */
        fun forDiatonicOffsets(offsets: List<Int>): StaffCanvasViewport {
            if (offsets.isEmpty()) return StaffCanvasViewport(0f, 0f)
            val highestY = BOTTOM_LINE_DP - offsets.max() * STAFF_SPACE_DP / 2f
            val lowestY = BOTTOM_LINE_DP - offsets.min() * STAFF_SPACE_DP / 2f
            val top = (TOP_CLEARANCE_DP + HEAD_AND_STEM_CLEARANCE_DP - highestY).coerceAtLeast(0f)
            val bottom = (lowestY + HEAD_AND_STEM_CLEARANCE_DP -
                (BASE_HEIGHT_DP - BOTTOM_CLEARANCE_DP)).coerceAtLeast(0f)
            return StaffCanvasViewport(top, bottom)
        }

        /** Whole padded canvas, not just the visible five lines, is touchable. */
        fun includesTouchY(yDp: Float, viewport: StaffCanvasViewport): Boolean =
            yDp >= 0f && yDp <= viewport.heightDp
    }
}
