package android.print

import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor

class PageRange { companion object { val ALL_PAGES = PageRange() } }
class PrintDocumentInfo(val pageCount: Int) {
    companion object { const val CONTENT_TYPE_DOCUMENT = 0 }
    class Builder(private val name: String) {
        private var count: Int = 0
        fun setContentType(type: Int) = this
        fun setPageCount(value: Int): Builder { count = value; return this }
        fun build() = PrintDocumentInfo(count)
    }
}
class PrintAttributes {
    class MediaSize {
        companion object { val ISO_A4 = MediaSize(); val NA_LETTER = MediaSize() }
        fun asLandscape() = this
        fun asPortrait() = this
    }
    class Margins { companion object { val NO_MARGINS = Margins() } }
    class Builder {
        fun setMediaSize(value: MediaSize) = this
        fun setMinMargins(value: Margins) = this
        fun build() = PrintAttributes()
    }
}
abstract class PrintDocumentAdapter {
    open class LayoutResultCallback {
        var info: PrintDocumentInfo? = null
        open fun onLayoutCancelled() {}
        open fun onLayoutFinished(newInfo: PrintDocumentInfo, changed: Boolean) { info = newInfo }
    }
    open class WriteResultCallback {
        var done: Boolean = false
        var error: String? = null
        open fun onWriteCancelled() { error = "cancelled" }
        open fun onWriteFinished(pages: Array<PageRange>) { done = true }
        open fun onWriteFailed(reason: CharSequence) { error = reason.toString() }
    }
    abstract fun onLayout(oldAttributes: PrintAttributes?, newAttributes: PrintAttributes?,
        cancellationSignal: CancellationSignal, callback: LayoutResultCallback, extras: Bundle?)
    abstract fun onWrite(pages: Array<out PageRange>, destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal, callback: WriteResultCallback)
}
class PrintManager {
    companion object { var lastAdapter: PrintDocumentAdapter? = null }
    fun print(name: String, adapter: PrintDocumentAdapter, attributes: PrintAttributes) {
        lastAdapter = adapter
    }
}
