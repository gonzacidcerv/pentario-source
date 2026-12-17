package android.os

import java.io.FileDescriptor
import java.io.FileOutputStream

class Bundle
class CancellationSignal(var isCanceled: Boolean = false)
class ParcelFileDescriptor(private val stream: FileOutputStream) {
    val fileDescriptor: FileDescriptor get() = stream.fd
    fun close() { stream.close() }
}
