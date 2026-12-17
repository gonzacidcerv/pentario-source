package org.partituras.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.InputStream

class BoundedStreamsTest {
    @Test fun exactLimitIsAcceptedAndOneExtraByteIsRejected() {
        val data = ByteArray(16_384) { (it % 251).toByte() }
        assertTrue(data.contentEquals(BoundedStreams.read(ByteArrayInputStream(data), data.size)))
        val larger = data + byteArrayOf(123)
        assertTrue(runCatching { BoundedStreams.read(ByteArrayInputStream(larger), data.size) }.isFailure)
    }

    @Test fun emptyFileIsAcceptedAndZeroLengthLimitIsRejected() {
        assertEquals(0, BoundedStreams.read(ByteArrayInputStream(byteArrayOf()), 1).size)
        assertTrue(runCatching { BoundedStreams.read(ByteArrayInputStream(byteArrayOf()), 0) }.isFailure)
    }

    @Test fun readsAcrossUnevenInputChunksAndDoesNotCloseCallerOwnedStream() {
        val bytes = ByteArray(130) { it.toByte() }
        val input = object : ByteArrayInputStream(bytes) {
            var closed = false
            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, minOf(len, 7))
            override fun close() { closed = true; super.close() }
        }
        assertTrue(bytes.contentEquals(BoundedStreams.read(input, 130)))
        assertTrue(!input.closed)
    }

    @Test fun buggyProviderReturningZeroForeverCannotHangTheReader() {
        var attempts = 0
        val input = object : InputStream() {
            override fun read(): Int = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int { attempts++; return 0 }
        }
        assertTrue(runCatching { BoundedStreams.read(input, 1024) }.isFailure)
        assertEquals(16, attempts)
    }

    @Test fun intermittentZeroReadsAreRetriedWithoutLosingData() {
        val data = byteArrayOf(1, 2, 3)
        val input = object : ByteArrayInputStream(data) {
            var count = 0
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                count++
                return if (count == 1 || count == 3) 0 else super.read(b, off, len)
            }
        }
        assertTrue(data.contentEquals(BoundedStreams.read(input, 4)))
    }
}
