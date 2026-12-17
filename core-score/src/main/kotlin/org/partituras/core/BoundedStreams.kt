package org.partituras.core

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream

/**
 * Reads a user-selected file with an explicit memory limit. Unlike readBytes(), this
 * fails as soon as the limit is exceeded, even when a provider lies about its size.
 * Does not close the stream; the caller owns its lifecycle.
 */
object BoundedStreams {
    fun read(input: InputStream, maxBytes: Int): ByteArray {
        require(maxBytes > 0) { "El límite de archivo debe ser positivo" }
        val output = ByteArrayOutputStream(minOf(maxBytes, 8192))
        val buffer = ByteArray(8192)
        var zeroReads = 0
        while (true) {
            // Reading up to maxBytes+1 detects oversized input without unbounded allocation.
            val room = (maxBytes.toLong() + 1 - output.size()).toInt()
            if (room <= 0) throw IOException("El archivo supera el límite de $maxBytes bytes")
            val count = input.read(buffer, 0, minOf(room, buffer.size))
            if (count < 0) break
            if (count == 0) {
                // A malfunctioning document provider should not hang the UI indefinitely.
                if (++zeroReads >= 16) throw IOException("El archivo no devuelve datos de lectura")
                continue
            }
            zeroReads = 0
            output.write(buffer, 0, count)
        }
        return output.toByteArray()
    }
}
