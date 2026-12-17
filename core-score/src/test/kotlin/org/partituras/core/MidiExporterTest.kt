package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class MidiExporterTest {
    private val c = WrittenPitch(SpelledPitchClass(NoteStep.C), 4)
    private val e = WrittenPitch(SpelledPitchClass(NoteStep.E), 4)
    private val g = WrittenPitch(SpelledPitchClass(NoteStep.G), 4)
    private data class MidiEvent(val tick: Long, val kind: Int, val payload: List<Int>)

    private fun readMidi(bytes: ByteArray): List<List<MidiEvent>> {
        var index = 0
        fun u8(): Int = bytes[index++].toInt() and 0xFF
        fun u16(): Int = (u8() shl 8) or u8()
        fun u32(): Int = (u16() shl 16) or u16()
        fun name(): String = (0 until 4).map { u8().toChar() }.joinToString("")
        fun vlq(): Int {
            var value = 0
            repeat(4) {
                val b = u8()
                value = (value shl 7) or (b and 0x7F)
                if (b and 0x80 == 0) return value
            }
            error("VLQ is longer than 4 bytes")
        }
        assertEquals("MThd", name())
        assertEquals(6, u32())
        assertEquals(1, u16())
        val count = u16()
        assertEquals(960, u16())
        return (0 until count).map {
            assertEquals("MTrk", name())
            val length = u32()
            val end = index + length
            val result = mutableListOf<MidiEvent>()
            var tick = 0L
            while (index < end) {
                tick += vlq().toLong()
                val status = u8()
                when (status) {
                    0xFF -> {
                        val type = u8()
                        val size = vlq()
                        result.add(MidiEvent(tick, 0xFF00 or type, List(size) { u8() }))
                    }
                    else -> {
                        val command = status and 0xF0
                        val length = if (command == 0xC0 || command == 0xD0) 1 else 2
                        result.add(MidiEvent(tick, command, List(length) { u8() }))
                    }
                }
            }
            assertEquals(end, index)
            result
        }
    }

    @Test fun exportsFiveFourAcrossEightMeasuresWithExactTimes() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), bpm = 120, nowMs = 100L)
        repeat(40) { score = AppendMusic(listOf(c), Fraction.ONE, 101L).apply(score) }
        val midi = readMidi(MidiExporter.export(score))
        assertEquals(2, midi.size)
        assertTrue(midi[0].any { it.kind == 0xFF58 && it.payload.take(2) == listOf(5, 2) })
        assertTrue(midi[0].any { it.kind == 0xFF51 && it.payload == listOf(0x07, 0xA1, 0x20) })
        assertEquals(40, midi[1].count { it.kind == 0x90 })
        assertEquals(40, midi[1].count { it.kind == 0x80 })
        assertEquals(37_440L, midi[1].last { it.kind == 0x90 }.tick)
        assertEquals(38_400L, midi[1].last { it.kind == 0xFF2F }.tick) // eight bars x 5 x 960
    }

    @Test fun chordHasSimultaneousNoteOnsAndTieOneSustainedNote() {
        val initial = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 100L)
        val triad = AppendMusic(listOf(c, e, g), Fraction.ONE, 101L).apply(initial)
        val ev = readMidi(MidiExporter.export(triad))[1]
        assertEquals(3, ev.count { it.kind == 0x90 && it.tick == 0L })
        assertEquals(3, ev.count { it.kind == 0x80 && it.tick == 960L })
        val tied = AppendMusic(listOf(c), Fraction.of(6), 101L).apply(initial)
        val tieEvents = readMidi(MidiExporter.export(tied))[1]
        assertEquals(listOf(0L), tieEvents.filter { it.kind == 0x90 }.map { it.tick })
        assertEquals(listOf(5_760L), tieEvents.filter { it.kind == 0x80 }.map { it.tick })
    }

    @Test fun exportsKeyAndTempoChangesAndSoundsConcertPitch() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 100L, instrument =
            InstrumentAssignment("Clarinete", 71, InstrumentTransposition(-2)))
        score = AppendMusic(listOf(c), Fraction.of(5), 101L).apply(score)
        score = AppendMusic(listOf(c), Fraction.ONE, 101L).apply(score)
        score = score.copy(
            keyChanges = listOf(KeyChange(MusicalMoment(2), KeySignature(2, Mode.MAJOR))),
            tempoChanges = listOf(TempoChange(MusicalMoment(2), 60))
        )
        val tracks = readMidi(MidiExporter.export(score))
        assertTrue(tracks[0].any { it.tick == 4_800L && it.kind == 0xFF59 && it.payload == listOf(2, 0) })
        assertTrue(tracks[0].any { it.tick == 4_800L && it.kind == 0xFF51 && it.payload == listOf(0x0F, 0x42, 0x40) })
        assertTrue(tracks[1].any { it.kind == 0xC0 && it.payload == listOf(71) })
        assertEquals(listOf(58, 58), tracks[1].filter { it.kind == 0x90 }.map { it.payload[0] })
    }

    @Test fun exportedThreeEighthTripletsUseExactOnsetsAndDurations() {
        var score = ScoreFactory.empty(meter = Meter(5, 4), nowMs = 10L)
        listOf(c, e, g).forEachIndexed { i, note ->
            score = AppendMusic(listOf(note), Fraction.of(1, 3), 11L + i).apply(score)
        }
        val track = readMidi(MidiExporter.export(score))[1]
        assertEquals(listOf(0L, 320L, 640L), track.filter { it.kind == 0x90 }.map { it.tick })
        assertEquals(listOf(320L, 640L, 960L), track.filter { it.kind == 0x80 }.map { it.tick })
    }

    @Test fun exactMidiTicksRejectUnsupportedFraction() {
        assertEquals(210L, MidiExporter.ticks(Fraction.of(7, 32)))
        assertTrue(runCatching { MidiExporter.ticks(Fraction.of(1, 7)) }.isFailure)
    }
    @Test fun overlappingUnisonVoicesDoNotCutOffOtherVoiceOnSameMidiChannel() {
        var score = ScoreFactory.empty(meter = Meter(4, 4), nowMs = 10L)
        score = AppendToVoice(1, listOf(c), Fraction.ONE, 11L).apply(score)
        score = AppendToVoice(2, listOf(c), Fraction.of(3), 12L).apply(score)
        // Both score voices retain their own notes and durations.
        assertEquals(2, ScorePlayback.plan(score).notes.size)
        val events = readMidi(MidiExporter.export(score))[1]
        assertEquals(1, events.count { it.kind == 0x90 && it.payload.first() == 60 })
        assertEquals(1, events.count { it.kind == 0x80 && it.payload.first() == 60 })
        assertEquals(2_880L, events.single { it.kind == 0x80 }.tick)
    }

}
