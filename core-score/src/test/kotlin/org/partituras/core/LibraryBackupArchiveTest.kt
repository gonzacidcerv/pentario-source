package org.partituras.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LibraryBackupArchiveTest {
    private val first = "11111111-1111-4111-8111-111111111111"
    private val second = "22222222-2222-4222-8222-222222222222"
    private val original = listOf(
        LibraryBackupItem(second, "{\"title\":\"Sonata\"}".toByteArray()),
        LibraryBackupItem(first, "{\"title\":\"Sinfonia\"}".toByteArray())
    )

    private fun archive(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            for ((name, value) in entries) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(value)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    @Test fun packsRestoresWholeLibraryAndChecksums() {
        val bytes = LibraryBackupArchive.pack(original)
        val restored = LibraryBackupArchive.unpack(bytes)
        assertEquals(listOf(first, second), restored.map { it.id })
        assertEquals("{\"title\":\"Sinfonia\"}", restored[0].json.toString(Charsets.UTF_8))
        assertEquals("{\"title\":\"Sonata\"}", restored[1].json.toString(Charsets.UTF_8))
        assertTrue(bytes.contentEquals(LibraryBackupArchive.pack(original.reversed())))
    }

    @Test fun rejectsWrongFormatMissingManifestAndArbitraryZip() {
        assertTrue(runCatching { LibraryBackupArchive.unpack(byteArrayOf(1, 2, 3)) }.isFailure)
        val noManifest = archive("scores/$first.score.json" to "ok".toByteArray())
        assertTrue(runCatching { LibraryBackupArchive.unpack(noManifest) }.isFailure)
        val unexpected = archive("manifest.txt" to "PENTARIO-LIBRARY-1\n".toByteArray(),
            "other.txt" to byteArrayOf(1))
        assertTrue(runCatching { LibraryBackupArchive.unpack(unexpected) }.isFailure)
    }

    @Test fun rejectsTamperedDocumentEvenWhenZipCrcIsRecomputed() {
        val packed = LibraryBackupArchive.pack(original)
        val data = LibraryBackupArchive.unpack(packed)
        val badContent = data.first().json.clone().apply { this[0] = 'X'.code.toByte() }
        val validZipWithBadHash = archive(
            "manifest.txt" to "PENTARIO-LIBRARY-1\n$first ${"0".repeat(64)}\n".toByteArray(),
            "scores/$first.score.json" to badContent)
        assertTrue(runCatching { LibraryBackupArchive.unpack(validZipWithBadHash) }.isFailure)
        assertTrue(packed.size > 100)
    }

    @Test fun rejectsPathTraversalDuplicatesAndInvalidIds() {
        val manifest = "PENTARIO-LIBRARY-1\n$first ${"0".repeat(64)}\n".toByteArray()
        assertTrue(runCatching { LibraryBackupArchive.unpack(archive("manifest.txt" to manifest,
            "../scores/$first.score.json" to byteArrayOf(1))) }.isFailure)
        assertTrue(runCatching { LibraryBackupArchive.pack(listOf(original[0], original[0])) }.isFailure)
        assertTrue(runCatching { LibraryBackupArchive.pack(listOf(LibraryBackupItem("../bad", byteArrayOf(1)))) }.isFailure)
    }

    @Test fun rejectsOversizedInputBeforeCompressionAndEmptyArchive() {
        assertTrue(runCatching { LibraryBackupArchive.pack(emptyList()) }.isFailure)
        assertTrue(runCatching { LibraryBackupArchive.pack(listOf(
            LibraryBackupItem(first, ByteArray(LibraryBackupArchive.MAX_DOCUMENT_BYTES + 1)))) }.isFailure)
        assertTrue(runCatching { LibraryBackupArchive.unpack(ByteArray(LibraryBackupArchive.MAX_ARCHIVE_BYTES + 1)) }.isFailure)
    }

    @Test fun refusesIncompleteBackupEvenWhenRemainingEntriesAreValid() {
        val valid = LibraryBackupArchive.pack(original)
        val missingScore = archive(
            "manifest.txt" to "PENTARIO-LIBRARY-1\n$first ${"0".repeat(64)}\n$second ${"0".repeat(64)}\n".toByteArray(),
            "scores/$first.score.json" to original[1].json
        )
        assertTrue(runCatching { LibraryBackupArchive.unpack(missingScore) }.isFailure)
        assertEquals(2, LibraryBackupArchive.unpack(valid).size)
    }

    @Test fun refusesZipWithUnexpectedDirectoryAndUnsupportedManifestVersion() {
        val badManifest = archive("manifest.txt" to "PENTARIO-LIBRARY-99\n".toByteArray())
        assertTrue(runCatching { LibraryBackupArchive.unpack(badManifest) }.isFailure)
        val directory = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("scores/")); zip.closeEntry()
            }
        }.toByteArray()
        assertTrue(runCatching { LibraryBackupArchive.unpack(directory) }.isFailure)
    }

    @Test fun rejectsMoreThanMaximumDocumentsBeforeWritingArchive() {
        val many = (0..LibraryBackupArchive.MAX_DOCUMENTS).map { index ->
            LibraryBackupItem(java.util.UUID.nameUUIDFromBytes("doc-$index".toByteArray()).toString(), byteArrayOf(1))
        }
        assertTrue(runCatching { LibraryBackupArchive.pack(many) }.isFailure)
    }

}
