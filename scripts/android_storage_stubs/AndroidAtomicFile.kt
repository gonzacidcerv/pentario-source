package android.util

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Test-only analogue for file-level atomic replacement, NOT the Android SDK. */
class AtomicFile(private val base: File) {
    private val pending get() = File(base.parentFile, base.name + ".new")
    fun openRead(): FileInputStream = FileInputStream(base)
    fun startWrite(): FileOutputStream {
        base.parentFile.mkdirs()
        return FileOutputStream(pending)
    }
    fun finishWrite(stream: FileOutputStream) {
        stream.fd.sync()
        stream.close()
        Files.move(pending.toPath(), base.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }
    fun failWrite(stream: FileOutputStream) {
        runCatching { stream.close() }
        pending.delete()
    }
    fun delete() {
        base.delete()
        pending.delete()
    }
}
