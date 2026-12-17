package org.partituras.core

/** Validate immutable state before a command or a storage write becomes visible. */
object ScoreValidator {
    fun requireValid(score: ScoreDocument) {
        require(score.schemaVersion == NATIVE_SCORE_SCHEMA_VERSION) { "Unsupported schema version" }
        require(score.id.isNotBlank() && score.title.isNotBlank())
        require(score.initialTempoBpm in 20..400)
        require(score.createdAtEpochMs <= score.modifiedAtEpochMs)
        require(score.parts.isNotEmpty())
        score.pickupLength?.let { pickup ->
            require(pickup > Fraction.ZERO && pickup < score.initialMeter.quarterNoteLength) {
                "La anacrusa debe ser menor que el primer compás completo"
            }
            // Limits match supported metre/notation grid and MIDI tick precision.
            require(pickup.denominator <= 16 && pickup.numerator in 1..64 &&
                (pickup.denominator * 4L).countOneBits() == 1 &&
                960L % pickup.denominator == 0L) { "Duración de anacrusa no representable" }
        }

        val ids = mutableSetOf(score.id)
        fun takeId(id: String) {
            require(id.isNotBlank() && ids.add(id)) { "Missing/duplicate stable ID: $id" }
        }

        val maxMeasure = score.parts.maxOf { part ->
            require(part.staves.isNotEmpty())
            part.staves.maxOf { it.measures.size }
        }
        fun checkMoment(moment: MusicalMoment) {
            require(moment.measureNumber in 1..maxMeasure) { "Context change outside score" }
            // Changes inside measures will be supported with the engraving/editing engine.
            require(moment.offset == Fraction.ZERO) { "Stage 0 context changes start at a measure boundary" }
        }
        score.keyChanges.forEach { checkMoment(it.at) }
        score.meterChanges.forEach { checkMoment(it.at) }
        score.tempoChanges.forEach { checkMoment(it.at) }
        require(score.keyChanges.map { it.at }.distinct().size == score.keyChanges.size)
        require(score.meterChanges.map { it.at }.distinct().size == score.meterChanges.size)
        require(score.tempoChanges.map { it.at }.distinct().size == score.tempoChanges.size)
        ScoreRepeats.requireValid(score.repeats, maxMeasure)

        fun meterAt(number: Int): Meter = score.meterChanges
            .filter { it.at.measureNumber <= number }
            .maxByOrNull { it.at.measureNumber }?.meter ?: score.initialMeter

        score.parts.forEach { part ->
            takeId(part.id)
            require(part.name.isNotBlank() && part.staves.isNotEmpty())
            part.staves.forEach { staff ->
                takeId(staff.id)
                require(staff.measures.isNotEmpty())
                require(staff.clefChanges.all { it.measureNumber in 2..staff.measures.size }) {
                    "Cambio de clave fuera de los límites del pentagrama"
                }
                require(staff.clefChanges.map { it.measureNumber }.distinct().size == staff.clefChanges.size) {
                    "Cambio de clave duplicado en un compás"
                }
                staff.measures.forEachIndexed { index, measure ->
                    takeId(measure.id)
                    require(measure.number == index + 1)
                    require(measure.voices.isNotEmpty())
                    val numbers = mutableSetOf<Int>()
                    val maxDuration = if (measure.number == 1)
                        score.pickupLength ?: meterAt(1).quarterNoteLength
                        else meterAt(measure.number).quarterNoteLength
                    measure.voices.forEach { voice ->
                        takeId(voice.id)
                        require(voice.number >= 1 && numbers.add(voice.number))
                        var until = Fraction.ZERO
                        voice.events.sortedWith(compareBy<ScoreEvent> { it.at }).forEach { event ->
                            takeId(event.id)
                            require(event.at >= Fraction.ZERO && event.duration > Fraction.ZERO)
                            require(event.at >= until) { "Overlapping events within the same voice" }
                            until = event.at + event.duration
                            require(until <= maxDuration) { "Event crosses measure: split and tie instead" }
                            if (event is ScoreEvent.Note) {
                                require(NoteArticulation.STACCATO !in event.articulations ||
                                    NoteArticulation.TENUTO !in event.articulations) {
                                    "Staccato y tenuto incompatibles"
                                }
                                require(event.pitches.isNotEmpty())
                                require(event.pitches.map { it.concert.midi }.distinct().size == event.pitches.size)
                                val offset = part.instrument?.transposition ?: InstrumentTransposition()
                                event.pitches.forEach { pitch ->
                                    require(pitch.written.chromaticMidi + offset.soundingMinusWritten == pitch.concert.midi) {
                                        "Written vs concert pitch inconsistency"
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
