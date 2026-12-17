package org.partituras.app

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.partituras.app.audio.OfflinePiano
import org.partituras.app.data.LocalScoresStore
import org.partituras.app.data.ScoreJson
import org.partituras.core.*
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.ConcurrentHashMap
import java.io.IOException

enum class ScoreSort { LAST_EDITED, TITLE }

data class CreateScoreOptions(
    val title: String,
    val meter: Meter,
    val key: KeySignature,
    val bpm: Int,
    val clef: Clef,
    val instrument: InstrumentAssignment?
)

data class ScoreScreenState(
    val documents: List<ScoreDocument> = emptyList(),
    val activeScore: ScoreDocument? = null,
    val sort: ScoreSort = ScoreSort.LAST_EDITED,
    val busy: Boolean = true,
    val isSaving: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isPlaying: Boolean = false,
    val isPaused: Boolean = false,
    val playbackVolume: Float = 1f,
    val useRecordedSounds: Boolean = true,
    /** Transient rehearsal controls; do not modify or persist the musical document. */
    val metronomeEnabled: Boolean = false,
    val loopRange: IntRange? = null,
    val playSeconds: Double = 0.0,
    val playMeasure: Int = 1,
    val playQuarterOffset: Double = 0.0,
    val playingEventIds: Set<String> = emptySet(),
    val message: String? = null,
    val midiPreview: MidiPreview? = null,
    val musicXmlPreview: MusicXmlPreview? = null
)

class ScoreViewModel(application: Application) : AndroidViewModel(application) {
    private val store = LocalScoresStore(application)
    private val player = OfflinePiano {
        application.assets.open("soundbank/pentario-samples-v1.psb").use { it.readBytes() }
    }
    private val audioPreferences = application.getSharedPreferences("pentario_audio", 0)
    private val mutable = MutableStateFlow(ScoreScreenState())
    val state = mutable.asStateFlow()

    private var history: ScoreHistory? = null
    private val saveLock = Mutex()
    // Separate revisions avoid dropping an earlier score save when another score is opened.
    private val revisions = ConcurrentHashMap<String, AtomicLong>()
    private val deletedIds = ConcurrentHashMap.newKeySet<String>()
    private var playJob: Job? = null
    private var previewJob: Job? = null
    private var resumeAtSeconds = 0.0
    /** Never persisted until user accepts the preview. */
    private var pendingMidiBytes: ByteArray? = null
    /** A validated MusicXML result; no persistent file until confirmed. */
    private var pendingMusicXml: MusicXmlImportResult? = null

    init {
        val recorded = audioPreferences.getBoolean("sampled_instruments", true)
        player.useRecordedSounds = recorded
        mutable.update { it.copy(useRecordedSounds = recorded) }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            mutable.update { it.copy(busy = true) }
            try {
                val result = withContext(Dispatchers.IO) { store.scan() }
                mutable.update { current ->
                    current.copy(documents = result.scores, busy = false,
                        message = when {
                            result.unreadableCount > 0 || result.recoveredCount > 0 ->
                                "Almacenamiento: ${result.recoveredCount} partitura(s) recuperada(s) desde " +
                                "una copia anterior; ${result.unreadableCount} archivo(s) ilegible(s) " +
                                "conservado(s). Comprueba los últimos cambios y exporta una copia."
                            else -> current.message
                        })
                }
            } catch (e: Exception) { showError(e) }
        }
    }

    /** Storage Access Framework: no global file or Internet permissions. */
    fun importNative(uri: Uri) {
        viewModelScope.launch {
            mutable.update { it.copy(busy = true) }
            try {
                val docs = withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    val bytes = resolver.openInputStream(uri)?.use { input ->
                        BoundedStreams.read(input, 10 * 1024 * 1024)
                    } ?: throw IOException("No se puede abrir el archivo seleccionado")
                    // Validate the entire document before creating any file. Always regenerate IDs,
                    // so restoring a backup NEVER overwrites an existing composition.
                    val parsed = ScoreJson.decode(bytes.toString(Charsets.UTF_8))
                    val imported = parsed.duplicate(addCopySuffix = false)
                    saveLock.withLock {
                        store.save(imported)
                        store.scan().scores
                    }
                }
                mutable.update { it.copy(documents = docs, busy = false,
                    message = "Partitura importada correctamente (como documento independiente).") }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showError(e) }
        }
    }

    /** Inspect .mid through SAF; malformed input must never modify an existing score. */
    fun inspectMidi(uri: Uri) {
        if (state.value.busy) return
        viewModelScope.launch {
            mutable.update { it.copy(busy = true, midiPreview = null) }
            pendingMidiBytes = null
            try {
                val (bytes, preview) = withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    val title = runCatching {
                        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }
                    }.getOrNull() ?: "MIDI importado.mid"
                    val midi = resolver.openInputStream(uri)?.use { input ->
                        BoundedStreams.read(input, MidiImporter.MAX_FILE_BYTES)
                    } ?: throw IOException("No se puede leer el MIDI seleccionado")
                    midi to MidiImporter.preview(midi, title)
                }
                pendingMidiBytes = bytes
                mutable.update { it.copy(busy = false, midiPreview = preview) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showError(e) }
        }
    }

    fun cancelMidiImport() {
        pendingMidiBytes = null
        mutable.update { it.copy(midiPreview = null) }
    }

    /** Converts and saves a NEW independent document only after successful full validation. */
    fun confirmMidiImport(quantization: MidiQuantization, title: String) {
        val data = pendingMidiBytes ?: return
        if (state.value.busy || state.value.midiPreview == null) return
        viewModelScope.launch {
            mutable.update { it.copy(busy = true) }
            try {
                val (imported, documents) = withContext(Dispatchers.IO) {
                    val result = MidiImporter.import(data, title, quantization)
                    val saved = saveLock.withLock {
                        store.save(result.score)
                        store.scan().scores
                    }
                    result to saved
                }
                pendingMidiBytes = null
                mutable.update { it.copy(documents = documents, midiPreview = null, busy = false,
                    message = "MIDI importado: ${imported.score.title} · ${imported.warnings.size} aviso(s).") }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showError(e) }
        }
    }

    /** MusicXML partwise / compressed MXL preview, with no change to saved scores. */
    fun inspectMusicXml(uri: Uri) {
        if (state.value.busy) return
        viewModelScope.launch {
            pendingMusicXml = null
            mutable.update { it.copy(busy = true, musicXmlPreview = null) }
            try {
                val result = withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    val title = runCatching {
                        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }
                    }.getOrNull() ?: "partitura.musicxml"
                    val bytes = resolver.openInputStream(uri)?.use { input ->
                        BoundedStreams.read(input, MusicXmlImporter.MAX_FILE_BYTES)
                    } ?: throw IOException("No se puede leer el MusicXML seleccionado")
                    MusicXmlImporter.import(bytes, title)
                }
                pendingMusicXml = result
                mutable.update { it.copy(busy = false, musicXmlPreview = result.preview()) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showError(e) }
        }
    }

    fun cancelMusicXmlImport() {
        pendingMusicXml = null
        mutable.update { it.copy(musicXmlPreview = null) }
    }

    /** Saves a new document only after successful parsing and explicit confirmation. */
    fun confirmMusicXmlImport(title: String) {
        val pending = pendingMusicXml ?: return
        if (state.value.busy || state.value.musicXmlPreview == null) return
        viewModelScope.launch {
            mutable.update { it.copy(busy = true) }
            try {
                val (savedDocument, documents) = withContext(Dispatchers.IO) {
                    val renamed = pending.score.copy(title = title.trim().ifBlank { pending.score.title }.take(200))
                    ScoreValidator.requireValid(renamed)
                    val documents = saveLock.withLock {
                        store.save(renamed)
                        store.scan().scores
                    }
                    renamed to documents
                }
                pendingMusicXml = null
                mutable.update { it.copy(documents = documents, musicXmlPreview = null, busy = false,
                    message = "MusicXML importado: ${savedDocument.title} · ${pending.warnings.size} aviso(s).") }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showError(e) }
        }
    }

    /** Full off-device backup; refuses an incomplete library instead of silently omitting music. */
    fun exportLibraryBackup(uri: Uri) {
        if (state.value.busy) return
        viewModelScope.launch {
            mutable.update { it.copy(busy = true) }
            try {
                val count = withContext(Dispatchers.IO) {
                    val payload = saveLock.withLock {
                        state.value.activeScore?.let { active ->
                            if (active.id !in deletedIds) store.save(active)
                        }
                        val scan = store.scan()
                        require(scan.unreadableCount == 0) {
                            "Hay ${scan.unreadableCount} archivo(s) ilegible(s); la copia no puede ser completa"
                        }
                        val entries = scan.scores.map { score ->
                            LibraryBackupItem(score.id, ScoreJson.encode(score).toByteArray(Charsets.UTF_8))
                        }
                        LibraryBackupArchive.pack(entries) to entries.size
                    }
                    val resolver = getApplication<Application>().contentResolver
                    (resolver.openOutputStream(uri, "wt")
                        ?: throw IOException("No se puede crear el archivo seleccionado")).use { stream ->
                        stream.write(payload.first)
                        stream.flush()
                    }
                    payload.second
                }
                mutable.update { it.copy(busy = false,
                    message = "Copia de biblioteca guardada: $count partitura(s). Conserva el ZIP fuera del telefono.") }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showError(e) }
        }
    }

    /** Validates every file before writing; restores only scores not already present. */
    fun importLibraryBackup(uri: Uri) {
        if (state.value.busy) return
        viewModelScope.launch {
            mutable.update { it.copy(busy = true) }
            try {
                val documents = withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    val bytes = resolver.openInputStream(uri)?.use { input ->
                        BoundedStreams.read(input, LibraryBackupArchive.MAX_ARCHIVE_BYTES)
                    } ?: throw IOException("No se puede abrir la copia de biblioteca")
                    // Validate the ENTIRE archive before any file is created.
                    val decoded = LibraryBackupArchive.unpack(bytes).map { entry ->
                        val parsed = ScoreJson.decode(entry.json.toString(Charsets.UTF_8))
                        require(parsed.id == entry.id) { "El identificador de una partitura no coincide con su copia" }
                        parsed
                    }
                    saveLock.withLock {
                        // Compare musical content, ignoring regenerated UUIDs and timestamps.
                        // A previous import of this ZIP must not create another copy.
                        val existing = store.scan().scores
                        val active = state.value.activeScore
                        val comparison = if (active == null || active.id in deletedIds) existing
                            else existing.filterNot { it.id == active.id } + active
                        val plan = LibraryRestorePlanner.plan(comparison, decoded)
                        val created = mutableListOf<String>()
                        try {
                            plan.newDocuments.forEach { document ->
                                // Never delete an existing document during rollback on UUID collision.
                                check(!store.contains(document.id)) { "Identificador ya existente; importacion cancelada" }
                                created.add(document.id) // include partial writes in rollback
                                store.save(document)
                            }
                        } catch (error: Exception) {
                            created.asReversed().forEach { id ->
                                runCatching { store.delete(id) }.onFailure { error.addSuppressed(it) }
                            }
                            throw error
                        }
                        store.scan().scores to plan
                    }
                }
                val plan = documents.second
                mutable.update { it.copy(busy = false, documents = documents.first,
                    message = "Biblioteca importada: ${plan.newDocuments.size} nuevas; " +
                        "${plan.skippedIdentical} identicas omitidas. Ninguna sobrescrita.") }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showError(e) }
        }
    }

    fun exportNative(document: ScoreDocument, uri: Uri) {
        exportBytes(uri, "Copia de PENTARIO guardada") { ScoreJson.encode(document).toByteArray(Charsets.UTF_8) }
    }

    fun exportMidi(document: ScoreDocument, uri: Uri) {
        exportBytes(uri, "MIDI exportado") { MidiExporter.export(document) }
    }

    fun exportMusicXml(document: ScoreDocument, uri: Uri) {
        exportBytes(uri, "MusicXML exportado") { MusicXmlExporter.export(document) }
    }

    fun exportMusicXmlCompressed(document: ScoreDocument, uri: Uri) {
        exportBytes(uri, "MusicXML comprimido (MXL) exportado") { MusicXmlExporter.exportCompressed(document) }
    }

    /** Vector PDF: render off the UI thread, then write through the Android file picker. */
    fun exportPdf(document: ScoreDocument, options: ScorePrintOptions, uri: Uri) {
        exportBytes(uri, "PDF exportado") {
            org.partituras.app.pdf.PdfScoreExporter.export(document, options)
        }
    }

    private fun exportBytes(uri: Uri, success: String, generate: () -> ByteArray) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val bytes = generate()
                    val resolver = getApplication<Application>().contentResolver
                    (resolver.openOutputStream(uri, "wt")
                        ?: throw IOException("No se puede crear el archivo seleccionado")).use {
                        it.write(bytes)
                        it.flush()
                    }
                }
                mutable.update { it.copy(message = success) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { showError(e) }
        }
    }

    fun setSort(sort: ScoreSort) { mutable.update { it.copy(sort = sort) } }
    fun dismissMessage() { mutable.update { it.copy(message = null) } }

    fun closeEditor() {
        stopPlayback()
        history = null
        mutable.update { it.copy(activeScore = null, canUndo = false, canRedo = false) }
    }

    fun create(options: CreateScoreOptions) {
        viewModelScope.launch {
            mutable.update { it.copy(busy = true) }
            try {
                val result = withContext(Dispatchers.IO) {
                    val created = ScoreFactory.empty(
                        title = options.title, meter = options.meter, key = options.key,
                        bpm = options.bpm, clef = options.clef, instrument = options.instrument
                    )
                    store.save(created)
                    created to store.scan()
                }
                activate(result.first)
                mutable.update { it.copy(busy = false, documents = result.second.scores) }
            } catch (e: Exception) { showError(e) }
        }
    }

    fun open(id: String) {
        viewModelScope.launch {
            mutable.update { it.copy(busy = true) }
            try {
                // Keep recently edited music even if the latest async save is still running.
                val cached = state.value.documents.firstOrNull { it.id == id }
                val document = cached ?: withContext(Dispatchers.IO) { store.open(id) }
                activate(document)
                mutable.update { it.copy(busy = false) }
            } catch (e: Exception) { showError(e) }
        }
    }

    private fun activate(document: ScoreDocument) {
        stopPlayback()
        history = ScoreHistory(document)
        mutable.update { it.copy(activeScore = document, canUndo = false, canRedo = false,
            loopRange = null,
            isSaving = false, isPlaying = false, playSeconds = 0.0, playMeasure = 1,
            playQuarterOffset = 0.0, playingEventIds = emptySet()) }
    }

    fun rename(id: String, title: String) {
        if (state.value.activeScore?.id == id && history != null) {
            edit(RenameScore(title, System.currentTimeMillis()))
            return
        }
        viewModelScope.launch {
            mutable.update { it.copy(busy = true) }
            try {
                val cached = state.value.documents.firstOrNull { it.id == id }
                val documents = withContext(Dispatchers.IO) {
                    saveLock.withLock {
                        revisions.computeIfAbsent(id) { AtomicLong(0) }.incrementAndGet()
                        val current = cached ?: store.open(id)
                        store.save(RenameScore(title, System.currentTimeMillis()).apply(current))
                        store.scan().scores
                    }
                }
                mutable.update { it.copy(busy = false, documents = documents) }
            } catch (e: Exception) { showError(e) }
        }
    }

    fun duplicate(id: String) {
        viewModelScope.launch {
            mutable.update { it.copy(busy = true) }
            try {
                val source = state.value.documents.firstOrNull { it.id == id }
                val documents = withContext(Dispatchers.IO) {
                    saveLock.withLock {
                        store.save((source ?: store.open(id)).duplicate())
                        store.scan().scores
                    }
                }
                mutable.update { it.copy(busy = false, documents = documents) }
            } catch (e: Exception) { showError(e) }
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            mutable.update { it.copy(busy = true) }
            try {
                // Lock ordering is shared with background autosave; do not resurrect deleted files.
                deletedIds.add(id)
                val documents = withContext(Dispatchers.IO) {
                    saveLock.withLock {
                        store.delete(id)
                        store.scan().scores
                    }
                }
                if (state.value.activeScore?.id == id) { stopPlayback(); history = null }
                mutable.update { previous -> previous.copy(
                    busy = false, documents = documents,
                    activeScore = previous.activeScore?.takeUnless { it.id == id }
                ) }
            } catch (e: Exception) { deletedIds.remove(id); showError(e) }
        }
    }

    /** Part and staff management shares the same undo/redo history as note editing. */
    fun addPart(name: String, clef: Clef) = edit(AddPart(name, clef, System.currentTimeMillis()))
    fun renamePart(partId: String, name: String) = edit(RenamePart(partId, name, System.currentTimeMillis()))
    fun setPartTimbre(partId: String, name: String?, program: Int?) {
        // Never allow an older audition to overlap the newly selected sound.
        previewJob?.cancel()
        edit(SetPartTimbre(partId, name, program, System.currentTimeMillis()))
    }
    fun addStaff(partId: String, clef: Clef) = edit(AddStaff(partId, clef, System.currentTimeMillis()))
    fun changeStaffClef(staffId: String, clef: Clef) = edit(ChangeStaffClef(staffId, clef, System.currentTimeMillis()))
    fun removeEmptyPart(partId: String) = edit(RemoveEmptyPart(partId, System.currentTimeMillis()))
    fun removeEmptyStaff(staffId: String) = edit(RemoveEmptyStaff(staffId, System.currentTimeMillis()))

    fun enableSecondVoice(staffId: String? = null) = edit(
        EnableSecondVoice(System.currentTimeMillis(), staffId = staffId)
    )

    fun addNote(written: WrittenPitch, duration: Fraction, voiceNumber: Int = 1,
                staffId: String? = null) = edit(
        AppendToVoice(voiceNumber, listOf(written), duration, System.currentTimeMillis(), staffId = staffId)
    )

    fun addChord(pitches: List<WrittenPitch>, duration: Fraction, voiceNumber: Int = 1,
                 staffId: String? = null) = edit(
        AppendToVoice(voiceNumber, pitches, duration, System.currentTimeMillis(), staffId = staffId)
    )

    fun addRest(duration: Fraction, voiceNumber: Int = 1, staffId: String? = null) = edit(
        AppendToVoice(voiceNumber, emptyList(), duration, System.currentTimeMillis(), staffId = staffId)
    )

    fun insertAt(measure: Int, offset: Fraction, pitches: List<WrittenPitch>, duration: Fraction,
                 voiceNumber: Int = 1, staffId: String? = null) = edit(
        InsertAtGap(measure, offset, pitches, duration, System.currentTimeMillis(),
            voiceNumber = voiceNumber, staffId = staffId)
    )

    fun replaceNote(eventId: String, pitch: WrittenPitch) = edit(
        ReplaceMusic(eventId, listOf(pitch), System.currentTimeMillis())
    )

    /** Edits only the tapped head, including one head of a chord or tied phrase. */
    fun changeSinglePitch(eventId: String, pitchIndex: Int, pitch: WrittenPitch) = edit(
        ChangeSinglePitch(eventId, pitchIndex, pitch, System.currentTimeMillis())
    )

    fun eraseSinglePitch(eventId: String, pitchIndex: Int) = edit(
        EraseSinglePitch(eventId, pitchIndex, System.currentTimeMillis())
    )

    fun removeRest(eventId: String) = edit(RemoveRest(eventId, System.currentTimeMillis()))

    fun fillRest(eventId: String, pitch: WrittenPitch, duration: Fraction) = edit(
        FillRestWithNote(eventId, listOf(pitch), duration, System.currentTimeMillis())
    )

    fun changeDuration(eventId: String, duration: Fraction) = edit(
        ChangeEventDuration(eventId, duration, System.currentTimeMillis())
    )

    /** Toggle a prolongation tie between adjacent equal-pitch notes, undoably. */
    fun toggleTieWithNext(eventId: String) = edit(
        ToggleTieWithNext(eventId, System.currentTimeMillis())
    )

    /** Write the same pitch with the chosen rhythm and tie it in ONE undo step.
     * Returns the final linked head for convenient repeated continuations.
     */
    fun appendTiedContinuation(eventId: String, duration: Fraction): String? {
        val before = state.value.activeScore ?: return null
        edit(AppendTiedContinuation(eventId, duration, System.currentTimeMillis()))
        val after = state.value.activeScore ?: return null
        return if (after !== before) ScoreTieEditing.chainTip(after, eventId) else null
    }

    fun cycleEnharmonic(eventId: String, pitchIndex: Int = 0) {
        val event = state.value.activeScore?.parts?.asSequence()
            ?.flatMap { it.staves.asSequence() }
            ?.flatMap { it.measures.asSequence() }
            ?.flatMap { it.voices.asSequence() }
            ?.flatMap { it.events.asSequence() }
            ?.firstOrNull { it.id == eventId } as? ScoreEvent.Note ?: return
        val pitch = event.pitches.getOrNull(pitchIndex)?.written ?: return
        val alternative = Enharmonics.alternatives(pitch).firstOrNull() ?: return
        edit(ChangeSinglePitch(eventId, pitchIndex, alternative, System.currentTimeMillis()))
    }

    /** Paste is one atomic command; edit() reports overlap errors and keeps the score unchanged. */
    fun pasteExcerpt(excerpt: ScoreExcerpt, measure: Int, offset: Fraction,
                     voiceNumber: Int, staffId: String?) = edit(
        PasteExcerpt(excerpt, measure, offset, voiceNumber, System.currentTimeMillis(), staffId)
    )

    /** Bulk erase is also one undo/redo step; partial tied phrases are rejected. */
    fun eraseSelected(ids: Set<String>) = edit(EraseSelectedEvents(ids, System.currentTimeMillis()))

    fun erase(eventId: String) = edit(EraseMusic(eventId, System.currentTimeMillis()))
    fun changeExpression(eventId: String, articulations: Set<NoteArticulation>,
                         dynamic: DynamicMark?) = edit(ChangeNoteExpression(
        eventId, articulations, dynamic, System.currentTimeMillis()))
    fun upsertRepeat(section: RepeatSection, replaceStart: Int? = null) = edit(
        UpsertRepeat(section, System.currentTimeMillis(), replaceStart)
    )
    fun removeRepeat(startMeasure: Int) = edit(RemoveRepeat(startMeasure, System.currentTimeMillis()))
    fun changeMeterAt(measure: Int, meter: Meter) = edit(ChangeMeterAt(measure, meter, System.currentTimeMillis()))
    fun changePickupLength(length: Fraction?) = edit(ChangePickupLength(length, System.currentTimeMillis()))
    fun changeStaffClefAt(staffId: String, measure: Int, clef: Clef) = edit(
        ChangeStaffClefAt(staffId, measure, clef, System.currentTimeMillis()))
    fun changeTempoAt(measure: Int, bpm: Int) = edit(ChangeTempoAt(measure, bpm, System.currentTimeMillis()))
    fun changeKeyOnly(key: KeySignature) = edit(ChangeKeyOnly(key, System.currentTimeMillis()))
    fun normalizeSpelling() = edit(NormalizeWrittenSpellings(System.currentTimeMillis()))
    fun changeTempo(bpm: Int) = edit(ChangeTempo(bpm, System.currentTimeMillis()))
    fun transpose(request: TransposeRequest) = edit(TransposeScore(request, System.currentTimeMillis()))

    private fun edit(command: ScoreCommand) {
        val currentHistory = history ?: return
        try {
            val old = currentHistory.current
            val changed = currentHistory.execute(command)
            if (changed != old) {
                stopPlayback()
                publish(changed, currentHistory)
                queueSave(changed)
            }
        } catch (e: Exception) { showError(e) }
    }

    fun undo() = restoreHistory { undo() }
    fun redo() = restoreHistory { redo() }

    private fun restoreHistory(action: ScoreHistory.() -> ScoreDocument) {
        val currentHistory = history ?: return
        val old = currentHistory.current
        val changed = currentHistory.action()
        if (old != changed) {
            stopPlayback()
            publish(changed, currentHistory)
            queueSave(changed)
        }
    }

    private fun publish(document: ScoreDocument, currentHistory: ScoreHistory) {
        mutable.update { state -> state.copy(
            activeScore = document, canUndo = currentHistory.canUndo, canRedo = currentHistory.canRedo,
            documents = state.documents.map { if (it.id == document.id) document else it }
        ) }
    }

    private fun queueSave(document: ScoreDocument) {
        val counter = revisions.computeIfAbsent(document.id) { AtomicLong(0) }
        val currentRevision = counter.incrementAndGet()
        mutable.update { it.copy(isSaving = true) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                saveLock.withLock {
                    if (currentRevision != counter.get() || document.id in deletedIds) return@withLock
                    store.save(document)
                    withContext(Dispatchers.Main) {
                        if (currentRevision == counter.get() && state.value.activeScore?.id == document.id) {
                            mutable.update { it.copy(isSaving = false) }
                        }
                    }
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    if (currentRevision == counter.get() && state.value.activeScore?.id == document.id) {
                        mutable.update { it.copy(isSaving = true) }
                        showError(e)
                    }
                }
            }
        }
    }

    fun preview(written: WrittenPitch, staffId: String? = null) {
        val current = state.value.activeScore ?: return
        val transposition = ScoreStaffTargets.part(current, staffId).instrument?.transposition
            ?: InstrumentTransposition()
        try {
            val concert = NotatedPitch.fromWritten(written, transposition).concert.midi
            previewJob?.cancel()
            previewJob = viewModelScope.launch(Dispatchers.IO) {
                try { player.preview(concert,
                    ScoreStaffTargets.part(current, staffId).instrument?.gmProgramZeroBased ?: 0) } catch (_: CancellationException) { }
                catch (_: Exception) { /* Editing must work without an available audio device. */ }
            }
        } catch (e: Exception) { showError(e) }
    }

    /** Audition the actual selected sound before committing a part's timbre.
     * Two short notes in a natural register reveal attack, body and release.
     * The preview does not edit the score or the stored instrument assignment.
     */
    fun previewTimbre(gmProgramZeroBased: Int) {
        if (gmProgramZeroBased !in 0..127) return
        if (state.value.isPlaying) stopPlayback()
        previewJob?.cancel()
        previewJob = viewModelScope.launch(Dispatchers.IO) {
            val audition = InstrumentAudition.planFor(gmProgramZeroBased)
            try { player.play(audition) { } }
            catch (_: CancellationException) { }
            catch (_: Exception) { /* Editing must remain available without sound output. */ }
        }
    }

    /** Closing the timbre picker must stop a pending audition too. */
    fun stopTimbrePreview() {
        previewJob?.cancel()
        previewJob = null
    }

    /** Select sampled instruments or the previous ultralight synthesizer.
     * Local rehearsal preference; the musical document is never modified.
     */
    fun setRecordedSounds(enabled: Boolean) {
        stopTimbrePreview()
        if (state.value.isPlaying) stopPlayback()
        player.useRecordedSounds = enabled
        audioPreferences.edit().putBoolean("sampled_instruments", enabled).apply()
        mutable.update { it.copy(useRecordedSounds = enabled) }
    }

    fun setPlaybackVolume(value: Float) {
        val gain = value.coerceIn(0f, 1f)
        player.outputGain = gain
        mutable.update { it.copy(playbackVolume = gain) }
    }

    fun setMetronomeEnabled(enabled: Boolean) {
        if (state.value.metronomeEnabled == enabled) return
        stopPlayback()
        mutable.update { it.copy(metronomeEnabled = enabled) }
    }

    /** null means ordinary non-looped playback. An active loop includes both bounds. */
    fun setLoopRange(startMeasure: Int?, endMeasure: Int?) {
        val document = state.value.activeScore ?: return
        val range = if (startMeasure == null && endMeasure == null) null else {
            require(startMeasure != null && endMeasure != null)
            val last = ScoreSystems.measureNumbers(document).lastOrNull() ?: 1
            require(startMeasure in 1..last && endMeasure in startMeasure..last) {
                "El intervalo del bucle está fuera de la partitura"
            }
            startMeasure..endMeasure
        }
        stopPlayback()
        mutable.update { it.copy(loopRange = range) }
    }

    /** A note/empty-space tap can position playback within a bar, even in old measures. */
    fun playFromPosition(measureNumber: Int, quarterOffset: Fraction = Fraction.ZERO) {
        val score = state.value.activeScore ?: return
        try {
            val controls = state.value
            val plan = ScorePlayback.plan(score, controls.loopRange, controls.metronomeEnabled)
            val start = ScorePlayback.secondsAt(score, plan, measureNumber, quarterOffset)
            stopPlayback()
            resumeAtSeconds = start
            playPause()
        } catch (e: Exception) { showError(e) }
    }

    fun playPause() {
        val document = state.value.activeScore ?: return
        if (state.value.isPlaying) {
            resumeAtSeconds = state.value.playSeconds
            playJob?.cancel()
            playJob = null
            mutable.update { it.copy(isPlaying = false, isPaused = true, playingEventIds = emptySet()) }
            return
        }
        // A timbre audition must not remain audible underneath full score playback.
        previewJob?.cancel()
        try {
            val controls = state.value
            val plan = ScorePlayback.plan(document, controls.loopRange, controls.metronomeEnabled)
            if (resumeAtSeconds >= plan.totalSeconds) resumeAtSeconds = 0.0
            val start = resumeAtSeconds
            val startingFocus = ScorePlaybackFocus.at(document, plan, start)
            mutable.update { it.copy(isPlaying = true, isPaused = false,
                playSeconds = start, playMeasure = startingFocus.measureNumber,
                playQuarterOffset = startingFocus.quarterOffset,
                playingEventIds = startingFocus.soundingEventIds) }
            playJob = viewModelScope.launch(Dispatchers.IO) {
                try {
                    var firstPass = true
                    while (true) {
                        player.play(plan, if (firstPass) start else 0.0) { second ->
                            withContext(Dispatchers.Main) {
                                resumeAtSeconds = second
                                val focus = ScorePlaybackFocus.at(document, plan, second)
                                mutable.update { it.copy(playSeconds = second,
                                    playMeasure = focus.measureNumber,
                                    playQuarterOffset = focus.quarterOffset,
                                    playingEventIds = focus.soundingEventIds) }
                            }
                        }
                        if (controls.loopRange == null) break
                        // Reopen the audio track only when the previous pass has drained.
                        // A pause/stop cancellation breaks the loop at the next suspension.
                        firstPass = false
                        withContext(Dispatchers.Main) {
                            resumeAtSeconds = 0.0
                            val focus = ScorePlaybackFocus.at(document, plan, 0.0)
                            mutable.update { it.copy(playSeconds = 0.0,
                                playMeasure = focus.measureNumber,
                                playQuarterOffset = focus.quarterOffset,
                                playingEventIds = focus.soundingEventIds) }
                        }
                    }
                    withContext(Dispatchers.Main) {
                        resumeAtSeconds = 0.0
                        mutable.update { it.copy(isPlaying = false, isPaused = false,
                            playSeconds = 0.0, playMeasure = 1, playQuarterOffset = 0.0,
                            playingEventIds = emptySet()) }
                    }
                } catch (_: CancellationException) {
                    // Pause/stop cancelled playback deliberately.
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) { showError(e); stopPlayback() }
                }
            }
        } catch (e: Exception) { showError(e) }
    }

    fun stopPlayback() {
        playJob?.cancel()
        playJob = null
        resumeAtSeconds = 0.0
        mutable.update { it.copy(isPlaying = false, isPaused = false, playSeconds = 0.0,
            playMeasure = 1, playQuarterOffset = 0.0, playingEventIds = emptySet()) }
    }

    private fun showError(e: Exception) {
        mutable.update { it.copy(busy = false,
            message = "No se pudo completar la operación: ${e.message ?: "error desconocido"}") }
    }

    override fun onCleared() {
        playJob?.cancel()
        previewJob?.cancel()
        super.onCleared()
    }
}
