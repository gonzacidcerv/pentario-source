package org.partituras.local

import android.content.Context
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintDocumentAdapter
import android.print.PrintManager
import org.partituras.app.pdf.PdfAndroidPrinter
import org.partituras.core.ScorePrintOptions
import java.io.FileOutputStream
import java.nio.file.Files

fun main() {
    val bytes = "%PDF-1.4\nsmoke-test\n".toByteArray()
    PdfAndroidPrinter.print(Context(), "Prueba impresión", bytes, 2, ScorePrintOptions())
    val adapter = checkNotNull(PrintManager.lastAdapter)
    val layout = PrintDocumentAdapter.LayoutResultCallback()
    adapter.onLayout(null, null, CancellationSignal(), layout, null)
    check(layout.info?.pageCount == 2)
    val temp = Files.createTempFile("pentario-print-test", ".pdf")
    try {
        val output = FileOutputStream(temp.toFile())
        val callback = PrintDocumentAdapter.WriteResultCallback()
        adapter.onWrite(arrayOf(PageRange.ALL_PAGES), ParcelFileDescriptor(output),
            CancellationSignal(), callback)
        repeat(150) {
            if (callback.done || callback.error != null) return@repeat
            Thread.sleep(10)
        }
        check(callback.done) { "Print writer did not finish: ${callback.error}" }
        check(bytes.contentEquals(Files.readAllBytes(temp))) { "The printed PDF was altered" }
    } finally { Files.deleteIfExists(temp) }
    println("PENTARIO print adapter stub smoke: OK (not an Android SDK build)")
}
