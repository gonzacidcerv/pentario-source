package org.pentario.local

import org.partituras.app.pdf.PdfScoreExporter
import org.partituras.core.*
import java.io.File

fun main(args: Array<String>) {
    val note = listOf(
        WrittenPitch(SpelledPitchClass(NoteStep.G, 1), 5),
        WrittenPitch(SpelledPitchClass(NoteStep.F, 1), 5),
        WrittenPitch(SpelledPitchClass(NoteStep.E, 0), 5),
        WrittenPitch(SpelledPitchClass(NoteStep.D, 1), 5),
    )
    var score = ScoreFactory.empty(title = "Ensayo de impresión", key = KeySignature(-1, Mode.MAJOR),
        meter = Meter(5, 4), nowMs = 1L)
    note.forEachIndexed { index, p ->
        score = AppendToVoice(1, listOf(p), Fraction.ONE, (index + 2).toLong()).apply(score)
    }
    val out = PdfScoreExporter.export(score, ScorePrintOptions())
    val svg = String(out)
    require(out.size > 200 && svg.contains("<svg"))
    require(svg.contains("scale(") && svg.contains("<path") && svg.contains(" Z")) {
        "The PDF stub did not render the shared filled G clef vector."
    }
    require(!svg.contains(">Sol</text>")) { "Do not regress to a textual clef." }
    if (args.isNotEmpty()) File(args.first()).writeBytes(out)
    // Stress fixture: consecutive seconds, four simultaneous accidentals,
    // and a unison in two different voices. The result is a secondary SVG.
    val alteredChord = listOf(NoteStep.C, NoteStep.D, NoteStep.E, NoteStep.F).map { step ->
        WrittenPitch(SpelledPitchClass(step, 1), 5)
    }
    var polyphony = ScoreFactory.empty(title = "Acordes con dos voces",
        meter = Meter(5, 4), key = KeySignature(-1, Mode.MAJOR), nowMs = 1L)
    polyphony = AppendToVoice(1, alteredChord, Fraction.ONE, 2L).apply(polyphony)
    polyphony = AppendToVoice(1, listOf(WrittenPitch(SpelledPitchClass(NoteStep.G), 5)),
        Fraction.ONE, 3L).apply(polyphony)
    polyphony = AppendToVoice(2, listOf(alteredChord.first()), Fraction.ONE, 4L).apply(polyphony)
    val detailed = String(PdfScoreExporter.export(polyphony, ScorePrintOptions()))
    require(detailed.contains("<svg") && detailed.count { it == '<' } > 30)
    if (args.isNotEmpty()) {
        val file = File(args.first())
        File(file.parentFile, file.nameWithoutExtension + "-acordes.svg").writeText(detailed)
    }
    // Third fixture: a tied note crossing from 5/4 into the next measure,
    // with an opposing voice whose first attack was erased into a rest.
    // Exercises the same vector rest and tie paths used in the editor.
    var rests = ScoreFactory.empty(title = "Dos voces, silencios y ligaduras",
        meter = Meter(5, 4), nowMs = 1L)
    val e5 = WrittenPitch(SpelledPitchClass(NoteStep.E), 5)
    val b4 = WrittenPitch(SpelledPitchClass(NoteStep.B), 4)
    rests = AppendToVoice(1, listOf(e5), Fraction.of(6), 2L).apply(rests)
    rests = AppendToVoice(2, listOf(e5), Fraction.ONE, 3L).apply(rests)
    val toErase = rests.parts.first().staves.first().measures.first().voices
        .first { it.number == 2 }.events.first().id
    rests = EraseMusic(toErase, 4L).apply(rests)
    rests = AppendToVoice(2, listOf(b4), Fraction.of(1, 2), 5L).apply(rests)
    val restSvg = String(PdfScoreExporter.export(rests, ScorePrintOptions()))
    require(restSvg.contains("<path") && restSvg.contains("<rect"))
    if (args.isNotEmpty()) {
        val file = File(args.first())
        File(file.parentFile, file.nameWithoutExtension + "-silencios-ligaduras.svg")
            .writeText(restSvg)
    }
    if (args.isNotEmpty()) bassAndAltoClefFixtures(args.first())
    var repeatScore = ScoreFactory.empty(title = "Repetición con dos casillas",
        meter = Meter(1, 4), nowMs = 1L)
    repeat(4) { i ->
        repeatScore = AppendToVoice(1, listOf(WrittenPitch(SpelledPitchClass(NoteStep.C), 4)),
            Fraction.ONE, (i + 2).toLong()).apply(repeatScore)
    }
    repeatScore = repeatScore.copy(repeats = listOf(RepeatSection(1, 3, 3, 4)))
    repeatScore = ChangeStaffClefAt(repeatScore.parts.first().staves.first().id,
        3, Clef.BASS, 10L).apply(repeatScore)
    repeatScore = ChangeMeterAt(3, Meter(2, 4), 11L).apply(repeatScore)
    val repeatsSvg = String(PdfScoreExporter.export(repeatScore, ScorePrintOptions()))
    require(repeatsSvg.contains("1.") && repeatsSvg.contains("2.")) {
        "Volta labels missing from actual PDF drawing path"
    }
    if (args.isNotEmpty()) {
        val file = File(args.first())
        File(file.parentFile, file.nameWithoutExtension + "-repeticiones.svg").writeText(repeatsSvg)
    }
    // v0.25: the actual vector renderer must draw an accent and mf marking.
    var expressive = ScoreFactory.empty(title = "Expresión musical", nowMs = 1L)
    expressive = AppendToVoice(1, listOf(e5), Fraction.ONE, 2L).apply(expressive)
    val expressiveId = expressive.parts.first().staves.first().measures.first().voices.first()
        .events.first().id
    expressive = ChangeNoteExpression(expressiveId,
        setOf(NoteArticulation.ACCENT, NoteArticulation.STACCATO), DynamicMark.MF, 3L)
        .apply(expressive)
    val expressionSvg = String(PdfScoreExporter.export(expressive, ScorePrintOptions()))
    require(expressionSvg.contains(">mf</text>") && expressionSvg.contains(">></text>")) {
        "The PDF vector renderer omitted written dynamic or accent"
    }
    if (args.isNotEmpty()) {
        val file = File(args.first())
        File(file.parentFile, file.nameWithoutExtension + "-expresion.svg")
            .writeText(expressionSvg)
    }
    // v0.26: a dotted half tied to a half INSIDE one 5/4 bar.
    var sameBarTie = ScoreFactory.empty("Ligadura 5/4", meter = Meter(5, 4), nowMs = 1L)
    val cSharp = WrittenPitch(SpelledPitchClass(NoteStep.C, 1), 5)
    sameBarTie = AppendToVoice(1, listOf(cSharp), Fraction.of(3), 2L).apply(sameBarTie)
    sameBarTie = AppendToVoice(1, listOf(cSharp), Fraction.of(2), 3L).apply(sameBarTie)
    val firstId = sameBarTie.parts.first().staves.first().measures.first().voices.first()
        .events.first().id
    sameBarTie = ToggleTieWithNext(firstId, 4L).apply(sameBarTie)
    val tieSvg = String(PdfScoreExporter.export(sameBarTie, ScorePrintOptions()))
    require(tieSvg.count { it == '<' } > 24) { "Intra-measure tie missing from SVG render" }
    if (args.isNotEmpty()) {
        val file = File(args.first())
        File(file.parentFile, file.nameWithoutExtension + "-ligadura-5-4.svg")
            .writeText(tieSvg)
    }
    // v0.27: three real 3:2 eighth notes share one bracket and a number 3.
    var triplet = ScoreFactory.empty("Tresillo 3:2", meter = Meter(5, 4), nowMs = 1L)
    repeat(3) { i -> triplet = AppendToVoice(1, listOf(e5), Fraction.of(1, 3),
        (2 + i).toLong()).apply(triplet) }
    val tripletSvg = String(PdfScoreExporter.export(triplet, ScorePrintOptions()))
    require(tripletSvg.contains(">3</text>")) { "Missing 3:2 triplet grouping in vector PDF" }
    if (args.isNotEmpty()) {
        val file = File(args.first())
        File(file.parentFile, file.nameWithoutExtension + "-tresillos.svg")
            .writeText(tripletSvg)
    }
    println("Offline vector renderer SVG smoke: OK (${out.size} + ${detailed.length} + ${restSvg.length} + ${repeatsSvg.length} + ${expressionSvg.length} + ${tieSvg.length} + ${tripletSvg.length} bytes). Includes 3:2 tuplets, within-bar tie, expression, repeats, and vector accidentals. Not an APK test.")
}

// Two additional fixtures for the 0.19.0 vector-clef regression are generated
// from the *same* PDF codepath as the G-clef test. Kept in a separate function
// so the original smoke test remains unchanged and readable.
fun bassAndAltoClefFixtures(outputFile: String) {
    for (clef in listOf(Clef.BASS, Clef.ALTO)) {
        val score = ScoreFactory.empty(title = "Clave musical ${clef.label}",
            clef = clef, nowMs = 1L)
        val svg = String(PdfScoreExporter.export(score, ScorePrintOptions()))
        require(svg.contains("<path") && !svg.contains(">${clef.label}</text>")) {
            "Vector $clef not drawn in PDF"
        }
        val suffix = if (clef == Clef.BASS) "fa" else "do"
        val base = File(outputFile)
        File(base.parentFile, base.nameWithoutExtension + "-clave-$suffix.svg").writeText(svg)
    }
}
