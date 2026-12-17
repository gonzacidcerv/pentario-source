package org.partituras.app.pdf

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import org.partituras.core.PrintOrientation
import org.partituras.core.PrintPaper
import org.partituras.core.ScorePrintOptions
import java.io.FileOutputStream
import kotlin.concurrent.thread

/**
 * Opens Android's system print preview using the same vector PDF as "Guardar PDF".
 * The adapter writes a complete PDF; the print spooler handles requested page ranges.
 * No runtime permissions, Internet, third-party viewer or stored temporary document.
 */
object PdfAndroidPrinter {
    fun print(context: Context, title: String, bytes: ByteArray, pageCount: Int,
              options: ScorePrintOptions) {
        require(bytes.isNotEmpty() && pageCount > 0) { "No existe un PDF válido para imprimir." }
        val manager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: error("La impresión no está disponible en este dispositivo.")
        val safeName = title.ifBlank { "Partitura" }.take(65).replace(Regex("""[\\/:*?"<>|]"""), "_")
        val paper = when (options.paper) {
            PrintPaper.A4 -> PrintAttributes.MediaSize.ISO_A4
            PrintPaper.LETTER -> PrintAttributes.MediaSize.NA_LETTER
        }
        val mediaSize = if (options.orientation == PrintOrientation.LANDSCAPE)
            paper.asLandscape() else paper.asPortrait()
        val attributes = PrintAttributes.Builder()
            .setMediaSize(mediaSize)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .build()
        manager.print("PENTARIO - $safeName", object : PrintDocumentAdapter() {
            override fun onLayout(oldAttributes: PrintAttributes?, newAttributes: PrintAttributes?,
                                  cancellationSignal: CancellationSignal, callback: LayoutResultCallback,
                                  extras: Bundle?) {
                if (cancellationSignal.isCanceled) {
                    callback.onLayoutCancelled()
                    return
                }
                callback.onLayoutFinished(
                    PrintDocumentInfo.Builder("$safeName.pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(pageCount).build(), oldAttributes != newAttributes)
            }

            override fun onWrite(pages: Array<out PageRange>, destination: ParcelFileDescriptor,
                                 cancellationSignal: CancellationSignal, callback: WriteResultCallback) {
                if (cancellationSignal.isCanceled) {
                    destination.close()
                    callback.onWriteCancelled()
                    return
                }
                // Android calls onWrite on the UI thread. File I/O is done on a worker.
                thread(name = "pentario-pdf-print", isDaemon = true) {
                    var failure: String? = null
                    try {
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            output.write(bytes)
                            output.flush()
                        }
                    } catch (error: Exception) {
                        failure = error.message ?: "No se pudo escribir el PDF"
                    } finally {
                        // The print framework expects the descriptor to be closed before callback.
                        runCatching { destination.close() }
                    }
                    when {
                        cancellationSignal.isCanceled -> callback.onWriteCancelled()
                        failure != null -> callback.onWriteFailed(failure)
                        else -> callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    }
                }
            }
        }, attributes)
    }
}
