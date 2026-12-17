package org.partituras.core

import java.math.BigInteger
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Portable MusicXML 4.0 partwise export, with no Android or network dependency.
 *
 * Exports written pitches (not their transposed concert MIDI values), all score parts,
 * all staves/voices, rests, chords, tied notes and measure-boundary context changes.
 * Preserves supported articulation/dynamic markings and basic 3:2 tuplets;
 * does not invent lyrics or other irregular groups or page layout.
 */
object MusicXmlExporter {
    private const val BASE_DIVISIONS = 960L
    private const val MAX_DIVISIONS = 2_000_000L
    private const val MAX_EVENTS = 200_000

    fun export(score: ScoreDocument): ByteArray = toXml(score).toByteArray(Charsets.UTF_8)

    /** Standard MusicXML compressed container (.mxl), also readable by our importer.
     * Uses fast ZIP compression on Android, with a proper uncompressed mimetype entry.
     */
    fun exportCompressed(score: ScoreDocument): ByteArray {
        val musicXml = export(score)
        require(musicXml.size <= 8 * 1024 * 1024) {
            "El MusicXML excede 8 MB y no puede empaquetarse como MXL compatible"
        }
        val mime = "application/vnd.recordare.musicxml".toByteArray(Charsets.US_ASCII)
        val manifest = ("<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">" +
            "<rootfiles><rootfile full-path=\"score.musicxml\" " +
            "media-type=\"application/vnd.recordare.musicxml+xml\"/>" +
            "</rootfiles></container>").toByteArray(Charsets.UTF_8)
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.setLevel(Deflater.BEST_SPEED) // Keep CPU use low on tablets/phones.
            val crc = CRC32().apply { update(mime) }
            val mimeEntry = ZipEntry("mimetype").apply {
                method = ZipEntry.STORED
                size = mime.size.toLong()
                compressedSize = mime.size.toLong()
                this.crc = crc.value
                time = 0L
            }
            zip.putNextEntry(mimeEntry)
            zip.write(mime)
            zip.closeEntry()
            listOf("META-INF/container.xml" to manifest, "score.musicxml" to musicXml).forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name).apply { time = 0L })
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }

    fun toXml(score: ScoreDocument): String {
        ScoreValidator.requireValid(score)
        require(score.parts.sumOf { p -> p.staves.sumOf { s -> s.measures.sumOf { m -> m.voices.sumOf { it.events.size } } } } <= MAX_EVENTS) {
            "La partitura supera el límite de eventos exportables a MusicXML"
        }
        val divisions = calculateDivisions(score)
        val xml = StringBuilder()
        fun line(level: Int, value: String) {
            repeat(level) { xml.append("  ") }
            xml.append(value).append('\n')
        }
        fun ticks(value: Fraction): Long {
            val result = BigInteger.valueOf(value.numerator).multiply(BigInteger.valueOf(divisions))
            val (whole, remainder) = result.divideAndRemainder(BigInteger.valueOf(value.denominator))
            require(remainder == BigInteger.ZERO) { "Duración no representable exactamente en MusicXML: $value" }
            return whole.longValueExact()
        }
        fun attributes(number: Int, part: ScorePart, initial: Boolean): String {
            val nowMeter = ScoreEditing.meterAt(score, number)
            val nowKey = ScoreEditing.keyAt(score, number)
            val prevMeter = if (number == 1) null else ScoreEditing.meterAt(score, number - 1)
            val prevKey = if (number == 1) null else ScoreEditing.keyAt(score, number - 1)
            val changedMeter = initial || nowMeter != prevMeter
            val changedKey = initial || nowKey != prevKey
            val changedClefs = part.staves.map { staff -> initial ||
                ScoreEditing.clefAt(staff, number) != ScoreEditing.clefAt(staff, number - 1) }
            if (!initial && !changedMeter && !changedKey && changedClefs.none { it }) return ""
            val contents = StringBuilder("<attributes>")
            if (initial) contents.append("<divisions>$divisions</divisions>")
            if (changedKey) contents.append("<key><fifths>${nowKey.fifths}</fifths><mode>${nowKey.mode.name.lowercase()}</mode></key>")
            if (changedMeter) contents.append("<time><beats>${nowMeter.numerator}</beats><beat-type>${nowMeter.denominator}</beat-type></time>")
            if (initial && part.staves.size > 1) contents.append("<staves>${part.staves.size}</staves>")
            part.staves.forEachIndexed { index, staff ->
                if (changedClefs[index]) {
                    val (sign, staffLine) = when (ScoreEditing.clefAt(staff, number)) {
                        Clef.TREBLE -> "G" to 2
                        Clef.BASS -> "F" to 4
                        Clef.ALTO -> "C" to 3
                    }
                    val numberAttr = if (part.staves.size > 1) " number=\"${index + 1}\"" else ""
                    contents.append("<clef$numberAttr><sign>$sign</sign><line>$staffLine</line></clef>")
                }
            }
            if (initial) {
                part.instrument?.transposition?.soundingMinusWritten?.takeIf { it != 0 }?.let {
                    contents.append("<transpose><chromatic>$it</chromatic></transpose>")
                }
            }
            return contents.append("</attributes>").toString()
        }
        fun note(event: ScoreEvent, pitch: NotatedPitch?, chord: Boolean, voice: Int,
                 staffNumber: Int, part: ScorePart, measureNumber: Int): String {
            val out = StringBuilder("<note>")
            if (chord) out.append("<chord/>")
            if (pitch == null) out.append("<rest/>") else {
                val written = pitch.written
                out.append("<pitch><step>${written.pitchClass.step}</step>")
                if (written.pitchClass.alteration != 0) {
                    out.append("<alter>${written.pitchClass.alteration}</alter>")
                }
                out.append("<octave>${written.octave}</octave></pitch>")
            }
            out.append("<duration>${ticks(event.duration)}</duration>")
            if (event is ScoreEvent.Note) {
                if (event.tiedFromPrevious) out.append("<tie type=\"stop\"/>")
                if (event.tiedToNext) out.append("<tie type=\"start\"/>")
            }
            out.append("<voice>$voice</voice>")
            NotationDurations.ofLength(event.duration)?.let { notation ->
                val type = when (notation.base) {
                    Fraction.of(4) -> "whole"
                    Fraction.of(2) -> "half"
                    Fraction.ONE -> "quarter"
                    Fraction.of(1, 2) -> "eighth"
                    Fraction.of(1, 4) -> "16th"
                    Fraction.of(1, 8) -> "32nd"
                    else -> error("Unknown notated duration")
                }
                out.append("<type>$type</type>")
                repeat(notation.dots) { out.append("<dot/>") }
                if (notation.triplet) out.append(
                    "<time-modification><actual-notes>3</actual-notes>" +
                    "<normal-notes>2</normal-notes><normal-type>$type</normal-type></time-modification>")
            }
            if (pitch != null) {
                val accidental = pitch.written.pitchClass.alteration
                if (accidental != KeyAccidentals.alteration(ScoreEditing.keyAt(score, measureNumber),
                        pitch.written.pitchClass.step)) {
                    val name = when (accidental) {
                        -2 -> "flat-flat"
                        -1 -> "flat"
                        0 -> "natural"
                        1 -> "sharp"
                        2 -> "double-sharp"
                        else -> error("Unsupported alteration")
                    }
                    out.append("<accidental>$name</accidental>")
                }
            }
            if (part.staves.size > 1) out.append("<staff>$staffNumber</staff>")
            if (event is ScoreEvent.Note && (event.tiedFromPrevious || event.tiedToNext ||
                    (!chord && event.articulations.isNotEmpty()))) {
                out.append("<notations>")
                if (event.tiedFromPrevious) out.append("<tied type=\"stop\"/>")
                if (event.tiedToNext) out.append("<tied type=\"start\"/>")
                if (!chord && event.articulations.isNotEmpty()) {
                    out.append("<articulations>")
                    event.articulations.sortedBy { it.ordinal }.forEach { articulation ->
                        val tag = when (articulation) {
                            NoteArticulation.STACCATO -> "staccato"
                            NoteArticulation.TENUTO -> "tenuto"
                            NoteArticulation.ACCENT -> "accent"
                        }
                        out.append("<$tag/>")
                    }
                    out.append("</articulations>")
                }
                out.append("</notations>")
            }
            return out.append("</note>").toString()
        }
        line(0, "<?xml version=\"1.0\" encoding=\"utf-8\"?>")
        line(0, "<score-partwise version=\"4.0\">")
        line(1, "<work><work-title>${xmlSafe(score.title)}</work-title></work>")
        line(1, "<movement-title>${xmlSafe(score.title)}</movement-title>")
        score.composer?.takeIf { it.isNotBlank() }?.let {
            line(1, "<identification><creator type=\"composer\">${xmlSafe(it)}</creator></identification>")
        }
        line(1, "<part-list>")
        score.parts.forEachIndexed { idx, part ->
            val partId = "P${idx + 1}"
            line(2, "<score-part id=\"$partId\">")
            line(3, "<part-name>${xmlSafe(part.name)}</part-name>")
            part.instrument?.let { instrument ->
                line(3, "<score-instrument id=\"I${idx + 1}\"><instrument-name>${xmlSafe(instrument.name)}</instrument-name></score-instrument>")
                instrument.gmProgramZeroBased?.let { gm ->
                    val channel = (1..16).filter { it != 10 }.getOrNull(idx)
                    line(3, "<midi-instrument id=\"I${idx + 1}\">" +
                        (channel?.let { "<midi-channel>$it</midi-channel>" } ?: "") +
                        "<midi-program>${gm + 1}</midi-program></midi-instrument>")
                }
            }
            line(2, "</score-part>")
        }
        line(1, "</part-list>")
        val globalMeasureCount = score.parts.maxOf { part -> part.staves.maxOf { it.measures.size } }
        score.parts.forEachIndexed { idx, part ->
            line(1, "<part id=\"P${idx + 1}\">")
            for (measureNumber in 1..globalMeasureCount) {
                val meter = ScoreEditing.meterAt(score, measureNumber)
                val measureLength = ticks(ScoreEditing.measureLength(score, measureNumber))
                val implicit = if (measureNumber == 1 && score.pickupLength != null) "yes" else "no"
                line(2, "<measure implicit=\"$implicit\" number=\"$measureNumber\">")
                val mark = ScoreRepeats.markAt(score.repeats, measureNumber)
                val left = StringBuilder()
                if (mark.endingStart) left.append("<ending number=\"${mark.ending}\" type=\"start\"/>")
                if (mark.repeatStart) left.append("<repeat direction=\"forward\"/>")
                if (left.isNotEmpty()) line(3, "<barline location=\"left\">$left</barline>")
                val attrs = attributes(measureNumber, part, measureNumber == 1)
                if (attrs.isNotEmpty()) line(3, attrs)
                if (idx == 0) {
                    val bpm = score.tempoChanges.filter { it.at.measureNumber <= measureNumber }
                        .maxByOrNull { it.at.measureNumber }?.bpm ?: score.initialTempoBpm
                    val lastBpm = if (measureNumber == 1) null else score.tempoChanges
                        .filter { it.at.measureNumber < measureNumber }
                        .maxByOrNull { it.at.measureNumber }?.bpm ?: score.initialTempoBpm
                    if (lastBpm != bpm) line(3,
                        "<direction placement=\"above\"><direction-type><metronome>" +
                        "<beat-unit>quarter</beat-unit><per-minute>$bpm</per-minute>" +
                        "</metronome></direction-type><sound tempo=\"$bpm\"/></direction>")
                }
                // Each musical layer starts at beat zero. A backup between layers
                // rewinds the measure rather than duplicating timestamps.
                val layers = part.staves.flatMapIndexed { staffIndex, staff ->
                    val voices = staff.measures.getOrNull(measureNumber - 1)?.voices.orEmpty()
                    (if (voices.isEmpty()) listOf(Voice("missing", 1, emptyList())) else voices)
                        .map { voice -> Triple(staffIndex + 1, voice.number, voice.events) }
                }
                layers.forEachIndexed { layerIndex, (staffIndex, voiceNumber, events) ->
                    if (layerIndex > 0) line(3, "<backup><duration>$measureLength</duration></backup>")
                    var cursor = 0L
                    val xmlVoice = (staffIndex - 1) * 2 + voiceNumber
                    events.sortedWith(compareBy<ScoreEvent> { it.at }).forEach { event ->
                        val offset = ticks(event.at)
                        require(offset >= cursor) { "Eventos superpuestos al exportar MusicXML" }
                        val gap = offset - cursor
                        if (gap > 0) line(3, "<forward><duration>$gap</duration></forward>")
                        when (event) {
                            is ScoreEvent.Rest -> line(3, note(event, null, false, xmlVoice, staffIndex, part, measureNumber))
                            is ScoreEvent.Note -> {
                                event.dynamic?.let { mark ->
                                    line(3, "<direction placement=\"below\"><direction-type><dynamics>" +
                                        "<${mark.symbol}/></dynamics></direction-type><voice>$xmlVoice</voice>" +
                                        (if (part.staves.size > 1) "<staff>$staffIndex</staff>" else "") +
                                        "</direction>")
                                }
                                event.pitches.forEachIndexed { pitchIndex, pitch ->
                                line(3, note(event, pitch, pitchIndex > 0, xmlVoice, staffIndex, part, measureNumber))
                                }
                            }
                        }
                        cursor = offset + ticks(event.duration)
                    }
                    if (cursor < measureLength) line(3,
                        "<forward><duration>${measureLength - cursor}</duration></forward>")
                }
                val right = StringBuilder()
                if (mark.endingEnd) right.append("<ending number=\"${mark.ending}\" type=\"stop\"/>")
                if (mark.repeatEnd) right.append("<repeat direction=\"backward\"/>")
                if (right.isNotEmpty()) line(3, "<barline location=\"right\">$right</barline>")
                line(2, "</measure>")
            }
            line(1, "</part>")
        }
        line(0, "</score-partwise>")
        return xml.toString()
    }

    private fun calculateDivisions(score: ScoreDocument): Long {
        var result = BigInteger.valueOf(BASE_DIVISIONS)
        fun accept(duration: Fraction) {
            val d = BigInteger.valueOf(duration.denominator)
            result = result.divide(result.gcd(d)).multiply(d)
            require(result <= BigInteger.valueOf(MAX_DIVISIONS)) {
                "Duración demasiado fraccionaria para MusicXML; exportación cancelada sin pérdida"
            }
        }
        accept(score.initialMeter.quarterNoteLength)
        score.pickupLength?.let(::accept)
        score.meterChanges.forEach { accept(it.meter.quarterNoteLength) }
        score.parts.forEach { part -> part.staves.forEach { staff -> staff.measures.forEach { measure ->
            measure.voices.forEach { voice -> voice.events.forEach { event ->
                accept(event.at)
                accept(event.duration)
            } }
        } } }
        return result.longValueExact()
    }

    private fun xmlSafe(input: String): String = buildString(input.length) {
        input.forEach { c ->
            when (c) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> if (c == '\t' || c == '\n' || c == '\r' ||
                    (c.code >= 32 && c.code != 0xfffe && c.code != 0xffff)) append(c)
            }
        }
    }
}
