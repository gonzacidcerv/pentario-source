package org.partituras.core

/**
 * Opt-in repair for scores created with the old always-sharp piano. Musical
 * pitches, note IDs, rhythms, voices, expression and sound are never changed.
 * This is intentionally a separate command: changing a key signature by itself
 * still means changing ONLY the key signature.
 *
 * Ties are respelled as a single chain so the continuation has exactly the
 * same spelling and a pre-existing tie remains valid.
 */
data class NormalizeWrittenSpellings(val atEpochMs: Long,
                                     val preference: EnharmonicPreference = EnharmonicPreference.AUTOMATIC) : ScoreCommand {
    override fun apply(current: ScoreDocument): ScoreDocument {
        val parts = current.parts.map { part ->
            part.copy(staves = part.staves.map { staff ->
                // The same voice may continue a tie in the next measure.
                val pendingTie = mutableMapOf<Int, List<NotatedPitch>>()
                staff.copy(measures = staff.measures.map { measure ->
                    val key = ScoreEditing.keyAt(current, measure.number)
                    measure.copy(voices = measure.voices.map { voice ->
                        voice.copy(events = voice.events.map { event ->
                            if (event !is ScoreEvent.Note) return@map event
                            val oldTie = if (event.tiedFromPrevious) pendingTie[voice.number] else null
                            val rewritten = if (oldTie != null && oldTie.map { it.concert } == event.pitches.map { it.concert }) {
                                oldTie
                            } else {
                                event.pitches.map { p ->
                                    val newWritten = ContextualSpelling.forMidi(p.written.chromaticMidi, key, preference)
                                    p.copy(written = newWritten)
                                }
                            }
                            if (event.tiedToNext) pendingTie[voice.number] = rewritten
                            else pendingTie.remove(voice.number)
                            event.copy(pitches = rewritten)
                        })
                    })
                })
            })
        }
        val result = current.copy(parts = parts,
            modifiedAtEpochMs = maxOf(atEpochMs, current.modifiedAtEpochMs))
        ScoreValidator.requireValid(result)
        return result
    }
}
