package org.partituras.app.data

import android.content.Context
import android.util.AtomicFile
import org.partituras.core.BoundedStreams
import org.partituras.core.ScoreDocument
import org.partituras.core.ScoreRecovery
import java.io.File
import java.io.IOException
import java.util.UUID

internal data class ScanResult(
    val scores: List<ScoreDocument>,
    val unreadableCount: Int,
    val recoveredCount: Int = 0
)

/**
 * Internal-device storage only. Atomic replacement prevents truncated saves.
 * A periodically refreshed, independent recovery snapshot survives a damaged
 * primary file. Recovery is visible to the user; corrupt primaries are never
 * silently deleted during a scan.
 */
internal class LocalScoresStore(context: Context) {
    private val directory = File(context.filesDir, "scores").apply { mkdirs() }
    private val maxBytes = 10L * 1024 * 1024

    @Synchronized fun scan(): ScanResult {
        val items = mutableListOf<ScoreDocument>()
        var unreadable = 0
        var recovered = 0
        // Include backup-only scores too. A missing primary must not make an otherwise
        // intact recovery snapshot disappear from the library until a manual restore.
        val suffixes = listOf(".score.json", ".score.backup.json")
        val ids = directory.listFiles { f -> f.isFile && suffixes.any { suffix -> f.name.endsWith(suffix) } }
            .orEmpty().map { file ->
                val suffix = suffixes.first { file.name.endsWith(it) }
                file.name.removeSuffix(suffix)
            }.distinct()
        ids.forEach { id ->
            try {
                val result = readRecoverable(id)
                items.add(result.value)
                if (result.fromBackup) recovered++
            } catch (_: Exception) {
                // Preserve damaged files for diagnosis; never remove user work here.
                unreadable++
            }
        }
        return ScanResult(items, unreadable, recovered)
    }

    @Synchronized fun save(document: ScoreDocument) {
        val file = fileFor(document.id)
        val backup = backupFileFor(document.id)
        val bytes = ScoreJson.encode(document).toByteArray(Charsets.UTF_8)
        require(bytes.size <= maxBytes) { "Document is too large" }

        // Refresh from the LAST valid saved document, not from uncommitted edits.
        // Throttling avoids extra disk writes and JSON decoding for every note tap.
        val lastBackupMs = backup.takeIf { it.isFile }?.lastModified()
        if (file.isFile && ScoreRecovery.shouldCheckpoint(lastBackupMs, System.currentTimeMillis())) {
            try {
                val previous = readRaw(file)
                val previousDocument = ScoreJson.decode(previous.toString(Charsets.UTF_8))
                require(previousDocument.id == document.id) { "Mismatched ID" }
                atomicWrite(backup, previous)
            } catch (_: Exception) {
                // A failed backup must never block saving the new valid document.
                // Any earlier backup is left untouched by the failed atomic write.
            }
        }

        atomicWrite(file, bytes)
        if (!backup.isFile) {
            // New compositions also get an initial recovery copy after their
            // successful primary save, even before the first edit.
            runCatching { atomicWrite(backup, bytes) }
        }
    }

    @Synchronized fun delete(id: String) {
        val file = fileFor(id)
        val backup = backupFileFor(id)
        AtomicFile(file).delete()
        if (file.exists()) throw IOException("Unable to remove document")
        AtomicFile(backup).delete()
        if (backup.exists()) throw IOException("Unable to remove backup")
    }

    @Synchronized fun open(id: String): ScoreDocument = readRecoverable(id).value

    /** Never let a restored copy replace any existing file, even one that is damaged. */
    @Synchronized fun contains(id: String): Boolean = fileFor(id).exists() || backupFileFor(id).exists()

    private fun readRecoverable(id: String): ScoreRecovery.Result<ScoreDocument> {
        val file = fileFor(id)
        val backup = backupFileFor(id)
        return ScoreRecovery.read(
            primary = { readVerified(file, id) },
            backup = { readVerified(backup, id) }
        )
    }

    private fun readVerified(file: File, id: String): ScoreDocument {
        val result = ScoreJson.decode(readRaw(file).toString(Charsets.UTF_8))
        require(result.id == id) { "Mismatched ID" }
        return result
    }

    private fun readRaw(file: File): ByteArray = AtomicFile(file).openRead().use {
        BoundedStreams.read(it, maxBytes.toInt())
    }

    private fun atomicWrite(file: File, bytes: ByteArray) {
        val atomic = AtomicFile(file)
        val stream = atomic.startWrite()
        try {
            stream.write(bytes)
            atomic.finishWrite(stream)
        } catch (error: Exception) {
            atomic.failWrite(stream)
            throw error
        }
    }

    private fun fileFor(id: String): File = File(directory, "${validId(id)}.score.json")
    private fun backupFileFor(id: String): File = File(directory, "${validId(id)}.score.backup.json")

    private fun validId(id: String): String {
        require(runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)) {
            "Invalid document ID"
        }
        return id
    }
}
