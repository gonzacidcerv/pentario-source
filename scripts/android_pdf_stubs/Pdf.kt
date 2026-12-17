package android.graphics.pdf

import android.graphics.Canvas
import java.io.OutputStream

class PdfDocument {
    class PageInfo(val width: Int, val height: Int, val pageNumber: Int) {
        class Builder(val width: Int, val height: Int, val pageNumber: Int) {
            fun create() = PageInfo(width, height, pageNumber)
        }
    }
    class Page(val info: PageInfo) { val canvas = Canvas() }
    private val pages = mutableListOf<Page>()
    fun startPage(info: PageInfo): Page = Page(info).also { pages += it }
    fun finishPage(page: Page) = Unit
    fun writeTo(out: OutputStream) {
        // For offline geometry review ONLY, the fake PdfDocument writes an SVG
        // instead of PDF; the actual Android app still writes a real PDF.
        require(pages.isNotEmpty())
        out.write(pages.first().canvas.asSvg(pages.first().info.width, pages.first().info.height).toByteArray())
    }
    fun close() = Unit
}
