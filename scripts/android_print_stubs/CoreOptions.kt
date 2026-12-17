package org.partituras.core

enum class PrintPaper { A4, LETTER }
enum class PrintOrientation { PORTRAIT, LANDSCAPE }
data class ScorePrintOptions(val paper: PrintPaper = PrintPaper.A4,
    val orientation: PrintOrientation = PrintOrientation.PORTRAIT)
