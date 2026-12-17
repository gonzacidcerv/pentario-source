package org.partituras.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A portable, offline backup of all PENTARIO native JSON documents. */
data class LibraryBackupItem(val id: String, val json: ByteArray)

/**
 * ZIP format v1: manifest.txt and scores/<uuid>.score.json.
 * Manifest lists each UUID and its SHA-256; a damaged or incomplete archive is
 * rejected before the app writes a single restored composition.
 *
 * ScoreJson validation and fresh IDs belong to the Android layer: these methods
 * deliberately know nothing about a particular native JSON schema.
 */
object LibraryBackupArchive {
    const val MAX_ARCHIVE_BYTES = 32 * 1024 * 1024
    const val MAX_DOCUMENT_BYTES = 10 * 1024 * 1024
    const val MAX_TOTAL_BYTES = 40 * 1024 * 1024
    const val MAX_DOCUMENTS = 200
    private const val MARKER = "PENTARIO-LIBRARY-1"
    private const val MANIFEST = "manifest.txt"
    private val digestPattern = Regex("[a-f0-9]{64}")

    fun pack(items: List<LibraryBackupItem>): ByteArray {
        require(items.isNotEmpty()) { "No hay partituras para incluir en la copia" }
        require(items.size <= MAX_DOCUMENTS) { "Hay demasiadas partituras en la biblioteca" }
        val ordered = items.sortedBy { it.id }
        require(ordered.map { it.id }.distinct().size == ordered.size) { "Identificadores de partitura duplicados" }
        var total = 0L
        ordered.forEach {
            require(validId(it.id)) { "Identificador de partitura no valido" }
            require(it.json.isNotEmpty() && it.json.size <= MAX_DOCUMENT_BYTES) { "Partitura demasiado grande" }
            total += it.json.size.toLong()
            require(total <= MAX_TOTAL_BYTES) { "La biblioteca supera el limite de la copia" }
        }
        val manifest = buildString {
            append(MARKER).append('\n')
            ordered.forEach { append(it.id).append(' ').append(sha256(it.json)).append('\n') }
        }.toByteArray(Charsets.UTF_8)
        val result = ByteArrayOutputStream()
        ZipOutputStream(result).use { zip ->
            zip.setLevel(Deflater.BEST_SPEED)
            fun entry(name: String, bytes: ByteArray) {
                zip.putNextEntry(ZipEntry(name).apply { time = 0L })
                zip.write(bytes)
                zip.closeEntry()
            }
            entry(MANIFEST, manifest)
            ordered.forEach { entry("scores/${it.id}.score.json", it.json) }
        }
        require(result.size() <= MAX_ARCHIVE_BYTES) { "La copia comprimida supera el limite permitido" }
        return result.toByteArray()
    }

    fun unpack(data: ByteArray): List<LibraryBackupItem> {
        require(data.isNotEmpty() && data.size <= MAX_ARCHIVE_BYTES) { "El archivo de copia es demasiado grande o esta vacio" }
        val files = linkedMapOf<String, ByteArray>()
        var total = 0L
        ZipInputStream(ByteArrayInputStream(data)).use { zip ->
            var count = 0
            while (true) {
                val entry = zip.nextEntry ?: break
                count++
                require(count <= MAX_DOCUMENTS + 1) { "La copia contiene demasiados archivos" }
                require(!entry.isDirectory) { "Carpetas inesperadas en la copia" }
                val path = entry.name
                require(path == MANIFEST || (path.startsWith("scores/") && path.endsWith(".score.json") &&
                    validId(path.removePrefix("scores/").removeSuffix(".score.json")) &&
                    path.count { it == '/' } == 1)) { "Ruta no permitida dentro de la copia" }
                require(!files.containsKey(path)) { "Archivos duplicados en la copia" }
                val bytes = BoundedStreams.read(zip, if (path == MANIFEST) 32 * 1024 else MAX_DOCUMENT_BYTES)
                require(bytes.isNotEmpty()) { "Archivo vacio dentro de la copia" }
                total += bytes.size.toLong()
                require(total <= MAX_TOTAL_BYTES) { "La copia descomprimida supera el limite" }
                files[path] = bytes
                zip.closeEntry() // also checks the ZIP CRC of each document
            }
        }
        val manifestBytes = files.remove(MANIFEST) ?: error("Falta el manifiesto PENTARIO")
        val lines = manifestBytes.toString(Charsets.UTF_8).trimEnd('\n').split('\n')
        require(lines.firstOrNull() == MARKER) { "Version desconocida del archivo de biblioteca" }
        require(lines.size in 2..MAX_DOCUMENTS + 1) { "Manifiesto sin partituras o demasiado grande" }
        val declared = linkedMapOf<String, String>()
        for (line in lines.drop(1)) {
            val pieces = line.split(' ')
            require(pieces.size == 2 && validId(pieces[0]) && digestPattern.matches(pieces[1])) {
                "Manifiesto de biblioteca no valido"
            }
            require(declared.put(pieces[0], pieces[1]) == null) { "Partitura repetida en el manifiesto" }
        }
        require(files.size == declared.size) { "Faltan partituras o hay archivos extra en la copia" }
        return declared.map { (id, digest) ->
            val bytes = files["scores/$id.score.json"] ?: error("Falta la partitura declarada: $id")
            require(sha256(bytes) == digest) { "Integridad incorrecta de la partitura: $id" }
            LibraryBackupItem(id, bytes)
        }
    }

    private fun validId(id: String): Boolean =
        runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)

    private fun sha256(data: ByteArray): String {
        val alphabet = "0123456789abcdef"
        return buildString {
            for (byte in MessageDigest.getInstance("SHA-256").digest(data)) {
                val value = byte.toInt() and 0xff
                append(alphabet[value ushr 4]).append(alphabet[value and 0x0f])
            }
        }
    }
}
