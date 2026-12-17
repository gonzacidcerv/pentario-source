package org.partituras.core

import java.util.UUID

/** Idempotent library restore: identical scores are not imported twice. */
data class LibraryRestorePlan(val newDocuments: List<ScoreDocument>, val skippedIdentical: Int)

/**
 * A restore must never overwrite a local score, but neither should repeatedly
 * importing the same ZIP create unlimited duplicates. Compare complete musical
 * content and metadata, not internal UUIDs or save/creation timestamps.
 *
 * Intentionally changed content, even with an existing title or source ID,
 * remains a separate document. Existing duplicates are not removed.
 */
object LibraryRestorePlanner {
    fun plan(
        existing: List<ScoreDocument>,
        archived: List<ScoreDocument>,
        nowMs: Long = System.currentTimeMillis(),
        idFactory: () -> String = { UUID.randomUUID().toString() }
    ): LibraryRestorePlan {
        val seen = existing.mapTo(mutableSetOf(), ::contentKey)
        val newDocuments = mutableListOf<ScoreDocument>()
        var skipped = 0
        for (score in archived) {
            ScoreValidator.requireValid(score)
            if (!seen.add(contentKey(score))) {
                skipped++
            } else {
                newDocuments += score.duplicate(nowMs, idFactory, addCopySuffix = false)
            }
        }
        return LibraryRestorePlan(newDocuments, skipped)
    }

    /** Canonical structural equality, including written notes, articulations,
     * tempo, repeats, title and composer. Only generated IDs and audit timestamps
     * are ignored. This is not a lossy MIDI-derived fingerprint. */
    private fun contentKey(score: ScoreDocument): ScoreDocument = score.copy(
        id = "",
        createdAtEpochMs = 0L,
        modifiedAtEpochMs = 0L,
        parts = score.parts.map { part ->
            part.copy(
                id = "",
                staves = part.staves.map { staff ->
                    staff.copy(
                        id = "",
                        measures = staff.measures.map { measure ->
                            measure.copy(
                                id = "",
                                voices = measure.voices.map { voice ->
                                    voice.copy(
                                        id = "",
                                        events = voice.events.map { event ->
                                            when (event) {
                                                is ScoreEvent.Note -> event.copy(id = "")
                                                is ScoreEvent.Rest -> event.copy(id = "")
                                            }
                                        }
                                    )
                                }
                            )
                        }
                    )
                }
            )
        }
    )
}
