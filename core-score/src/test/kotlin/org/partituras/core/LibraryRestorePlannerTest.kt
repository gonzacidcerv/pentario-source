package org.partituras.core

import org.junit.Assert.*
import org.junit.Test

class LibraryRestorePlannerTest {
    private val source = ScoreFactory.empty(title = "Sonia", nowMs = 100L)

    @Test fun importingAlreadyExistingScoreCreatesNoCopies() {
        val result = LibraryRestorePlanner.plan(listOf(source), listOf(source), nowMs = 1000L)
        assertEquals(0, result.newDocuments.size)
        assertEquals(1, result.skippedIdentical)
    }

    @Test fun importedCopyWithDifferentIdsAndTimestampsIsAlsoIdentical() {
        val previousImport = source.duplicate(nowMs = 5000L, addCopySuffix = false)
        assertNotEquals(source.id, previousImport.id)
        assertNotEquals(source.parts[0].id, previousImport.parts[0].id)
        val result = LibraryRestorePlanner.plan(listOf(previousImport), listOf(source), nowMs = 6000L)
        assertEquals(0, result.newDocuments.size)
        assertEquals(1, result.skippedIdentical)
    }

    @Test fun importingBackupTwiceIsIdempotent() {
        val first = LibraryRestorePlanner.plan(emptyList(), listOf(source))
        assertEquals(1, first.newDocuments.size)
        assertEquals(0, first.skippedIdentical)
        val second = LibraryRestorePlanner.plan(first.newDocuments, listOf(source))
        assertTrue(second.newDocuments.isEmpty())
        assertEquals(1, second.skippedIdentical)
    }

    @Test fun identicalScoresRepeatedWithinArchiveAreOnlyRestoredOnce() {
        val result = LibraryRestorePlanner.plan(emptyList(),
            listOf(source, source.duplicate(nowMs = 200L, addCopySuffix = false)))
        assertEquals(1, result.newDocuments.size)
        assertEquals(1, result.skippedIdentical)
    }

    @Test fun changedMusicWithSameTitleAndOriginalIdIsPreservedSeparately() {
        val changed = source.copy(initialTempoBpm = 166, modifiedAtEpochMs = 777L)
        val result = LibraryRestorePlanner.plan(listOf(source), listOf(changed), nowMs = 2000L)
        assertEquals(1, result.newDocuments.size)
        assertEquals(0, result.skippedIdentical)
        assertEquals(166, result.newDocuments.single().initialTempoBpm)
        assertNotEquals(source.id, result.newDocuments.single().id)
        assertEquals("Sonia", result.newDocuments.single().title)
    }

    @Test fun sameMusicWithDifferentTitleRemainsIntentionallyDistinct() {
        val renamed = source.copy(title = "Sonia revisada")
        val result = LibraryRestorePlanner.plan(listOf(source), listOf(renamed))
        assertEquals(1, result.newDocuments.size)
        assertEquals(0, result.skippedIdentical)
    }

    @Test fun changedNoteIsNotConfusedWithDuplicate() {
        val note = ScoreEvent.Note(
            id = java.util.UUID.randomUUID().toString(), at = Fraction.ZERO,
            duration = Fraction.ONE,
            pitches = listOf(NotatedPitch(WrittenPitch(SpelledPitchClass(NoteStep.C, 0), 4), ConcertPitch(60)))
        )
        val part = source.parts.single()
        val staff = part.staves.single()
        val measure = staff.measures.single()
        val voice = measure.voices.single()
        val withNote = source.copy(parts = listOf(part.copy(staves = listOf(staff.copy(
            measures = listOf(measure.copy(voices = listOf(voice.copy(events = listOf(note)))))
        )))))
        ScoreValidator.requireValid(withNote)
        val result = LibraryRestorePlanner.plan(listOf(source), listOf(withNote))
        assertEquals(1, result.newDocuments.size)
    }
}
