package org.partituras.core

/** Backup selection and cadence, kept independent from Android I/O for regression tests. */
object ScoreRecovery {
    const val CHECKPOINT_INTERVAL_MILLIS = 120_000L

    data class Result<T>(val value: T, val fromBackup: Boolean)

    /** The primary error stays visible when both copies fail. */
    fun <T> read(primary: () -> T, backup: () -> T): Result<T> {
        return try {
            Result(primary(), false)
        } catch (original: Exception) {
            try {
                Result(backup(), true)
            } catch (backupError: Exception) {
                original.addSuppressed(backupError)
                throw original
            }
        }
    }

    fun shouldCheckpoint(lastModifiedMs: Long?, nowMs: Long): Boolean {
        if (lastModifiedMs == null || lastModifiedMs <= 0L) return true
        // A clock correction must not disable future recovery snapshots.
        if (nowMs < lastModifiedMs) return true
        return nowMs - lastModifiedMs >= CHECKPOINT_INTERVAL_MILLIS
    }
}
