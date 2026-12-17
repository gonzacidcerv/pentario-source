package org.partituras.core

import java.io.ByteArrayOutputStream
import java.math.BigInteger

/** Standard MIDI File 1, 960 PPQ. Exports editable score notes as MIDI events, not as images. */
object MidiExporter {
    const val TICKS_PER_QUARTER = 960
    private const val MAX_MIDI_DELTA = 0x0FFFFFFF

    private data class Event(val tick: Long, val priority: Int, val order: Int, val bytes: ByteArray)
    private data class Span(val midi: Int, val start: Long, var end: Long,
                            val eventId: String, val velocity: Int)

    /** Exact conversion only. Unsupported denominators are rejected, never silently quantized. */
    fun ticks(value: Fraction): Long {
        require(value >= Fraction.ZERO)
        val numerator = BigInteger.valueOf(value.numerator) * BigInteger.valueOf(TICKS_PER_QUARTER.toLong())
        val denominator = BigInteger.valueOf(value.denominator)
        val result = numerator.divideAndRemainder(denominator)
        require(result[1] == BigInteger.ZERO) { "La duración $value no se representa exactamente con 960 PPQ" }
        return result[0].longValueExact()
    }

    fun export(score: ScoreDocument): ByteArray {
        ScoreValidator.requireValid(score)
        require(score.parts.size <= 15) { "MIDI solo permite 15 canales melódicos simultáneos" }
        // A Standard MIDI File has no volta/repeat symbols: unfold the written
        // repeats so it sounds exactly like the in-app player.
        val order = ScoreRepeats.playOrder(score)
        val starts = LongArray(order.size + 1)
        for (slot in order.indices) {
            starts[slot + 1] = Math.addExact(starts[slot],
                ticks(ScoreEditing.measureLength(score, order[slot])))
        }
        val scoreEnd = starts.last()
        val conductor = mutableListOf<Event>()
        fun add(tick: Long, priority: Int, bytes: ByteArray) {
            conductor += Event(tick, priority, conductor.size, bytes)
        }
        var previousTempo: Int? = null
        var previousMeter: Meter? = null
        var previousKey: KeySignature? = null
        for ((slot, number) in order.withIndex()) {
            val bpm = score.tempoChanges.lastOrNull { it.at.measureNumber <= number }?.bpm
                ?: score.initialTempoBpm
            val meterNow = ScoreEditing.meterAt(score, number)
            val keyNow = ScoreEditing.keyAt(score, number)
            if (previousTempo != bpm) add(starts[slot], 0, tempo(bpm))
            if (previousMeter != meterNow) add(starts[slot], 0, meter(meterNow))
            if (previousKey != keyNow) add(starts[slot], 0, key(keyNow))
            previousTempo = bpm
            previousMeter = meterNow
            previousKey = keyNow
        }
        val tracks = mutableListOf(track(conductor, scoreEnd))

        score.parts.forEachIndexed { index, part ->
            // Channel 10 (0-based 9) is reserved for drums in General MIDI.
            val channel = if (index >= 9) index + 1 else index
            val events = mutableListOf<Event>()
            fun addPart(tick: Long, priority: Int, bytes: ByteArray) {
                events += Event(tick, priority, events.size, bytes)
            }
            val name = part.name.toByteArray(Charsets.UTF_8)
            require(name.size <= 0x0FFFFFFF)
            addPart(0, 0, meta(0x03, name))
            addPart(0, 1, bytes(0xC0 or channel, part.instrument?.gmProgramZeroBased ?: 0))
            val spans = mutableListOf<Span>()
            part.staves.forEach { staff ->
                val voiceNumbers = staff.measures.flatMap { it.voices }.map { it.number }.distinct()
                for (voiceNumber in voiceNumbers) {
                    val tied = mutableMapOf<Int, Span>()
                    var currentDynamic: DynamicMark? = null
                    for ((slot, number) in order.withIndex()) {
                        if (slot > 0 && number != order[slot - 1] + 1) tied.clear()
                        val voiceEvents = staff.measures.getOrNull(number - 1)?.voices
                            ?.firstOrNull { it.number == voiceNumber }?.events.orEmpty()
                        voiceEvents.sortedBy { it.at }.forEach { event ->
                            when (event) {
                                is ScoreEvent.Rest -> tied.clear()
                                is ScoreEvent.Note -> {
                                    if (event.dynamic != null) currentDynamic = event.dynamic
                                    val velocity = ScoreExpression.velocity(currentDynamic, event.articulations)
                                    val tickStart = Math.addExact(starts[slot], ticks(event.at))
                                    val tickEnd = Math.addExact(tickStart, ticks(event.duration))
                                    if (!event.tiedFromPrevious) tied.clear()
                                    event.pitches.forEach { pitch ->
                                        val midi = pitch.concert.midi
                                        val predecessor = if (event.tiedFromPrevious) tied[midi] else null
                                        if (predecessor != null && predecessor.end == tickStart) {
                                            predecessor.end = tickEnd
                                        } else {
                                            require(!event.tiedFromPrevious) {
                                                "Ligadura MIDI incompatible con salto de repetición en ${event.id} ($midi)"
                                            }
                                            val span = Span(midi, tickStart,
                                                if (event.tiedToNext) tickEnd else tickStart +
                                                    ((tickEnd - tickStart) * ScoreExpression.gate(event)).toLong().coerceAtLeast(1),
                                                event.id, velocity)
                                            spans.add(span)
                                            tied[midi] = span
                                        }
                                    }
                                    if (!event.tiedToNext) tied.clear()
                                }
                            }
                        }
                    }
                    require(tied.isEmpty()) { "Ligadura MIDI sin final" }
                }
            }
            // MIDI encodes a pitch on a channel as one sounding key. When two score
            // voices overlap on the SAME pitch on this part/channel, merge the overlapping
            // intervals; otherwise the first NOTE-OFF would cut the second voice early.
            // Touching intervals remain distinct so repeated notes still articulate.
            val channelSafeSpans = spans.groupBy { it.midi }.values.flatMap { samePitch ->
                val merged = mutableListOf<Span>()
                samePitch.sortedWith(compareBy<Span>({ it.start }, { it.end })).forEach { span ->
                    val previous = merged.lastOrNull()
                    if (previous != null && span.start < previous.end) {
                        previous.end = maxOf(previous.end, span.end)
                    } else {
                        merged += span.copy()
                    }
                }
                merged
            }
            // NOTE-OFF is placed before NOTE-ON at the same tick, avoiding stuck repeats.
            channelSafeSpans.forEach { span ->
                addPart(span.start, 3, bytes(0x90 or channel, span.midi, span.velocity))
                addPart(span.end, 2, bytes(0x80 or channel, span.midi, 64))
            }
            tracks += track(events, scoreEnd)
        }
        val result = ByteArrayOutputStream()
        result.write("MThd".toByteArray(Charsets.US_ASCII))
        result.writeInt(6)
        result.writeShort(1) // SMF format 1
        result.writeShort(tracks.size)
        result.writeShort(TICKS_PER_QUARTER)
        tracks.forEach { data ->
            result.write("MTrk".toByteArray(Charsets.US_ASCII))
            result.writeInt(data.size)
            result.write(data)
        }
        return result.toByteArray()
    }

    private fun track(entries: List<Event>, end: Long): ByteArray {
        val sorted = entries.sortedWith(compareBy<Event>({ it.tick }, { it.priority }, { it.order }))
        val result = ByteArrayOutputStream()
        var last = 0L
        sorted.forEach { event ->
            require(event.tick >= last) { "MIDI events not chronological" }
            result.writeVlq(event.tick - last)
            result.write(event.bytes)
            last = event.tick
        }
        require(end >= last) { "El evento MIDI acaba fuera de la partitura" }
        result.writeVlq(end - last)
        result.write(meta(0x2F, byteArrayOf()))
        return result.toByteArray()
    }

    private fun tempo(bpm: Int): ByteArray {
        require(bpm in 20..400)
        val microseconds = (60_000_000L / bpm).toInt()
        return meta(0x51, bytes(microseconds ushr 16, microseconds ushr 8, microseconds))
    }

    private fun meter(value: Meter): ByteArray = meta(0x58, bytes(
        value.numerator, Integer.numberOfTrailingZeros(value.denominator), 24, 8
    ))

    private fun key(value: KeySignature): ByteArray = meta(0x59, bytes(
        value.fifths, if (value.mode == Mode.MAJOR) 0 else 1
    ))

    private fun meta(type: Int, data: ByteArray): ByteArray = ByteArrayOutputStream().apply {
        write(bytes(0xFF, type))
        writeVlq(data.size.toLong())
        write(data)
    }.toByteArray()

    private fun bytes(vararg values: Int): ByteArray = values.map { (it and 0xFF).toByte() }.toByteArray()

    private fun ByteArrayOutputStream.writeShort(value: Int) {
        write((value ushr 8) and 0xFF)
        write(value and 0xFF)
    }

    private fun ByteArrayOutputStream.writeInt(value: Int) {
        write((value ushr 24) and 0xFF)
        write((value ushr 16) and 0xFF)
        write((value ushr 8) and 0xFF)
        write(value and 0xFF)
    }

    private fun ByteArrayOutputStream.writeVlq(value: Long) {
        require(value in 0..MAX_MIDI_DELTA.toLong()) { "Intervalo MIDI demasiado grande" }
        var data = value.toInt()
        val buffer = IntArray(4)
        var count = 0
        buffer[count++] = data and 0x7F
        while (data ushr 7 != 0) {
            data = data ushr 7
            buffer[count++] = (data and 0x7F) or 0x80
        }
        for (i in count - 1 downTo 0) write(buffer[i])
    }
}
