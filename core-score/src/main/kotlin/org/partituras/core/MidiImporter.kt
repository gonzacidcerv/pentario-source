package org.partituras.core

import java.util.ArrayDeque
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Conservative Standard MIDI File (SMF) 0/1 importer. No Android classes or network dependency.
 * MIDI stores sounding pitches and times, not notation; spelling/voices are inferred and reported.
 * An unsupported rhythmic texture fails atomically instead of silently deleting notes.
 */
enum class MidiQuantization(val divisionsPerQuarter: Int?) {
    AUTO(null), QUARTER(1), EIGHTH(2), TRIPLET_EIGHTH(3),
    SIXTEENTH(4), MIXED_TRIPLET(6), THIRTY_SECOND(8), MIXED_FINE_TRIPLET(12)
}

data class MidiPreview(
    val format: Int,
    val ticksPerQuarter: Int,
    val trackCount: Int,
    val partCount: Int,
    val noteCount: Int,
    val initialMeter: Meter,
    val initialKey: KeySignature,
    val initialBpm: Int,
    val recommendedTitle: String,
    val warnings: List<String>
)

data class MidiImportResult(
    val score: ScoreDocument,
    val appliedQuantization: MidiQuantization,
    val warnings: List<String>
)

object MidiImporter {
    const val MAX_FILE_BYTES = 10 * 1024 * 1024
    private const val MAX_TRACKS = 128
    private const val MAX_NOTES = 40_000
    private const val MAX_MEASURES = 512
    private const val MAX_TICK = 500_000_000L

    private data class NoteSpan(val track: Int, val channel: Int, val midi: Int, val start: Long, val end: Long)
    private data class MidiOn(val tick: Long)
    private data class Timed<T>(val tick: Long, val track: Int, val order: Int, val value: T)
    private data class Program(val tick: Long, val channel: Int, val number: Int)
    private data class TrackData(
        val index: Int, val name: String, val notes: List<NoteSpan>, val programs: List<Program>,
        val tempos: List<Timed<Int>>, val meters: List<Timed<Meter>>,
        val keys: List<Timed<KeySignature>>, val endTick: Long,
        val usesControllers: Boolean, val usesBend: Boolean, val usesSysEx: Boolean
    )
    private data class Parsed(val format: Int, val ppq: Int, val tracks: List<TrackData>) {
        val notes: List<NoteSpan> get() = tracks.flatMap { it.notes }
        val tempos: List<Timed<Int>> get() = tracks.flatMap { it.tempos }.sortedWith(timedOrder())
        val meters: List<Timed<Meter>> get() = tracks.flatMap { it.meters }.sortedWith(timedOrder())
        val keys: List<Timed<KeySignature>> get() = tracks.flatMap { it.keys }.sortedWith(timedOrder())
    }
    private data class PartSource(val label: String, val channel: Int, val notes: List<NoteSpan>, val program: Int?)
    private data class QNote(val midi: Int, val start: Fraction, val end: Fraction)
    private data class ChordSpan(val id: Int, val pitches: List<Int>, val start: Fraction, val end: Fraction)
    private data class Bar(val number: Int, val start: Fraction, val end: Fraction, val meter: Meter)

    /** Read-only preview. No score, database, or file is created. */
    fun preview(bytes: ByteArray, fileName: String = "MIDI importado"): MidiPreview {
        val parsed = parse(bytes)
        val sources = sources(parsed)
        require(sources.isNotEmpty()) { "Este MIDI no contiene notas." }
        val warnings = basicWarnings(parsed, sources)
        return MidiPreview(
            parsed.format, parsed.ppq, parsed.tracks.size, sources.size, parsed.notes.size,
            initial(parsed.meters, Meter(4, 4)),
            initial(parsed.keys, KeySignature(0, Mode.MAJOR)),
            initial(parsed.tempos, 120),
            fileName.substringBeforeLast('.', fileName).trim().take(100).ifBlank { "MIDI importado" },
            warnings
        )
    }

    /** All conversion and validation happens before caller saves the returned document. */
    fun import(
        bytes: ByteArray,
        title: String = "MIDI importado",
        quantization: MidiQuantization = MidiQuantization.AUTO,
        nowMs: Long = System.currentTimeMillis(),
        idFactory: () -> String = { UUID.randomUUID().toString() }
    ): MidiImportResult {
        val parsed = parse(bytes)
        val sources = sources(parsed)
        require(sources.isNotEmpty()) { "Este MIDI no contiene notas." }
        val warnings = basicWarnings(parsed, sources).toMutableList()
        val applied = if (quantization == MidiQuantization.AUTO) autoQuantization(parsed) else quantization
        val subdivision = requireNotNull(applied.divisionsPerQuarter)

        var adjusted = 0
        var extended = 0
        fun quantize(tick: Long): Fraction {
            val scaled = Math.multiplyExact(tick, subdivision.toLong())
            val units = (scaled + parsed.ppq / 2L) / parsed.ppq
            val value = Fraction.of(units, subdivision.toLong())
            if (scaled % parsed.ppq != 0L) adjusted++
            return value
        }
        val notesByPart: List<List<QNote>> = sources.map { source ->
            source.notes.map { note ->
                val start = quantize(note.start)
                val proposedEnd = quantize(note.end)
                val end = if (proposedEnd <= start) {
                    extended++
                    start + Fraction.of(1, subdivision.toLong())
                } else proposedEnd
                QNote(note.midi, start, end)
            }
        }
        if (adjusted > 0) warnings += "La cuantización a ${applied.spanishName()} ajustó $adjusted posiciones de notas (inicios/finales)."
        if (extended > 0) warnings += "$extended nota(s) muy cortas se ampliaron a una celda de la cuadrícula."
        val maxEnd = notesByPart.flatten().maxOf { it.end }
        val bars = createBars(parsed, maxEnd)
        val keys = contextChanges(parsed.keys, parsed.ppq, bars, "tonalidad", warnings)
            .map { KeyChange(it.at, it.value) }
        val tempos = contextChanges(parsed.tempos, parsed.ppq, bars, "tempo", warnings)
            .map { TempoChange(it.at, it.value) }
        val meters = meterChanges(parsed.meters, parsed.ppq, bars)
        val initialKey = initial(parsed.keys, KeySignature(0, Mode.MAJOR))
        val initialMeter = initial(parsed.meters, Meter(4, 4))
        val initialBpm = initial(parsed.tempos, 120)

        val parts = sources.mapIndexed { index, source ->
            val chords = chordGroups(notesByPart[index])
            val lanes = distributeVoices(chords, source.label)
            val maxVoice = lanes.values.maxOrNull() ?: 1
            val staffMeasures = bars.map { bar ->
                val localVoices = (1..maxVoice).map { voiceNumber ->
                    val segments = chords.filter { chord ->
                        lanes.getValue(chord) == voiceNumber && chord.start < bar.end && chord.end > bar.start
                    }.sortedBy { it.start }
                    val events = mutableListOf<ScoreEvent>()
                    var at = Fraction.ZERO
                    segments.forEach { chord ->
                        val begin = maxOf(chord.start, bar.start) - bar.start
                        val end = minOf(chord.end, bar.end) - bar.start
                        require(begin >= at) { "Solapamiento tras distribuir voces en ${source.label}" }
                        // A MIDI silence may be longer than a single printable rest.
                        if (begin > at) {
                            RhythmicDecomposition.split(begin - at).forEach { duration ->
                                events += ScoreEvent.Rest(idFactory(), at, duration)
                                at += duration
                            }
                        }
                        val key = keys.lastOrNull { it.at.measureNumber <= bar.number }?.key ?: initialKey
                        val pitches = chord.pitches.map { midi ->
                            NotatedPitch(spellPitch(midi, key), ConcertPitch(midi))
                        }
                        val pieces = RhythmicDecomposition.split(end - begin)
                        var position = begin
                        pieces.forEachIndexed { index, duration ->
                            events += ScoreEvent.Note(
                                idFactory(), position, duration, pitches,
                                tiedFromPrevious = index > 0 || chord.start < bar.start,
                                tiedToNext = index < pieces.lastIndex || chord.end > bar.end
                            )
                            position += duration
                        }
                        at = end
                    }
                    // A rest on an otherwise empty second voice would clutter the stave.
                    if (events.isNotEmpty() && at < bar.end - bar.start) {
                        RhythmicDecomposition.split(bar.end - bar.start - at).forEach { duration ->
                            events += ScoreEvent.Rest(idFactory(), at, duration)
                            at += duration
                        }
                    }
                    Voice(idFactory(), voiceNumber, events)
                }
                Measure(idFactory(), bar.number, localVoices)
            }
            val partName = source.label.take(90).ifBlank { "Parte ${index + 1}" }
            val instrument = source.program?.let { InstrumentAssignment(partName, it) }
            ScorePart(idFactory(), partName, instrument, listOf(
                Staff(idFactory(), if (source.notes.count { it.midi < 60 } > source.notes.size * 3 / 4) Clef.BASS
                    else Clef.TREBLE, staffMeasures)
            ))
        }
        if (parts.size > 1) warnings += "La edición táctil actual muestra solo la primera parte; las demás se conservan, suenan y se exportan."
        val score = ScoreDocument(
            id = idFactory(),
            title = title.trim().take(120).ifBlank { "MIDI importado" },
            createdAtEpochMs = nowMs,
            modifiedAtEpochMs = nowMs,
            initialMeter = initialMeter,
            initialKey = initialKey,
            initialTempoBpm = initialBpm,
            parts = parts,
            meterChanges = meters,
            keyChanges = keys,
            tempoChanges = tempos
        )
        ScoreValidator.requireValid(score)
        return MidiImportResult(score, applied, warnings.distinct())
    }

    private fun basicWarnings(parsed: Parsed, sources: List<PartSource>): List<String> = buildList {
        if (parsed.meters.none { it.tick == 0L }) add("Compás no indicado en MIDI: se supone 4/4.")
        if (parsed.keys.none { it.tick == 0L }) add("Tonalidad no indicada en MIDI: se supone Do mayor.")
        if (parsed.tempos.none { it.tick == 0L }) add("Tempo no indicado en MIDI: se supone 120 BPM.")
        if (sources.size > 1) add("La edición táctil actual muestra solo la primera parte; las demás se conservan, suenan y se exportan.")
        if (sources.any { it.channel == 9 }) add("El canal 10 de percusión se importa como alturas; no se reconstruye un pentagrama de batería.")
        if (parsed.tracks.any { it.usesControllers || it.usesBend }) add("Pedales, controladores y pitch bend no se reconstruyen en la partitura.")
        if (parsed.tracks.any { it.usesSysEx }) add("Los mensajes System Exclusive se omiten.")
        if (parsed.tracks.any { track -> track.programs.groupBy { it.channel }.values.any { it.map { p -> p.number }.distinct().size > 1 } })
            add("Cambios de instrumento durante una pista: se usa un solo programa por parte.")
        add("MIDI no guarda grafía enarmónica, digitación ni voces musicales: PENTARIO las infiere.")
        add("Máximo dos voces por parte en esta versión; los pasajes que excedan ese límite se rechazan sin perder el archivo original.")
    }

    private fun MidiQuantization.spanishName(): String = when (this) {
        MidiQuantization.AUTO -> "automática"
        MidiQuantization.QUARTER -> "negra"
        MidiQuantization.EIGHTH -> "corchea"
        MidiQuantization.TRIPLET_EIGHTH -> "tresillo de corcheas"
        MidiQuantization.SIXTEENTH -> "semicorchea"
        MidiQuantization.MIXED_TRIPLET -> "corchea y tresillo fino"
        MidiQuantization.THIRTY_SECOND -> "fusa"
        MidiQuantization.MIXED_FINE_TRIPLET -> "semicorchea y tresillo"
    }

    private fun autoQuantization(parsed: Parsed): MidiQuantization {
        val ticks = parsed.notes.flatMap { listOf(it.start, it.end) }
        for (q in listOf(MidiQuantization.QUARTER, MidiQuantization.EIGHTH,
            MidiQuantization.TRIPLET_EIGHTH, MidiQuantization.SIXTEENTH,
            MidiQuantization.MIXED_TRIPLET, MidiQuantization.THIRTY_SECOND,
            MidiQuantization.MIXED_FINE_TRIPLET)) {
            val divisions = requireNotNull(q.divisionsPerQuarter)
            // Within ~1/80 quarter note (~12 ticks at 960 PPQ) is acceptable humanization.
            if (ticks.all { tick ->
                val scaled = tick * divisions
                val remainder = scaled % parsed.ppq
                minOf(remainder, parsed.ppq - remainder) <= parsed.ppq / 80
            }) return q
        }
        // For imperfectly played MIDI, do not introduce triplets merely because
        // the 12-cell grid happens to fall closer than a binary note. Use it only
        // when the cumulative onset/end error is substantially smaller.
        fun error(q: MidiQuantization): Double {
            val divisions = requireNotNull(q.divisionsPerQuarter)
            return ticks.sumOf { tick ->
                val remainder = (tick * divisions) % parsed.ppq
                minOf(remainder, parsed.ppq - remainder).toDouble() / divisions
            }
        }
        val binaryError = error(MidiQuantization.THIRTY_SECOND)
        val mixedError = error(MidiQuantization.MIXED_FINE_TRIPLET)
        return if (mixedError < binaryError * 0.6 - 0.001)
            MidiQuantization.MIXED_FINE_TRIPLET else MidiQuantization.THIRTY_SECOND
    }

    private fun sources(parsed: Parsed): List<PartSource> {
        val result = mutableListOf<PartSource>()
        parsed.tracks.forEach { track ->
            track.notes.groupBy { it.channel }.toSortedMap().forEach { (channel, notes) ->
                val labelBase = track.name.trim().ifBlank { if (parsed.format == 0) "Canal ${channel + 1}" else "Pista ${track.index + 1}" }
                val label = if (track.notes.map { it.channel }.distinct().size > 1) "$labelBase · canal ${channel + 1}" else labelBase
                val first = notes.minOf { it.start }
                val program = track.programs.filter { it.channel == channel && it.tick <= first }.maxByOrNull { it.tick }?.number
                result += PartSource(label, channel, notes, program)
            }
        }
        require(result.size <= 15) { "El MIDI contiene ${result.size} partes; esta versión admite hasta 15. No se ha importado nada." }
        return result
    }

    private fun chordGroups(notes: List<QNote>): List<ChordSpan> {
        val grouped = mutableListOf<ChordSpan>()
        notes.groupBy { it.start to it.end }.forEach { (range, sameTime) ->
            // Preserve repeated simultaneous unisons in independent voices, not in an invalid chord.
            val layers = mutableListOf<MutableSet<Int>>()
            sameTime.forEach { note ->
                val layer = layers.firstOrNull { note.midi !in it } ?: mutableSetOf<Int>().also { layers += it }
                layer += note.midi
            }
            layers.forEach { pitches -> grouped += ChordSpan(grouped.size, pitches.sorted(), range.first, range.second) }
        }
        return grouped.sortedWith(compareBy<ChordSpan>({ it.start }, { Fraction.ZERO - it.end }, { it.pitches.first() }))
    }

    private fun distributeVoices(chords: List<ChordSpan>, part: String): Map<ChordSpan, Int> {
        val lanes = mutableMapOf<ChordSpan, Int>()
        val ends = arrayOf(Fraction.ZERO, Fraction.ZERO)
        chords.forEach { chord ->
            val lane = ends.indexOfFirst { it <= chord.start }
            require(lane >= 0) {
                "«$part» necesita más de dos voces superpuestas en el pulso ${chord.start}. " +
                    "Prueba otra cuantización; no se ha descartado ninguna nota."
            }
            ends[lane] = chord.end
            lanes[chord] = lane + 1
        }
        return lanes
    }

    private fun meterChanges(all: List<Timed<Meter>>, ppq: Int, bars: List<Bar>): List<MeterChange> {
        val lastAtBar = linkedMapOf<Int, Meter>()
        all.filter { it.tick > 0L }.forEach { change ->
            val exact = Fraction.of(change.tick, ppq.toLong())
            val bar = bars.firstOrNull { it.start == exact }
                ?: throw IllegalArgumentException("Cambio de compás MIDI fuera de un inicio de compás")
            lastAtBar[bar.number] = change.value
        }
        return lastAtBar.entries.sortedBy { it.key }
            .map { (measure, meter) -> MeterChange(MusicalMoment(measure), meter) }
    }

    private fun <T> contextChanges(
        all: List<Timed<T>>, ppq: Int, bars: List<Bar>, label: String, warnings: MutableList<String>
    ): List<TimedBar<T>> {
        val changes = linkedMapOf<Int, T>()
        all.filter { it.tick > 0L }.forEach { item ->
            val exact = Fraction.of(item.tick, ppq.toLong())
            val after = bars.firstOrNull { it.start >= exact }
            val number = (after ?: bars.last()).number
            if (bars[number - 1].start != exact) {
                warnings += "Cambio de $label entre compases: se ha desplazado al inicio del compás $number."
            }
            changes[number] = item.value
        }
        return changes.entries.sortedBy { it.key }
            .map { (number, value) -> TimedBar(MusicalMoment(number), value) }
    }

    private data class TimedBar<T>(val at: MusicalMoment, val value: T)

    private fun createBars(parsed: Parsed, minimumEnd: Fraction): List<Bar> {
        val changes = parsed.meters.filter { it.tick > 0L }
        val byTick = changes.groupBy { it.tick }.mapValues { it.value.last().value }
        // All meter changes are required to occur precisely at a bar boundary.
        val lastMetadataTick = maxOf(parsed.tempos.maxOfOrNull { it.tick } ?: 0L,
            parsed.keys.maxOfOrNull { it.tick } ?: 0L, parsed.meters.maxOfOrNull { it.tick } ?: 0L)
        val lastMetadata = Fraction.of(lastMetadataTick, parsed.ppq.toLong())
        val bars = mutableListOf<Bar>()
        var start = Fraction.ZERO
        var meter = initial(parsed.meters, Meter(4, 4))
        while (bars.isEmpty() || start < minimumEnd || (lastMetadataTick > 0L && start <= lastMetadata)) {
            require(bars.size < MAX_MEASURES) { "El MIDI supera $MAX_MEASURES compases, límite de esta versión." }
            val startTick = start * Fraction.of(parsed.ppq.toLong())
            if (startTick.denominator == 1L) byTick[startTick.numerator]?.let { meter = it }
            val next = start + meter.quarterNoteLength
            changes.forEach { change ->
                val at = Fraction.of(change.tick, parsed.ppq.toLong())
                require(at <= start || at >= next) {
                    "Cambio de compás dentro del compás ${bars.size + 1}; no se puede convertir sin alterar la métrica."
                }
            }
            bars += Bar(bars.size + 1, start, next, meter)
            start = next
        }
        return bars
    }

    private fun <T> initial(all: List<Timed<T>>, fallback: T): T =
        all.lastOrNull { it.tick == 0L }?.value ?: fallback

    private fun spellPitch(midi: Int, key: KeySignature): WrittenPitch =
        ContextualSpelling.forMidi(midi, key)

    private class Reader(val data: ByteArray, var cursor: Int = 0, private val bound: Int = data.size) {
        fun take(): Int {
            require(cursor < bound) { "Archivo MIDI truncado" }
            return data[cursor++].toInt() and 0xFF
        }
        fun ushort(): Int = (take() shl 8) or take()
        fun uint(): Long = (ushort().toLong() shl 16) or ushort().toLong()
        fun ascii(count: Int): String = bytes(count).toString(Charsets.US_ASCII)
        fun bytes(count: Int): ByteArray {
            require(count >= 0 && count <= bound - cursor) { "Datos MIDI truncados o longitud no válida" }
            return data.copyOfRange(cursor, cursor + count).also { cursor += count }
        }
        fun skip(count: Int) {
            require(count >= 0 && count <= bound - cursor) { "Bloque MIDI excede el archivo" }
            cursor += count
        }
        fun vlq(): Long {
            var value = 0L
            repeat(4) {
                val b = take()
                value = (value shl 7) or (b and 0x7F).toLong()
                if (b and 0x80 == 0) return value
            }
            throw IllegalArgumentException("Intervalo MIDI VLQ mayor de 4 bytes")
        }
    }

    private fun parse(bytes: ByteArray): Parsed {
        require(bytes.size in 14..MAX_FILE_BYTES) { "El archivo MIDI está vacío o supera 10 MB" }
        val r = Reader(bytes)
        require(r.ascii(4) == "MThd") { "No es un archivo MIDI estándar (.mid)" }
        val headerSize = r.uint()
        require(headerSize in 6..1024) { "Cabecera MIDI inválida" }
        val format = r.ushort()
        require(format in 0..1) { "Solo se admiten MIDI de tipo 0 o 1" }
        val count = r.ushort()
        require(count in 1..MAX_TRACKS && (format != 0 || count == 1)) { "Número de pistas MIDI inválido" }
        val division = r.ushort()
        require(division in 1..32767) { "MIDI SMPTE/temporización no PPQ todavía no soportado" }
        r.skip(headerSize.toInt() - 6)
        val tracks = (0 until count).map { index ->
            require(r.ascii(4) == "MTrk") { "Falta el bloque de pista MIDI ${index + 1}" }
            val length = r.uint()
            require(length <= bytes.size - r.cursor) { "Longitud de pista fuera del archivo" }
            val limit = r.cursor + length.toInt()
            val track = parseTrack(bytes, index, r.cursor, limit)
            r.cursor = limit
            track
        }
        require(tracks.sumOf { it.notes.size } in 1..MAX_NOTES) { "El MIDI no tiene notas o supera el límite de $MAX_NOTES" }
        return Parsed(format, division, tracks)
    }

    private fun parseTrack(bytes: ByteArray, index: Int, start: Int, end: Int): TrackData {
        val r = Reader(bytes, start, end)
        val active = mutableMapOf<Pair<Int, Int>, ArrayDeque<MidiOn>>()
        val notes = mutableListOf<NoteSpan>()
        val programs = mutableListOf<Program>()
        val tempos = mutableListOf<Timed<Int>>()
        val meters = mutableListOf<Timed<Meter>>()
        val keys = mutableListOf<Timed<KeySignature>>()
        var tick = 0L
        var running: Int? = null
        var name = ""
        var controllers = false
        var bend = false
        var sysex = false
        var eventOrder = 0
        while (r.cursor < end) {
            val delta = r.vlq()
            tick = Math.addExact(tick, delta)
            require(tick <= MAX_TICK) { "MIDI demasiado largo para la importación actual" }
            val first = r.take()
            val status: Int
            val preData: Int?
            if (first < 0x80) {
                status = running ?: throw IllegalArgumentException("Running status sin estado anterior en pista ${index + 1}")
                preData = first
            } else {
                status = first
                preData = null
                if (status in 0x80..0xEF) running = status else running = null
            }
            if (status == 0xFF) {
                val type = r.take()
                val length = r.vlq()
                require(length <= end - r.cursor) { "Metadato MIDI truncado" }
                val payload = r.bytes(length.toInt())
                when (type) {
                    0x03 -> if (name.isBlank()) name = payload.toString(Charsets.UTF_8).trim().take(100)
                    0x51 -> {
                        require(payload.size == 3) { "Metadato tempo inválido" }
                        val micros = ((payload[0].toInt() and 255) shl 16) or
                            ((payload[1].toInt() and 255) shl 8) or (payload[2].toInt() and 255)
                        require(micros > 0) { "Tempo MIDI cero" }
                        val bpm = (60_000_000.0 / micros).roundToInt()
                        require(bpm in 20..400) { "Tempo MIDI fuera del rango 20–400 BPM" }
                        tempos += Timed(tick, index, eventOrder, bpm)
                    }
                    0x58 -> {
                        require(payload.size == 4) { "Metadato de compás inválido" }
                        val power = payload[1].toInt() and 0xFF
                        require(power in 0..6) { "Denominador de compás MIDI no soportado" }
                        meters += Timed(tick, index, eventOrder, Meter(payload[0].toInt() and 0xFF, 1 shl power))
                    }
                    0x59 -> {
                        require(payload.size == 2) { "Metadato de armadura inválido" }
                        val fifths = payload[0].toInt()
                        val mode = when (payload[1].toInt() and 255) {
                            0 -> Mode.MAJOR
                            1 -> Mode.MINOR
                            else -> throw IllegalArgumentException("Modo de armadura MIDI desconocido")
                        }
                        keys += Timed(tick, index, eventOrder, KeySignature(fifths, mode))
                    }
                    0x2F -> {
                        require(payload.isEmpty()) { "Fin de pista MIDI inválido" }
                        r.cursor = end // Ignore pad bytes after End of Track.
                    }
                }
            } else if (status == 0xF0 || status == 0xF7) {
                val length = r.vlq()
                require(length <= end - r.cursor) { "System Exclusive truncado" }
                r.skip(length.toInt()); sysex = true
            } else {
                require(status in 0x80..0xEF) { "Estado MIDI 0x${status.toString(16)} no admitido" }
                val command = status and 0xF0
                val channel = status and 0x0F
                fun dataByte(): Int {
                    val value = r.take()
                    require(value < 128) { "Dato MIDI con bit de estado activado" }
                    return value
                }
                val a = preData ?: dataByte()
                val b = if (command in listOf(0xC0, 0xD0)) null else dataByte()
                when (command) {
                    0x90 -> if (b!! > 0) {
                        active.getOrPut(channel to a) { ArrayDeque() }.addLast(MidiOn(tick))
                    } else finishNote(active, notes, index, channel, a, tick)
                    0x80 -> finishNote(active, notes, index, channel, a, tick)
                    0xC0 -> programs += Program(tick, channel, a)
                    0xB0 -> controllers = true
                    0xE0 -> bend = true
                    0xA0, 0xD0 -> controllers = true
                }
                require(notes.size <= MAX_NOTES) { "Demasiadas notas en la pista ${index + 1}" }
            }
            eventOrder++
        }
        require(active.values.none { it.isNotEmpty() }) { "La pista ${index + 1} contiene notas sin Note Off" }
        return TrackData(index, name, notes, programs, tempos, meters, keys, tick, controllers, bend, sysex)
    }

    private fun finishNote(
        active: MutableMap<Pair<Int, Int>, ArrayDeque<MidiOn>>, notes: MutableList<NoteSpan>,
        track: Int, channel: Int, pitch: Int, tick: Long
    ) {
        val stack = active[channel to pitch]
        require(stack != null && stack.isNotEmpty()) { "Note Off sin Note On previo en pista ${track + 1}" }
        val start = stack.removeFirst().tick
        require(tick >= start)
        notes += NoteSpan(track, channel, pitch, start, tick)
    }

    private fun <T> timedOrder(): Comparator<Timed<T>> =
        compareBy<Timed<T>>({ it.tick }, { it.track }, { it.order })
}
