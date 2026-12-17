package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class ScoreRecoveryTest {
    @Test fun primaryIsPreferredWhenValid() {
        var backupCalled = false
        val result = ScoreRecovery.read({ "new" }, { backupCalled = true; "old" })
        assertEquals("new", result.value)
        assertTrue(!(result.fromBackup))
        assertTrue(!(backupCalled))
    }

    @Test fun backupIsReturnedWhenPrimaryCannotBeRead() {
        val result = ScoreRecovery.read<String>({ throw IllegalArgumentException("damaged") }, { "good" })
        assertEquals("good", result.value)
        assertTrue(result.fromBackup)
    }

    @Test fun bothFailuresPreserveOriginalError() {
        val original = IllegalStateException("primary invalid")
        val backupError = IllegalArgumentException("backup invalid")
        try {
            ScoreRecovery.read<String>({ throw original }, { throw backupError })
            fail("Expected primary exception")
        } catch (caught: IllegalStateException) {
            assertTrue(original === caught)
            assertEquals(1, caught.suppressed.size)
            assertTrue(backupError === caught.suppressed[0])
        }
    }

    @Test fun periodicSnapshotsAvoidPerNoteDiskWritesAndSurviveClockReversal() {
        assertTrue(ScoreRecovery.shouldCheckpoint(null, 5_000L))
        assertTrue(!(ScoreRecovery.shouldCheckpoint(5_000L, 15_000L)))
        assertTrue(!(ScoreRecovery.shouldCheckpoint(5_000L, 124_999L)))
        assertTrue(ScoreRecovery.shouldCheckpoint(5_000L, 125_000L))
        assertTrue(ScoreRecovery.shouldCheckpoint(5_000L, 1_000L))
    }
}
