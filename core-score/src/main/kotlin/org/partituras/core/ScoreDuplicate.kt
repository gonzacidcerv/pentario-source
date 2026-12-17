package org.partituras.core

import java.util.UUID

/** Duplicate an entire score with independent stable IDs and preserved music. */
fun ScoreDocument.duplicate(
    nowMs: Long = System.currentTimeMillis(),
    idFactory: () -> String = { UUID.randomUUID().toString() },
    addCopySuffix: Boolean = true
): ScoreDocument {
    val newParts = parts.map { part ->
        val newStaves = part.staves.map { staff ->
            val newMeasures = staff.measures.map { measure ->
                val newVoices = measure.voices.map { voice ->
                    val newEvents = voice.events.map { event ->
                        when (event) {
                            is ScoreEvent.Note -> event.copy(id = idFactory())
                            is ScoreEvent.Rest -> event.copy(id = idFactory())
                        }
                    }
                    voice.copy(id = idFactory(), events = newEvents)
                }
                measure.copy(id = idFactory(), voices = newVoices)
            }
            staff.copy(id = idFactory(), measures = newMeasures)
        }
        part.copy(id = idFactory(), staves = newStaves)
    }
    val copied = copy(
        id = idFactory(), title = if (addCopySuffix) "$title (copia)" else title, createdAtEpochMs = nowMs,
        modifiedAtEpochMs = nowMs, parts = newParts
    )
    ScoreValidator.requireValid(copied)
    return copied
}
