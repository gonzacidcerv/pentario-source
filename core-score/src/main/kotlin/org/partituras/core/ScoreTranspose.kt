package org.partituras.core

import kotlin.math.abs

/** Las alteraciones implícitas de una armadura, sin deducir la grafía desde el MIDI. */
object KeyAccidentals {
    private val sharpOrder = listOf(NoteStep.F, NoteStep.C, NoteStep.G, NoteStep.D, NoteStep.A, NoteStep.E, NoteStep.B)
    private val flatOrder = listOf(NoteStep.B, NoteStep.E, NoteStep.A, NoteStep.D, NoteStep.G, NoteStep.C, NoteStep.F)

    fun alteration(key: KeySignature, step: NoteStep): Int = when {
        key.fifths > 0 && step in sharpOrder.take(key.fifths) -> 1
        key.fifths < 0 && step in flatOrder.take(-key.fifths) -> -1
        else -> 0
    }
}

object ScoreTransposer {
    fun destinationKey(source: KeySignature, semitones: Int, preference: EnharmonicPreference,
                       explicit: KeySignature? = null): KeySignature {
        val pitchClass = Math.floorMod(source.tonic.pitchClass + semitones, 12)
        if (explicit != null) {
            require(explicit.mode == source.mode && explicit.tonic.pitchClass == pitchClass) {
                "La tonalidad de destino debe conservar el modo y corresponder al intervalo"
            }
            return explicit
        }
        val candidates = KeyCatalog.allKeys().filter {
            it.mode == source.mode && it.tonic.pitchClass == pitchClass
        }
        require(candidates.isNotEmpty()) { "No existe armadura convencional para este destino" }
        val preferSign = when (preference) {
            EnharmonicPreference.FLATS -> -1
            EnharmonicPreference.SHARPS -> 1
            EnharmonicPreference.AUTOMATIC -> 0
        }
        return candidates.minWith(compareBy<KeySignature>({ key ->
            if (preferSign == 0 || key.fifths == 0 || key.fifths * preferSign > 0) 0 else 1
        }, { abs(it.fifths) }, { if (it.fifths < 0) 0 else 1 }))
    }

    /** Intervalo diatónico orientado según la grafía real de ambas tónicas. */
    private fun diatonicShift(from: KeySignature, to: KeySignature, semitones: Int): Int {
        val octaves = Math.floorDiv(semitones, 12)
        val withinOctave = Math.floorMod(
            to.tonic.step.ordinal - from.tonic.step.ordinal, NoteStep.entries.size
        )
        return octaves * 7 + withinOctave
    }

    private fun spell(original: WrittenPitch, semitones: Int, steps: Int,
                      destinationKey: KeySignature, preference: EnharmonicPreference): WrittenPitch {
        val destinationMidi = original.chromaticMidi + semitones
        val intendedDegree = original.octave * 7 + original.pitchClass.step.ordinal + steps
        return ContextualSpelling.forMidi(destinationMidi, destinationKey, preference, intendedDegree)
    }

    /** Calcula documento nuevo sin mutar el original; la validación es atómica. */
    fun apply(score: ScoreDocument, request: TransposeRequest, atEpochMs: Long): ScoreDocument {
        if (request.scope != TransposeScope.EntireScore) {
            return applyPartial(score, request, atEpochMs)
        }
        val offset = request.signedSemitones
        if (offset == 0) return score
        val initialDest = destinationKey(score.initialKey, offset, request.enharmonicPreference,
            request.explicitDestinationKey)
        val keys = score.keyChanges.map { change ->
            change.copy(key = destinationKey(change.key, offset, request.enharmonicPreference))
        }
        val transformedParts = score.parts.map { part ->
            part.copy(staves = part.staves.map { staff ->
                staff.copy(measures = staff.measures.map { measure ->
                    val originalKey = ScoreEditing.keyAt(score, measure.number)
                    val targetKey = if (measure.number == 1) initialDest else
                        keys.lastOrNull { it.at.measureNumber <= measure.number }?.key ?: initialDest
                    val distance = diatonicShift(originalKey, targetKey, offset)
                    measure.copy(voices = measure.voices.map { voice ->
                        voice.copy(events = voice.events.map { event ->
                            when (event) {
                                is ScoreEvent.Rest -> event
                                is ScoreEvent.Note -> event.copy(pitches = event.pitches.map { original ->
                                    // Comprobar rango de concierto y de grafía ANTES de publicar.
                                    val concert = ConcertPitch(original.concert.midi + offset)
                                    val rewritten = spell(original.written, offset, distance,
                                        if (request.adjustKeySignatures) targetKey else originalKey,
                                        request.enharmonicPreference)
                                    require(rewritten.chromaticMidi +
                                        (part.instrument?.transposition?.soundingMinusWritten ?: 0) == concert.midi) {
                                        "La transposición de instrumento y la creativa no coinciden"
                                    }
                                    NotatedPitch(rewritten, concert)
                                })
                            }
                        })
                    })
                })
            })
        }
        val changed = score.copy(
            initialKey = if (request.adjustKeySignatures) initialDest else score.initialKey,
            keyChanges = if (request.adjustKeySignatures) keys else score.keyChanges,
            parts = transformedParts,
            modifiedAtEpochMs = maxOf(atEpochMs, score.modifiedAtEpochMs)
        )
        ScoreValidator.requireValid(changed)
        return changed
    }

    /**
     * Transpose a staff/voice selection or entire part(s) without touching score-wide
     * keys, meter, tempo, event IDs, rhythms or any non-selected event. The destination
     * key is used ONLY to choose a coherent written spelling, never stored in the score.
     *
     * A partial selection of a tie chain is explicitly refused. This prevents a broken
     * tie across the boundary between altered and unaltered notes. The UI offers
     * range/whole-measure selection which already expands complete ties.
     */
    private fun applyPartial(
        score: ScoreDocument, request: TransposeRequest, atEpochMs: Long
    ): ScoreDocument {
        require(request.explicitDestinationKey == null) {
            "Una transposición parcial no puede sustituir la armadura general"
        }
        val selectedPartIds: Set<String>
        val selectedEventIds: Set<String>
        when (val scope = request.scope) {
            is TransposeScope.Parts -> {
                require(scope.partIds.isNotEmpty()) { "Selecciona al menos una parte" }
                val existing = score.parts.map { it.id }.toSet()
                require(existing.containsAll(scope.partIds)) { "La selección incluye partes inexistentes" }
                selectedPartIds = scope.partIds
                selectedEventIds = emptySet()
            }
            is TransposeScope.Selection -> {
                require(scope.eventIds.isNotEmpty()) { "Selecciona al menos una nota" }
                // Copy validates IDs, single-voice scope and complete tie chains.
                ScoreSelection.copy(score, scope.eventIds)
                selectedPartIds = emptySet()
                selectedEventIds = scope.eventIds
            }
            TransposeScope.EntireScore -> error("La obra completa sigue otro recorrido")
        }
        val offset = request.signedSemitones
        // Use the same diatonic interval across *all* selected measures, including
        // a modulation crossed by a sustained tie. Recomputing the spelling from
        // each measure's local key could split one tied note into two spellings.
        val spellingKey = destinationKey(score.initialKey, offset, request.enharmonicPreference)
        val diatonic = diatonicShift(score.initialKey, spellingKey, offset)
        var affectedNotes = 0
        val rewritten = score.parts.map { part ->
            if (selectedPartIds.isNotEmpty() && part.id !in selectedPartIds) part
            else part.copy(staves = part.staves.map { staff ->
                staff.copy(measures = staff.measures.map { measure ->
                    // This virtual destination only determines spelling and is not
                    // written to the score's shared key signatures.
                    measure.copy(voices = measure.voices.map { voice ->
                        voice.copy(events = voice.events.map { event ->
                            if (event !is ScoreEvent.Note ||
                                (selectedEventIds.isNotEmpty() && event.id !in selectedEventIds)) event
                            else {
                                affectedNotes++
                                event.copy(pitches = event.pitches.map { original ->
                                    val sounding = ConcertPitch(original.concert.midi + offset)
                                    val written = spell(original.written, offset, diatonic,
                                        spellingKey, request.enharmonicPreference)
                                    require(written.chromaticMidi +
                                        (part.instrument?.transposition?.soundingMinusWritten ?: 0) == sounding.midi) {
                                        "La transposición instrumental no coincide con la altura sonora"
                                    }
                                    NotatedPitch(written, sounding)
                                })
                            }
                        })
                    })
                })
            })
        }
        require(affectedNotes > 0) { "No hay notas que transponer en el ámbito elegido" }
        if (offset == 0) return score
        val result = score.copy(parts = rewritten,
            modifiedAtEpochMs = maxOf(atEpochMs, score.modifiedAtEpochMs))
        ScoreValidator.requireValid(result)
        return result
    }
}

data class TransposeScore(val request: TransposeRequest, val atEpochMs: Long) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument = ScoreTransposer.apply(current, request, atEpochMs)
}
