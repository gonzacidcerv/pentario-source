package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class PlaybackProgressGateTest {
    @Test fun limitsUpdatesToAroundSevenPerSecondAt22050Hz() {
        val gate = PlaybackProgressGate(22_050)
        val published = (0L..22_050L step 1_024).filter(gate::shouldPublish)
        assertTrue(published.size in 6..8)
        assertEquals(0L, published.first())
    }

    @Test fun resumedPlaybackUsesAbsoluteFrames() {
        val gate = PlaybackProgressGate(22_050, initialFrame = 110_250L)
        assertTrue(!(gate.shouldPublish(110_000L)))
        assertTrue(gate.shouldPublish(110_250L))
        assertTrue(!(gate.shouldPublish(111_000L)))
        assertTrue(gate.shouldPublish(114_000L))
    }
}
