package org.partituras.app.pdf

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import org.partituras.core.*
import org.partituras.app.notation.ScoreGlyphs
import java.io.ByteArrayOutputStream
import kotlin.math.abs
import kotlin.math.max

/**
 * Vector-only PDF print renderer. Draws the ScoreDocument, NOT an Android screen capture.
 * PDF pagination is computed separately in core-score, allowing reproducible tests.
 * Does not load fonts, SVGs or any service over the network.
 */
object PdfScoreExporter {
    private const val BLACK = Color.BLACK

    fun export(score: ScoreDocument, options: ScorePrintOptions): ByteArray {
        ScoreValidator.requireValid(score)
        val plan = ScorePrintLayout.plan(score, options)
        require(plan.pageCount <= 250) { "La partitura supera 250 páginas. Exporta menos partes." }
        val pdf = PdfDocument()
        try {
            plan.pages.forEach { sheet ->
                val info = PdfDocument.PageInfo.Builder(plan.widthPt, plan.heightPt, sheet.number).create()
                val page = pdf.startPage(info)
                try {
                    renderPage(page.canvas, score, options, plan, sheet)
                } finally {
                    pdf.finishPage(page)
                }
            }
            return ByteArrayOutputStream().use { out -> pdf.writeTo(out); out.toByteArray() }
        } finally {
            pdf.close()
        }
    }

    private fun renderPage(canvas: Canvas, score: ScoreDocument, options: ScorePrintOptions,
                           plan: ScorePrintPlan, page: ScorePrintPage) {
        canvas.drawColor(Color.WHITE)
        if (page.number == 1) {
            if (options.includeTitle) text(canvas, score.title, plan.widthPt / 2f, 53f,
                21f, bold = true, center = true)
            if (options.includeComposer) {
                score.composer?.takeIf { it.isNotBlank() }?.let { composer ->
                    text(canvas, composer, plan.widthPt - 37f, if (options.includeTitle) 78f else 55f,
                        10.5f, right = true)
                }
            }
        } else {
            text(canvas, score.title, 37f, 32f, 10f)
        }
        // Footer is stable even when systems have widely differing measures.
        text(canvas, "${page.number} / ${plan.pageCount}", plan.widthPt / 2f,
            plan.heightPt - 21f, 8.5f, center = true)
        page.systems.forEach { system -> renderSystem(canvas, score, plan, system) }
    }

    private fun renderSystem(canvas: Canvas, score: ScoreDocument, plan: ScorePrintPlan,
                             system: ScorePrintSystem) {
        val scale = plan.scale
        val space = plan.staffSpace
        system.bars.forEachIndexed { index, bar ->
            // Measure numbers belong above the topmost staff only.
            val mark = ScoreRepeats.markAt(score.repeats, bar.measureNumber)
            text(canvas, bar.measureNumber.toString(), bar.xStart + 4f,
                system.top + (if (mark.ending != null) 5f else 13f) * scale,
                7.5f * scale)
        }
        plan.rows.forEachIndexed { rowIndex, row ->
            val top = system.top + rowIndex * plan.rowHeight + plan.staffTopPadding
            val bottom = top + 4f * space
            val first = system.bars.first().measureNumber
            // Part / staff labels are kept in the left gutter, not inside measures.
            val label = if (row.staffNumber > 1) "${row.partName} (${row.staffNumber})" else row.partName
            text(canvas, label.take(23), plan.left - 7f, top + 2.8f * space,
                8.2f * scale, right = true)
            repeat(5) { line(canvas, plan.left, top + it * space,
                plan.right, top + it * space, 0.6f * scale) }
            system.bars.forEachIndexed { index, bar ->
                val meter = ScoreEditing.meterAt(score, bar.measureNumber)
                val layoutMeter = ScoreEditing.layoutMeterAt(score, bar.measureNumber)
                val key = ScoreEditing.keyAt(score, bar.measureNumber)
                val isFirst = index == 0
                val changedMeter = bar.measureNumber == 1 ||
                    meter != ScoreEditing.meterAt(score, bar.measureNumber - 1)
                val changedKey = bar.measureNumber == 1 ||
                    key != ScoreEditing.keyAt(score, bar.measureNumber - 1)
                val activeClef = ScoreEditing.clefAt(row.staff, bar.measureNumber)
                val changedClef = bar.measureNumber == 1 ||
                    activeClef != ScoreEditing.clefAt(row.staff, bar.measureNumber - 1)
                val reserveClef = plan.rows.any { candidate -> bar.measureNumber > 1 &&
                    ScoreEditing.clefAt(candidate.staff, bar.measureNumber) !=
                    ScoreEditing.clefAt(candidate.staff, bar.measureNumber - 1) }
                val reserve = drawContext(canvas, activeClef, meter, key, bar, top,
                    space, isFirst, changedMeter, changedKey, scale, reserveClef, changedClef)
                // A missing measure in one staff is an intentional blank, not invented music.
                val measure = ScoreSystems.measure(row.staff, bar.measureNumber)
                if (measure != null) {
                    val onsets = plan.rows.flatMap { other ->
                        ScoreSystems.measure(other.staff, bar.measureNumber)?.voices.orEmpty()
                            .flatMap { v -> v.events.map { it.at } }
                    }.distinct()
                    val columns = NotationChordEngraving.accidentalColumnsNeeded(measure, key)
                    // Reserve the leftmost accidental lanes before the first note.
                    val accidentalInset = if (columns == 0) 7f * scale
                        else (27f + (columns - 1) * 22f) * scale
                    val fromX = bar.xStart + reserve + accidentalInset
                    val toX = bar.xEnd - 11f * scale
                    if (toX > fromX) {
                        val lanePlans = plan.rows.mapNotNull { staffRow ->
                            ScoreSystems.measure(staffRow.staff, bar.measureNumber)?.let { barMeasure ->
                                NotationAccidentalEngraving.plan(barMeasure, key)
                            }
                        }
                        val clearance = onsets.associateWith { beat ->
                            val lanes = lanePlans.maxOfOrNull { it.columnsAtOnset[beat] ?: 0 } ?: 0
                            if (lanes == 0) 0f else (25f + lanes * 17f) * scale
                        }
                        val axis = NotationSpacing.positions(onsets, layoutMeter,
                            fromX, toX, 24f * scale, clearance)
                        drawEvents(canvas, measure, activeClef, key, layoutMeter, bar,
                            axis, top, space, scale, fromX)
                    }
                }
                drawRepeatSigns(canvas, ScoreRepeats.markAt(score.repeats, bar.measureNumber),
                    bar, top, bottom, space, scale, drawEnding = rowIndex == 0)
                line(canvas, bar.xEnd, top, bar.xEnd, bottom, 1.05f * scale)
            }
        }
        // System left bracket aligns all selected instruments.
        if (plan.rows.size > 1) {
            val firstY = system.top + plan.staffTopPadding
            val lastY = system.top + (plan.rows.size - 1) * plan.rowHeight +
                plan.staffTopPadding + 4f * space
            line(canvas, plan.left - 2f, firstY, plan.left - 2f, lastY, 1.8f * scale)
        }
    }

    /** Traditional double barlines/dots and volta brackets in vector PDF output. */
    private fun drawRepeatSigns(c: Canvas, mark: RepeatMark, bar: ScorePrintBar,
                                top: Float, bottom: Float, space: Float,
                                scale: Float, drawEnding: Boolean) {
        if (mark.repeatStart) {
            line(c, bar.xStart + 2f * scale, top, bar.xStart + 2f * scale, bottom, 2.5f * scale)
            line(c, bar.xStart + 6f * scale, top, bar.xStart + 6f * scale, bottom, 0.8f * scale)
            circle(c, bar.xStart + 11f * scale, top + 1.5f * space, 1.65f * scale)
            circle(c, bar.xStart + 11f * scale, top + 2.5f * space, 1.65f * scale)
        }
        if (mark.repeatEnd) {
            line(c, bar.xEnd - 1f * scale, top, bar.xEnd - 1f * scale, bottom, 2.5f * scale)
            line(c, bar.xEnd - 5f * scale, top, bar.xEnd - 5f * scale, bottom, 0.8f * scale)
            circle(c, bar.xEnd - 10f * scale, top + 1.5f * space, 1.65f * scale)
            circle(c, bar.xEnd - 10f * scale, top + 2.5f * space, 1.65f * scale)
        }
        if (drawEnding && mark.ending != null) {
            val bracket = top - 13f * scale
            val start = bar.xStart + 1.5f * scale
            val end = bar.xEnd - 1.5f * scale
            line(c, start, bracket, end, bracket, 0.9f * scale)
            if (mark.endingStart) {
                line(c, start, bracket, start, bracket + 6f * scale, 0.9f * scale)
                text(c, "${mark.ending}.", start + 5f * scale, bracket - 2f * scale,
                    7.6f * scale, bold = true)
            }
            if (mark.endingEnd) line(c, end, bracket, end, bracket + 6f * scale, 0.9f * scale)
        }
    }

    private fun drawContext(c: Canvas, clef: Clef, meter: Meter, key: KeySignature,
                            bar: ScorePrintBar, top: Float, space: Float,
                            first: Boolean, changeMeter: Boolean, changeKey: Boolean,
                            scale: Float, reserveClef: Boolean, drawCurrentClef: Boolean): Float {
        val layout = ScorePrintContext.geometry(first, changeKey, changeMeter, key.fifths, scale,
            reserveClef)
        if (drawCurrentClef || first) {
            layout.clefCenter?.let { drawClef(c, clef, bar.xStart + it, top, space) }
        }
        layout.firstAccidentalX?.let {
            drawKeySignature(c, clef, key, bar.xStart + it, top, space, scale,
                layout.accidentalStep)
        }
        layout.meterCenter?.let { center ->
            val x = bar.xStart + center
            text(c, meter.numerator.toString(), x, top + 1.65f * space,
                12.5f * scale, bold = true, center = true)
            text(c, meter.denominator.toString(), x, top + 3.78f * space,
                12.5f * scale, bold = true, center = true)
        }
        return layout.noteStart
    }

    /** Identical vector clefs in editor and PDF, independent of system fonts. */
    private fun drawClef(c: Canvas, clef: Clef, x: Float, top: Float, space: Float) {
        ScoreGlyphs.drawClef(c, clef, x, top, space, BLACK)
    }

    private fun drawKeySignature(c: Canvas, clef: Clef, key: KeySignature,
                                 x: Float, top: Float, space: Float, scale: Float,
                                 stepX: Float) {
        ScorePrintContext.keyGlyphs(clef, key.fifths).forEachIndexed { index, glyph ->
            val pitch = WrittenPitch(SpelledPitchClass(glyph.step), glyph.octave)
            val y = pitchY(pitch, clef, top, space)
            drawAccidental(c, glyph.alteration, x + index * stepX, y, scale)
        }
    }

    private fun drawEvents(c: Canvas, measure: Measure, clef: Clef, key: KeySignature,
                           meter: Meter, bar: ScorePrintBar, axis: Map<Fraction, Float>,
                           top: Float, space: Float, scale: Float,
                           firstNoteX: Float) {
        val polyphonyEvents = measure.voices.flatMap { voice ->
            voice.events.map { voice.number to it }
        }
        val notes = measure.voices.flatMap { voice ->
            voice.events.mapNotNull { event -> (event as? ScoreEvent.Note)?.let { it.id to (voice.number to it) } }
        }.toMap()
        val tips = mutableMapOf<String, Float>()
        val beamGroups = NotationBeams.groups(measure, meter)
        beamGroups.forEach { group ->
            val pitches = group.noteIds.mapNotNull { notes[it]?.second }.flatMap { it.pitches }
            if (pitches.isNotEmpty()) {
                val allYs = pitches.map { pitchY(it.written, clef, top, space) }
                val tip = if (group.voiceNumber == 1) allYs.min() - 23f * scale
                    else allYs.max() + 23f * scale
                group.noteIds.forEach { tips[it] = tip }
            }
        }
        val accidentalPlan = NotationAccidentalEngraving.plan(measure, key)
        val sharedUnisons = NotationChordEngraving.sharedUnisonIds(measure.voices)
        val tieNextWithinBar = measure.voices.flatMap { voice ->
            voice.events.sortedBy { it.at }.zipWithNext().mapNotNull { (left, right) ->
                val a = left as? ScoreEvent.Note
                val b = right as? ScoreEvent.Note
                if (a?.tiedToNext == true && b?.tiedFromPrevious == true &&
                    a.at + a.duration == b.at && a.pitches == b.pitches) a.id to (voice.number to b)
                else null
            }
        }.toMap()
        val tieContinuationIds = tieNextWithinBar.values.map { it.second.id }.toSet()
        measure.voices.flatMap { voice -> voice.events.map { voice.number to it } }
            .sortedWith(compareBy<Pair<Int, ScoreEvent>> { it.second.at }.thenBy { it.first })
            .forEach { (voice, event) ->
                val atX = axis[event.at] ?: return@forEach
                val x = atX + NotationChordEngraving.voiceOffset(voice,
                    event.id in sharedUnisons, 3.5f * scale, 4.5f * scale)
                val notation = NotationDurations.ofLength(event.duration)
                val base = notation?.base ?: event.duration
                if (event is ScoreEvent.Rest) {
                    val y = top + NotationPolyphonyEngraving.restYSpaces(
                        event, voice, polyphonyEvents, clef) * space
                    ScoreGlyphs.drawRest(c, x, y, space, event.duration, BLACK)
                } else if (event is ScoreEvent.Note) {
                    val up = voice == 1
                    val plan = NotationChordEngraving.layout(event.pitches, up)
                    val extremeY = if (up) event.pitches.maxOf {
                        pitchY(it.written, clef, top, space)
                    } else event.pitches.minOf { pitchY(it.written, clef, top, space) }
                    val markY = extremeY + (if (up) 9f else -9f) * scale
                    if (NoteArticulation.STACCATO in event.articulations)
                        circle(c, x, markY, 1.5f * scale)
                    if (NoteArticulation.TENUTO in event.articulations)
                        line(c, x - 4f * scale, markY, x + 4f * scale, markY, 1.3f * scale)
                    val hasNearMark = NoteArticulation.STACCATO in event.articulations ||
                        NoteArticulation.TENUTO in event.articulations
                    val accentY = markY + (if (hasNearMark) (if (up) 11f else -11f) else 0f) * scale
                    if (NoteArticulation.ACCENT in event.articulations)
                        text(c, ">", x - 4f * scale, accentY + 2.5f * scale,
                            10f * scale, bold = true)
                    event.dynamic?.let { mark ->
                        val baseline = top + 4f * space + (if (voice == 1) 23f else 29f) * scale
                        val belowArticulation = if (up && event.articulations.isNotEmpty())
                            (if (NoteArticulation.ACCENT in event.articulations) accentY else markY) +
                                13f * scale else baseline
                        text(c, mark.symbol, x - 4f * scale, maxOf(baseline, belowArticulation),
                            9.5f * scale, bold = true)
                    }
                    val leftmost = plan.minOf { it.headColumn }
                    val rightmost = plan.maxOf { it.headColumn }
                    val dottedYs = mutableSetOf<Int>()
                    val coords = event.pitches.mapIndexed { i, pitch ->
                        val w = pitch.written
                        val diatonic = w.octave * 7 + w.pitchClass.step.ordinal
                        val y = pitchY(w, clef, top, space)
                        val headX = x + plan[i].headColumn * 7f * scale
                        drawLedger(c, headX, y, top, space, scale)
                        accidentalPlan.column(event.id, i)?.let { lane ->
                            drawAccidental(c, w.pitchClass.alteration,
                                x + leftmost * 7f * scale - (17f + lane * 22f + (if (kotlin.math.abs(w.pitchClass.alteration) == 2) 5f else 0f)) * scale, y, scale)
                        }
                        noteHead(c, headX, y, base, scale)
                        if (notation != null && notation.dots > 0) {
                            val onLine = (diatonic - staffBottom(clef)) % 2 == 0
                            val dotY = y - if (onLine) space / 2f else 0f
                            if (dottedYs.add((dotY * 100).toInt())) repeat(notation.dots) { d ->
                                circle(c, x + rightmost * 7f * scale + (9f + d * 5f) * scale,
                                    dotY, 1.1f * scale)
                            }
                        }
                        val tieY = y + NotationPolyphonyEngraving.tieOffsetSpaces(
                            event, i, voice) * space
                        // Start continuations AFTER the clef/key/meter, never at the
                        // left barline where they would cross the key signature.
                        if (event.tiedFromPrevious && event.id !in tieContinuationIds)
                            drawTie(c, firstNoteX - 6f * scale,
                                headX - 5f * scale, tieY, if (up) 1 else -1, scale)
                        if (event.tiedToNext) {
                            val next = tieNextWithinBar[event.id]
                            val nextX = next?.let { (nextVoice, nextNote) ->
                                val heads = NotationChordEngraving.layout(nextNote.pitches, nextVoice == 1)
                                (axis[nextNote.at] ?: bar.xEnd) +
                                    NotationChordEngraving.voiceOffset(nextVoice,
                                        nextNote.id in sharedUnisons, 3.5f * scale, 4.5f * scale) +
                                    heads[i].headColumn * 7f * scale - 5f * scale
                            } ?: (bar.xEnd - 3f * scale)
                            if (nextX > headX + 5f * scale)
                                drawTie(c, headX + 5f * scale,
                                    nextX, tieY, if (up) 1 else -1, scale)
                        }
                        headX to y
                    }
                    if (base < Fraction.of(4) && coords.isNotEmpty()) {
                        val stemX = x + (if (up) 5f else -5f) * scale
                        val startY = if (up) coords.maxOf { it.second } else coords.minOf { it.second }
                        val tip = tips[event.id] ?: if (up) coords.minOf { it.second } - 23f * scale
                            else coords.maxOf { it.second } + 23f * scale
                        line(c, stemX, startY, stemX, tip, 1.1f * scale)
                        if (event.id !in tips) {
                            repeat(NotationBeams.beamLevel(event.duration)) { level ->
                                val flagY = tip + (if (up) 1f else -1f) * level * 4f * scale
                                line(c, stemX, flagY,
                                    stemX + (if (up) 8f else -8f) * scale,
                                    flagY + (if (up) 9f else -9f) * scale, 1.4f * scale)
                            }
                        }
                    }
                }
            }
        beamGroups.forEach { group ->
            val tip = tips[group.noteIds.first()] ?: return@forEach
            val up = group.voiceNumber == 1
            val xs = group.noteIds.mapNotNull { id ->
                val event = notes[id]?.second ?: return@mapNotNull null
                axis[event.at]?.plus(
                    NotationChordEngraving.voiceOffset(group.voiceNumber,
                        event.id in sharedUnisons, 3.5f * scale, 4.5f * scale) +
                        (if (up) 5f else -5f) * scale)
            }
            if (xs.size != group.noteIds.size) return@forEach
            for (i in 0 until xs.lastIndex) line(c, xs[i], tip, xs[i + 1], tip, 3f * scale)
            for (level in 2..3) {
                for (i in xs.indices) {
                    if (group.levels[i] < level) continue
                    val y = tip + (if (up) 1f else -1f) * (level - 1) * 4.5f * scale
                    if (i < xs.lastIndex && group.levels[i + 1] >= level)
                        line(c, xs[i], y, xs[i + 1], y, 2.2f * scale)
                    else if (i == 0 || group.levels[i - 1] < level)
                        line(c, xs[i], y, xs[i] + (if (i < xs.lastIndex) 6f else -6f) * scale,
                            y, 2.2f * scale)
                }
            }
        }
        // A single shared 3 belongs to each contiguous group; a partial group is
        // still marked during entry so a lone third-note duration is unambiguous.
        NotationTuplets.groups(measure).forEach { group ->
            val members = group.eventIds.mapNotNull { id ->
                val event = measure.voices.firstOrNull { it.number == group.voiceNumber }
                    ?.events?.firstOrNull { it.id == id }
                event?.let { axis[it.at] }
            }
            if (members.isEmpty()) return@forEach
            val left = members.min() - 3f * scale
            val right = members.max() + 3f * scale
            val y = if (group.voiceNumber == 1) {
                val beam = group.eventIds.mapNotNull { tips[it] }.minOrNull()
                minOf(top - 15f * scale, (beam ?: top - 15f * scale) - 10f * scale)
            } else {
                val beam = group.eventIds.mapNotNull { tips[it] }.maxOrNull()
                maxOf(top + 4f * space + 39f * scale,
                    (beam ?: top + 4f * space + 39f * scale) + 10f * scale)
            }
            val center = (left + right) / 2f
            if (members.size > 1) {
                line(c, left, y + 3f * scale, center - 5f * scale, y + 3f * scale, 0.65f * scale)
                line(c, center + 5f * scale, y + 3f * scale, right, y + 3f * scale, 0.65f * scale)
            }
            text(c, "3", center, y + 2.3f * scale, 8f * scale, bold = true, center = true)
        }
    }

    /** Sharps, flats and naturals built from paths so PDFs need no music font. */
    /** Same vector shapes and geometry as the Android editor. */
    private fun drawAccidental(c: Canvas, alteration: Int, x: Float, y: Float, scale: Float) {
        ScoreGlyphs.drawAccidental(c, alteration, x, y, scale, BLACK)
    }

    private fun noteHead(c: Canvas, x: Float, y: Float, base: Fraction, scale: Float) {
        val oval = RectF(x - 5.5f * scale, y - 3.1f * scale,
            x + 5.5f * scale, y + 3.1f * scale)
        c.save()
        c.rotate(-18f, x, y)
        c.drawOval(oval, if (base >= Fraction.of(2)) stroke(1.3f * scale) else fill())
        c.restore()
    }

    private fun drawLedger(c: Canvas, x: Float, y: Float, top: Float,
                           space: Float, scale: Float) {
        val bottom = top + 4f * space
        var ledger = top - space
        while (y <= ledger + 0.001f) {
            line(c, x - 8f * scale, ledger, x + 8f * scale, ledger, 0.7f * scale)
            ledger -= space
        }
        ledger = bottom + space
        while (y >= ledger - 0.001f) {
            line(c, x - 8f * scale, ledger, x + 8f * scale, ledger, 0.7f * scale)
            ledger += space
        }
    }

    private fun drawTie(c: Canvas, startX: Float, endX: Float, y: Float,
                        bendDirection: Int, scale: Float) {
        if (endX <= startX + 2f * scale) return
        val tie = Path().apply {
            moveTo(startX, y)
            quadTo((startX + endX) / 2f, y + bendDirection * 7f * scale, endX, y)
        }
        c.drawPath(tie, stroke(0.85f * scale))
    }

    private fun staffBottom(clef: Clef): Int = when (clef) {
        Clef.TREBLE -> 4 * 7 + NoteStep.E.ordinal
        Clef.BASS -> 2 * 7 + NoteStep.G.ordinal
        Clef.ALTO -> 3 * 7 + NoteStep.F.ordinal
    }

    private fun pitchY(pitch: WrittenPitch, clef: Clef, top: Float, space: Float): Float {
        val step = pitch.octave * 7 + pitch.pitchClass.step.ordinal
        return top + 4f * space - (step - staffBottom(clef)) * space / 2f
    }

    private fun fill() = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = BLACK; style = Paint.Style.FILL }
    private fun stroke(width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = BLACK; style = Paint.Style.STROKE; strokeWidth = width
        strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private fun line(c: Canvas, x: Float, y: Float, x2: Float, y2: Float, width: Float) =
        c.drawLine(x, y, x2, y2, stroke(width))
    private fun circle(c: Canvas, x: Float, y: Float, r: Float) = c.drawCircle(x, y, r, fill())
    private fun text(c: Canvas, value: String, x: Float, y: Float, size: Float,
                     bold: Boolean = false, center: Boolean = false, right: Boolean = false) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = BLACK
            textSize = size
            typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            textAlign = when { center -> Paint.Align.CENTER; right -> Paint.Align.RIGHT; else -> Paint.Align.LEFT }
        }
        c.drawText(value, x, y, paint)
    }
}
