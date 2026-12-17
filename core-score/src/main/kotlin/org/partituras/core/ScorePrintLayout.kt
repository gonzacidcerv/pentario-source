package org.partituras.core

/** Physical page dimensions expressed in typographic points (72 points/inch). */
enum class PrintPaper(val portraitWidthPt: Int, val portraitHeightPt: Int) {
    A4(595, 842), LETTER(612, 792)
}
enum class PrintOrientation { PORTRAIT, LANDSCAPE }

/** Print-time settings; they do not change the score or its native JSON schema. */
data class ScorePrintOptions(
    val paper: PrintPaper = PrintPaper.A4,
    val orientation: PrintOrientation = PrintOrientation.PORTRAIT,
    val staffScale: Float = 1f,
    val includeTitle: Boolean = true,
    val includeComposer: Boolean = true,
    val selectedPartIds: Set<String> = emptySet(),
    /** A number here starts on a new sheet, without splitting any musical system. */
    val pageBreakBeforeMeasures: Set<Int> = emptySet()
)

data class ScorePrintBar(val measureNumber: Int, val xStart: Float, val xEnd: Float)
data class ScorePrintSystem(val top: Float, val bars: List<ScorePrintBar>)
data class ScorePrintPage(val number: Int, val systems: List<ScorePrintSystem>)
data class ScorePrintPlan(
    val widthPt: Int, val heightPt: Int,
    val rows: List<NotationStaffRow>, val pages: List<ScorePrintPage>,
    val scale: Float, val left: Float, val right: Float,
    val rowHeight: Float, val systemHeight: Float,
    val staffTopPadding: Float, val staffSpace: Float
) {
    val pageCount: Int get() = pages.size
}

/**
 * Android-free, deterministic pagination shared by UI preview and Android PdfDocument.
 * A system includes every selected staff on the same musical time axis.
 * No notes or measures are changed or dropped while planning a print job.
 */
object ScorePrintLayout {
    private const val MARGIN_PT = 36f
    private const val LABEL_WIDTH_PT = 88f

    fun plan(score: ScoreDocument, options: ScorePrintOptions = ScorePrintOptions()): ScorePrintPlan {
        require(options.staffScale in 0.8f..1.25f) { "El tamaño del pentagrama debe estar entre 80 % y 125 %." }
        val allIds = score.parts.map { it.id }.toSet()
        require(options.selectedPartIds.all { it in allIds }) { "La selección incluye partes que no existen." }
        val included = if (options.selectedPartIds.isEmpty()) allIds else options.selectedPartIds
        val rows = ScoreSystems.staffRows(score).filter { it.partId in included }
        require(rows.isNotEmpty()) { "Selecciona al menos una parte para exportar." }
        val maxMeasure = rows.maxOf { it.staff.measures.lastOrNull()?.number ?: 1 }
        require(options.pageBreakBeforeMeasures.all { it in 2..maxMeasure }) {
            "Los saltos de página deben estar entre los compases 2 y $maxMeasure."
        }
        val portrait = options.orientation == PrintOrientation.PORTRAIT
        val pageWidth = if (portrait) options.paper.portraitWidthPt else options.paper.portraitHeightPt
        val pageHeight = if (portrait) options.paper.portraitHeightPt else options.paper.portraitWidthPt
        val left = MARGIN_PT + LABEL_WIDTH_PT
        val right = pageWidth - MARGIN_PT
        val usableWidth = right - left
        val space = 9f * options.staffScale
        fun bottomStep(clef: Clef): Int = when (clef) {
            Clef.TREBLE -> 4 * 7 + NoteStep.E.ordinal
            Clef.BASS -> 2 * 7 + NoteStep.G.ordinal
            Clef.ALTO -> 3 * 7 + NoteStep.F.ordinal
        }
        val relativeYs = rows.flatMap { row ->
            row.staff.measures.flatMap { measure -> measure.voices.flatMap { voice ->
                voice.events.filterIsInstance<ScoreEvent.Note>().flatMap { note ->
                    note.pitches.map { pitch ->
                        val written = pitch.written
                        val measureClef = ScoreEditing.clefAt(row.staff, measure.number)
                        val delta = written.octave * 7 + written.pitchClass.step.ordinal - bottomStep(measureClef)
                        4f * space - delta * space / 2f
                    }
                }
            } }
        }
        val extraAbove = (-(relativeYs.minOrNull() ?: 0f)).coerceAtLeast(0f)
        val extraBelow = ((relativeYs.maxOrNull() ?: 4f * space) - 4f * space).coerceAtLeast(0f)
        val staffTopPadding = 30f * options.staffScale + extraAbove
        // Reserve room for stacked articulations and written dynamics below a staff.
        // Scores without expression keep their existing pagination/layout unchanged.
        val expressive = rows.any { row -> row.staff.measures.any { measure ->
            measure.voices.any { voice -> voice.events.any { event ->
                event is ScoreEvent.Note && (event.articulations.isNotEmpty() || event.dynamic != null)
            } }
        } }
        val expressionExtraBelow = if (expressive) 12f * options.staffScale else 0f
        val rowHeight = staffTopPadding + 4f * space +
            29f * options.staffScale + extraBelow + expressionExtraBelow
        val systemHeight = rows.size * rowHeight + 20f
        require(systemHeight <= pageHeight - 144f) {
            "Demasiados pentagramas para el tamaño y orientación elegidos. Elige horizontal o reduce el tamaño."
        }
        // A system-starting measure prints a fresh clef, key signature and meter.
        // Account for their exact width BEFORE breaking a line, so a key of six
        // or seven flats cannot overlap the first note in the printed PDF.
        fun barWidth(measureNumber: Int, firstBarInSystem: Boolean): Float {
            val unique = rows.flatMap { row ->
                ScoreSystems.measure(row.staff, measureNumber)?.voices.orEmpty().flatMap { voice ->
                    voice.events.map { it.at }
                }
            }.distinct().size
            val key = ScoreEditing.keyAt(score, measureNumber)
            val changedKey = measureNumber == 1 || key != ScoreEditing.keyAt(score, measureNumber - 1)
            val meter = ScoreEditing.meterAt(score, measureNumber)
            val changedMeter = measureNumber == 1 || meter != ScoreEditing.meterAt(score, measureNumber - 1)
            val changedClef = rows.any { row -> measureNumber > 1 &&
                ScoreEditing.clefAt(row.staff, measureNumber) !=
                ScoreEditing.clefAt(row.staff, measureNumber - 1) }
            val ctx = ScorePrintContext.geometry(firstBarInSystem, changedKey, changedMeter,
                key.fifths, options.staffScale, changedClef)
            val scale = options.staffScale
            require(ctx.noteStart + 20f * scale < usableWidth) {
                "No cabe la clave, la armadura y la cifra de compás en la página seleccionada."
            }
            // The PDF renderer reserves these same accidental lanes on its axis;
            // account for them BEFORE deciding how many bars fit in the system.
            val columns = rows.maxOf { row ->
                ScoreSystems.measure(row.staff, measureNumber)?.let {
                    NotationChordEngraving.accidentalColumnsNeeded(it, key)
                } ?: 0
            }
            val accidentalInset = if (columns == 0) 7f * scale
                else (27f + (columns - 1) * 22f) * scale
            val staffPlans = rows.mapNotNull { row ->
                ScoreSystems.measure(row.staff, measureNumber)?.let { measure ->
                    NotationAccidentalEngraving.plan(measure, key)
                }
            }
            val beats = rows.flatMap { row ->
                ScoreSystems.measure(row.staff, measureNumber)?.voices.orEmpty()
                    .flatMap { v -> v.events.map { it.at } }
            }.distinct().sorted()
            val gaps = beats.drop(1).sumOf { beat ->
                val lanes = staffPlans.maxOfOrNull { it.columnsAtOnset[beat] ?: 0 } ?: 0
                maxOf(24f, if (lanes == 0) 24f else 25f + lanes * 17f).toDouble()
            }.toFloat() * scale
            val minWidth = ctx.noteStart + 36f * scale + accidentalInset + gaps
            return maxOf(105f * scale, minWidth).coerceAtMost(usableWidth)
        }
        data class Line(val measures: List<Int>, val widths: List<Float>, val newPage: Boolean)
        val lines = mutableListOf<Line>()
        var pendingNumbers = mutableListOf<Int>()
        var pendingWidths = mutableListOf<Float>()
        var pendingNewPage = false
        fun flush() {
            if (pendingNumbers.isNotEmpty()) lines += Line(pendingNumbers.toList(), pendingWidths.toList(), pendingNewPage)
            pendingNumbers = mutableListOf()
            pendingWidths = mutableListOf()
            pendingNewPage = false
        }
        for (number in 1..maxMeasure) {
            if (number in options.pageBreakBeforeMeasures) {
                flush()
                pendingNewPage = true
            }
            var width = barWidth(number, pendingNumbers.isEmpty())
            if (pendingNumbers.isNotEmpty() && pendingWidths.sum() + width > usableWidth + 0.01f) {
                flush()
                // The new system starts with a clef and repeated key/meter.
                width = barWidth(number, true)
            }
            pendingNumbers += number
            pendingWidths += width
        }
        flush()
        val pages = mutableListOf<ScorePrintPage>()
        var currentSystems = mutableListOf<ScorePrintSystem>()
        var y = firstPageTop(options)
        fun finishPage() {
            if (currentSystems.isNotEmpty()) {
                pages += ScorePrintPage(pages.size + 1, currentSystems.toList())
                currentSystems = mutableListOf()
                y = 55f
            }
        }
        for (line in lines) {
            if (line.newPage) finishPage()
            if (y + systemHeight > pageHeight - 46f) finishPage()
            require(y + systemHeight <= pageHeight - 46f) { "El sistema musical no cabe en una página." }
            val stretch = usableWidth / line.widths.sum()
            var x = left
            val bars = line.measures.mapIndexed { index, number ->
                val end = if (index == line.measures.lastIndex) right else x + line.widths[index] * stretch
                val bar = ScorePrintBar(number, x, end)
                x = end
                bar
            }
            currentSystems += ScorePrintSystem(y, bars)
            y += systemHeight + 8f
        }
        finishPage()
        return ScorePrintPlan(pageWidth, pageHeight, rows, pages, options.staffScale,
            left, right, rowHeight, systemHeight, staffTopPadding, space)
    }

    private fun firstPageTop(options: ScorePrintOptions): Float =
        if (options.includeTitle || options.includeComposer) 100f else 55f
}
