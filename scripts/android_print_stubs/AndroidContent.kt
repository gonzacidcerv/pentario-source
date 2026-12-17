package android.content

import android.print.PrintManager

open class Context {
    companion object { const val PRINT_SERVICE = "print" }
    open fun getSystemService(name: String): Any = PrintManager()
}
