package org.partituras.core

import java.util.UUID

const val NATIVE_SCORE_SCHEMA_VERSION = 1

data class Meter(val numerator: Int, val denominator: Int) {
    init {
        require(numerator in 1..64) { "Meter numerator must be between 1 and 64" }
        require(denominator in 1..64 && denominator.countOneBits() == 1) {
            "Meter denominator must be a power of two from 1 to 64"
        }
    }

    /** Exact length in quarter notes: e.g. 5/4=5, 7/8=7/2. */
    val quarterNoteLength: Fraction get() = Fraction.of(numerator.toLong() * 4, denominator.toLong())
    override fun toString(): String = "$numerator/$denominator"
}

enum class Clef(val label: String) { TREBLE("Sol"), BASS("Fa"), ALTO("Do") }

data class InstrumentAssignment(
    val name: String,
    val gmProgramZeroBased: Int? = null,
    val transposition: InstrumentTransposition = InstrumentTransposition()
) {
    init {
        require(name.isNotBlank())
        require(gmProgramZeroBased == null || gmProgramZeroBased in 0..127)
    }
}

data class MusicalMoment(val measureNumber: Int, val offset: Fraction = Fraction.ZERO) {
    init {
        require(measureNumber > 0)
        require(offset >= Fraction.ZERO)
    }
}

data class KeyChange(val at: MusicalMoment, val key: KeySignature)
data class MeterChange(val at: MusicalMoment, val meter: Meter)
data class TempoChange(val at: MusicalMoment, val bpm: Int) {
    init { require(bpm in 20..400) }
}

/**
 * A two-pass repeat. With alternate endings, bars [firstEndingStart..endMeasure]
 * are played ONLY on the first pass, and [endMeasure+1..secondEndingEnd]
 * ONLY after the second pass. Without endings, [startMeasure..endMeasure]
 * plays twice. These are bar boundaries, shared by every part and staff.
 */
data class RepeatSection(
    val startMeasure: Int,
    val endMeasure: Int,
    val firstEndingStartMeasure: Int? = null,
    val secondEndingEndMeasure: Int? = null
) {
    val hasEndings: Boolean get() = firstEndingStartMeasure != null
    val lastMeasure: Int get() = secondEndingEndMeasure ?: endMeasure
}

/** One event in a voice: concurrent notes share the same NoteEvent as an explicit chord. */
sealed interface ScoreEvent {
    val id: String
    val at: Fraction
    val duration: Fraction

    data class Note(
        override val id: String,
        override val at: Fraction,
        override val duration: Fraction,
        val pitches: List<NotatedPitch>,
        val tiedFromPrevious: Boolean = false,
        val tiedToNext: Boolean = false,
        val articulations: Set<NoteArticulation> = emptySet(),
        /** Written dynamic applies until the next dynamic in this staff/voice. */
        val dynamic: DynamicMark? = null
    ) : ScoreEvent

    data class Rest(
        override val id: String,
        override val at: Fraction,
        override val duration: Fraction
    ) : ScoreEvent
}

/** Notation survives native JSON, clipboard, MusicXML and rendering. */
enum class NoteArticulation(val label: String) {
    STACCATO("Staccato"), TENUTO("Tenuto"), ACCENT("Acento")
}

enum class DynamicMark(val symbol: String, val midiVelocity: Int) {
    PPP("ppp", 32), PP("pp", 45), P("p", 58), MP("mp", 73),
    MF("mf", 88), F("f", 104), FF("ff", 118), FFF("fff", 126)
}

data class Voice(val id: String, val number: Int, val events: List<ScoreEvent>)
data class Measure(val id: String, val number: Int, val voices: List<Voice>)
/** Clef change applies from this measure onwards, but never rewrites pitch data. */
data class StaffClefChange(val measureNumber: Int, val clef: Clef)
data class Staff(
    val id: String,
    val clef: Clef,
    val measures: List<Measure>,
    /** Optional schema v1 field, absent in native scores saved before v0.23.0. */
    val clefChanges: List<StaffClefChange> = emptyList()
)
data class ScorePart(
    val id: String,
    val name: String,
    /** Null = no instrument chosen; playback will default to a local piano in Etapa 1. */
    val instrument: InstrumentAssignment?,
    val staves: List<Staff>
)

data class ScoreDocument(
    val schemaVersion: Int = NATIVE_SCORE_SCHEMA_VERSION,
    val id: String,
    val title: String,
    val composer: String? = null,
    val createdAtEpochMs: Long,
    val modifiedAtEpochMs: Long,
    val initialMeter: Meter,
    val initialKey: KeySignature,
    val initialTempoBpm: Int,
    val parts: List<ScorePart>,
    val keyChanges: List<KeyChange> = emptyList(),
    val meterChanges: List<MeterChange> = emptyList(),
    val tempoChanges: List<TempoChange> = emptyList(),
    /** Optional in schema v1: files saved before v0.23.0 have no repeats. */
    val repeats: List<RepeatSection> = emptyList(),
    /** Optional shorter FIRST bar (anacrusa), in quarter-note units.
     * It changes bar duration, not the written time signature. */
    val pickupLength: Fraction? = null
)

object ScoreFactory {
    fun empty(
        title: String = "",
        meter: Meter = Meter(4, 4),
        key: KeySignature = KeySignature(0, Mode.MAJOR),
        bpm: Int = 120,
        clef: Clef = Clef.TREBLE,
        instrument: InstrumentAssignment? = null,
        nowMs: Long = System.currentTimeMillis(),
        idFactory: () -> String = { UUID.randomUUID().toString() }
    ): ScoreDocument {
        require(bpm in 20..400)
        val document = ScoreDocument(
            id = idFactory(),
            title = title.trim().ifBlank { "Sin título" },
            createdAtEpochMs = nowMs,
            modifiedAtEpochMs = nowMs,
            initialMeter = meter,
            initialKey = key,
            initialTempoBpm = bpm,
            parts = listOf(
                ScorePart(
                    id = idFactory(), name = "Parte 1", instrument = instrument,
                    staves = listOf(
                        Staff(
                            id = idFactory(), clef = clef,
                            measures = listOf(
                                Measure(
                                    id = idFactory(), number = 1,
                                    voices = listOf(Voice(idFactory(), number = 1, events = emptyList()))
                                )
                            )
                        )
                    )
                )
            )
        )
        ScoreValidator.requireValid(document)
        return document
    }
}
