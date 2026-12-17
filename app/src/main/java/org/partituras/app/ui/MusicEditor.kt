package org.partituras.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.partituras.app.ScoreScreenState
import org.partituras.app.ScoreViewModel
import org.partituras.app.notation.ScoreGlyphs
import org.partituras.core.*
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private val PlayingRed = Color(0xFFE53935)
private data class DurationOption(val label: String, val base: Fraction,
                                  val triplet: Boolean = false)
private val durationOptions = listOf(
    DurationOption("Redonda", Fraction.of(4)),
    DurationOption("Blanca", Fraction.of(2)),
    DurationOption("Negra", Fraction.ONE),
    DurationOption("Corchea", Fraction.of(1, 2)),
    DurationOption("Semicorchea", Fraction.of(1, 4)),
    DurationOption("Fusa", Fraction.of(1, 8)),
    DurationOption("Negra 3:2", Fraction.ONE, triplet = true),
    DurationOption("Corchea 3:2", Fraction.of(1, 2), triplet = true),
    DurationOption("Semicorchea 3:2", Fraction.of(1, 4), triplet = true)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicEditor(
    score: ScoreDocument,
    state: ScoreScreenState,
    viewModel: ScoreViewModel,
    onBack: () -> Unit,
    onAbout: () -> Unit,
    onInstructions: () -> Unit,
    onRename: (String) -> Unit,
    onExportNative: () -> Unit,
    onExportMidi: () -> Unit,
    onExportMusicXml: () -> Unit,
    onExportMxl: () -> Unit,
    onExportPdf: () -> Unit
) {
    // Width-based default, not a hardcoded phone model: small windows prioritize the score.
    val config = LocalConfiguration.current
    val viewport = EditorViewport.forWindow(config.screenWidthDp, config.screenHeightDp)
    val isSplit = viewport.splitWorkspace
    val isCompact = LocalConfiguration.current.screenWidthDp < 600
    var actionsExpanded by remember(score.id, isCompact) { mutableStateOf(false) }
    var ensembleExpanded by remember(score.id, isCompact) { mutableStateOf(false) }
    var displayExpanded by remember(score.id, isCompact) { mutableStateOf(false) }
    var durationIndex by remember { mutableIntStateOf(2) }
    var dotCount by remember { mutableIntStateOf(0) }
    var chordMode by remember { mutableStateOf(false) }
    var chordPitches by remember { mutableStateOf(listOf<WrittenPitch>()) }
    var selectedStaffId by remember(score.id) { mutableStateOf<String?>(null) }
    var pendingPartCount by remember(score.id) { mutableIntStateOf(-1) }
    var pendingStaffPartId by remember(score.id) { mutableStateOf<String?>(null) }
    var pendingStaffCount by remember(score.id) { mutableIntStateOf(-1) }
    var showAddPart by remember { mutableStateOf(false) }
    var showPartTimbre by remember { mutableStateOf(false) }
    var showAddStaff by remember { mutableStateOf(false) }
    var showRenamePart by remember { mutableStateOf(false) }
    var showClef by remember { mutableStateOf(false) }
    var confirmRemoveEmpty by remember { mutableStateOf(false) }
    var selectedId by remember(score.id) { mutableStateOf<String?>(null) }
    var showExpression by remember { mutableStateOf(false) }
    var showQuickDynamics by remember(score.id) { mutableStateOf(false) }
    var focusedMeasure by remember(score.id) { mutableStateOf<Int?>(null) }
    var detailsVisible by remember(score.id) { mutableStateOf(true) }
    var confirmNormalize by remember { mutableStateOf(false) }
    var multiSelectMode by remember(score.id) { mutableStateOf(false) }
    var rangeSelectMode by remember(score.id) { mutableStateOf(false) }
    var dragRangeMode by remember(score.id) { mutableStateOf(false) }
    var directEntryMode by remember(score.id) { mutableStateOf(false) }
    var rangeStartId by remember(score.id) { mutableStateOf<String?>(null) }
    var multiFocusMeasure by remember(score.id) { mutableIntStateOf(1) }
    var multiSelectedIds by remember(score.id) { mutableStateOf<Set<String>>(emptySet()) }
    var multiSourceStaffId by remember(score.id) { mutableStateOf<String?>(null) }
    var multiSourceVoice by remember(score.id) { mutableIntStateOf(1) }
    var musicClipboard by remember(score.id) { mutableStateOf<ScoreExcerpt?>(null) }
    var clipboardStatus by remember(score.id) { mutableStateOf<String?>(null) }
    var selectedPitchIndex by remember(score.id) { mutableIntStateOf(0) }
    var selectedVoice by remember(score.id) { mutableIntStateOf(1) }
    var replaceMode by remember { mutableStateOf(false) }
    var insertionGap by remember(score.id) { mutableStateOf<EntryGap?>(null) }
    var keyboardVisible by remember(score.id, isCompact) { mutableStateOf(config.screenHeightDp >= 520 || isSplit) }
    var toolsVisible by remember(score.id, isSplit) { mutableStateOf(isSplit) }
    var mobileNoteControls by remember(score.id) { mutableStateOf(false) }
    var octaveMenu by remember(score.id) { mutableStateOf(false) }
    var pianoCentered by remember(score.id) { mutableStateOf(false) }
    val pianoScroll = rememberScrollState()
    val pianoScope = rememberCoroutineScope()
    var horizontalSpacing by remember(score.id) { mutableFloatStateOf(1f) }
    // UI-only zoom. Never serialized: does not modify rhythm, pitch or score data.
    var staffZoom by remember(score.id) { mutableFloatStateOf(1f) }
    var showAllStaves by remember(score.id) { mutableStateOf(true) }
    var showTranspose by remember { mutableStateOf(false) }
    var showKey by remember { mutableStateOf(false) }
    var showTempo by remember { mutableStateOf(false) }
    var showRepeats by remember { mutableStateOf(false) }
    var showLoopEditor by remember { mutableStateOf(false) }
    var showMeterAt by remember { mutableStateOf(false) }
    var showPickup by remember { mutableStateOf(false) }
    var showClefAt by remember { mutableStateOf(false) }
    var showTempoAt by remember { mutableStateOf(false) }
    var contextMeasure by remember(score.id) { mutableIntStateOf(1) }
    var repeatDialogMeasure by remember(score.id) { mutableIntStateOf(1) }
    var showRename by remember { mutableStateOf(false) }
    val duration = durationOptions[durationIndex].let { option ->
        if (option.triplet) NotationDurations.tripletLength(option.base)
        else NotationDurations.length(option.base, dotCount)
    }
    // Stable staff IDs survive undo/redo and autosave. Fall back safely after removing a staff.
    val selectedPart = score.parts.firstOrNull { part ->
        part.staves.any { it.id == selectedStaffId }
    } ?: score.parts.first()
    val activeStaff = selectedPart.staves.firstOrNull { it.id == selectedStaffId }
        ?: selectedPart.staves.first()
    val clef = activeStaff.clef
    val measures = activeStaff.measures
    val allStaves = ScoreSystems.staffRows(score)
    val simultaneousView = showAllStaves && allStaves.size > 1
    val displayedMeasureNumbers = if (simultaneousView) {
        ScoreSystems.measureNumbers(score).toList()
    } else measures.map { it.number }
    val hasSecondVoice = ScoreVoices.exists(score, 2, activeStaff.id)
    LaunchedEffect(score.parts.size, pendingPartCount) {
        if (pendingPartCount >= 0 && score.parts.size > pendingPartCount) {
            selectedStaffId = score.parts.last().staves.first().id
            pendingPartCount = -1
        }
    }
    LaunchedEffect(score.parts, pendingStaffPartId, pendingStaffCount) {
        val pending = score.parts.firstOrNull { it.id == pendingStaffPartId }
        if (pending != null && pendingStaffCount >= 0 && pending.staves.size > pendingStaffCount) {
            selectedStaffId = pending.staves.last().id
            pendingStaffPartId = null
            pendingStaffCount = -1
        }
    }
    val selectedEvent = measures.flatMap { measure ->
        measure.voices.firstOrNull { it.number == selectedVoice }?.events.orEmpty()
    }.firstOrNull { it.id == selectedId }
    val selectedMeasure = measures.firstOrNull { measure ->
        measure.voices.firstOrNull { it.number == selectedVoice }
            ?.events?.any { it.id == selectedId } == true
    }?.number
    val tieNeighbour = (selectedEvent as? ScoreEvent.Note)?.let { note ->
        ScoreTieEditing.neighbour(score, note.id)
    }
    val canAppendTiedNote = selectedEvent is ScoreEvent.Note &&
        ScoreTieEditing.canAppendContinuation(score, selectedEvent.id)
    val activePitchIndex = if (selectedEvent is ScoreEvent.Note) {
        selectedPitchIndex.coerceIn(0, selectedEvent.pitches.lastIndex)
    } else 0
    LaunchedEffect(selectedId, selectedEvent?.duration) {
        val notation = selectedEvent?.duration?.let(NotationDurations::ofLength)
        if (notation != null) {
            val index = durationOptions.indexOfFirst {
                it.base == notation.base && it.triplet == notation.triplet
            }
            if (index >= 0) {
                durationIndex = index
                dotCount = notation.dots
            }
        }
    }
    val cursor = ScoreEditing.nextCursor(score, selectedVoice, activeStaff.id)
    LaunchedEffect(activeStaff.id) {
        // A tap on another visible staff can select its note in one gesture.
        // Do not clear the new selection simply because its staff changed.
        if (selectedId != null && activeStaff.measures.none { measure ->
                measure.voices.any { voice -> voice.events.any { it.id == selectedId } }
            }) {
            selectedId = null
            selectedPitchIndex = 0
        }
        insertionGap = null
        if (selectedVoice == 2 && !ScoreVoices.exists(score, 2, activeStaff.id)) selectedVoice = 1
        replaceMode = false
        chordPitches = emptyList()
    }
    LaunchedEffect(hasSecondVoice) {
        if (!hasSecondVoice && selectedVoice == 2) {
            selectedVoice = 1; selectedId = null; insertionGap = null; replaceMode = false
        }
    }
    val scoreListState = rememberLazyListState()
    val density = LocalDensity.current
    // Remember the *last writing cursor*, not merely the active/selected note.
    // Switching screens or tapping an old note must not unexpectedly scroll.
    var lastWritingCursor by remember(score.id, activeStaff.id, selectedVoice) {
        mutableStateOf(cursor.measure to cursor.offset)
    }
    LaunchedEffect(score.id, activeStaff.id, selectedVoice, cursor.measure, cursor.offset,
        simultaneousView, displayedMeasureNumbers) {
        val next = cursor.measure to cursor.offset
        val moved = next != lastWritingCursor
        lastWritingCursor = next
        if (moved && !state.isPlaying) {
            // The first lazy item contains the instructions. The rest are numbered measures.
            val target = displayedMeasureNumbers.indexOf(cursor.measure)
            if (target >= 0) {
                val index = target + 1
                val layout = scoreListState.layoutInfo
                val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
                // Reveal the staff, not the whole card: a card is often taller than
                // the available viewport when the piano is open on a phone.
                val staffY = item?.offset?.plus(with(density) { 75.dp.roundToPx() })
                if (staffY == null || ScoreEditorNavigation.measureNeedsReveal(
                        staffY, layout.viewportStartOffset, layout.viewportEndOffset,
                        with(density) { 38.dp.roundToPx() }
                    )) {
                    scoreListState.animateScrollToItem(index)
                }
            }
        }
    }
    // Keep an active measure visible when playback moves beyond the current viewport.
    // No jump if it is already completely visible. Pausing/manual scrolling is allowed.
    LaunchedEffect(score.id, simultaneousView) { scoreListState.scrollToItem(0) }
    LaunchedEffect(score.id, activeStaff.id, simultaneousView, state.isPlaying, state.playMeasure) {
        if (state.isPlaying) {
            val target = displayedMeasureNumbers.indexOf(state.playMeasure)
            if (target >= 0) {
                val itemIndex = target + 1 // title/instructions occupy item 0
                val viewport = scoreListState.layoutInfo
                val targetItem = viewport.visibleItemsInfo.firstOrNull { it.index == itemIndex }
                val clipped = targetItem == null ||
                    targetItem.offset < viewport.viewportStartOffset ||
                    targetItem.offset + targetItem.size > viewport.viewportEndOffset
                if (clipped) scoreListState.animateScrollToItem(itemIndex)
            }
        }
    }
    // Any editing operation can remove or shorten the previously selected free interval.
    val activeGap = insertionGap?.takeIf { old ->
        old.voiceNumber == selectedVoice && old.staffId == activeStaff.id &&
            PositionEditing.gaps(score, old.measure, selectedVoice, activeStaff.id).contains(old)
    }
    LaunchedEffect(activeGap) { if (insertionGap != null && activeGap == null) insertionGap = null }

    // In multiple-selection mode a tap toggles the WHOLE event/chord. A selection
    // is limited to one voice/staff; clipboard data can then be pasted into another.
    fun chooseDraggedRange(staffId: String, voiceNumber: Int, startId: String, endId: String) {
        runCatching { ScoreSelection.range(score, startId, endId) }
            .onSuccess { ids ->
                selectedStaffId = staffId
                selectedVoice = voiceNumber
                multiSourceStaffId = staffId
                multiSourceVoice = voiceNumber
                multiSelectedIds = ids
                selectedId = null
                rangeStartId = null
                clipboardStatus = "Arrastre: ${ids.size} eventos seleccionados."
            }.onFailure { error ->
                clipboardStatus = error.message ?: "No se puede seleccionar el rango."
            }
    }

    fun writeTouch(staffId: String, measureNumber: Int, touch: StaffTouchTarget?) {
        if (touch == null) {
            clipboardStatus = "No hay hueco suficiente cerca del toque para la figura elegida."
            return
        }
        if (chordMode) {
            clipboardStatus = "Desactiva Acorde para escribir notas individuales con un toque."
            return
        }
        if (state.isPlaying || state.isPaused) {
            clipboardStatus = "Deten la reproducción antes de escribir en el pentagrama."
            return
        }
        selectedStaffId = staffId
        selectedId = null
        insertionGap = null
        replaceMode = false
        val validation = runCatching {
            val trial = InsertAtGap(measureNumber, touch.at, listOf(touch.pitch), duration,
                score.modifiedAtEpochMs, voiceNumber = selectedVoice, staffId = staffId).apply(score)
            ScoreValidator.requireValid(trial)
        }
        if (validation.isFailure) {
            clipboardStatus = validation.exceptionOrNull()?.message ?: "La nota no cabe en este lugar."
            return
        }
        viewModel.insertAt(measureNumber, touch.at, listOf(touch.pitch), duration, selectedVoice, staffId)
        viewModel.preview(touch.pitch, staffId)
        clipboardStatus = "Nota ${touch.pitch.pitchClass.spanishName}${touch.pitch.octave} · compás $measureNumber, pulso ${touch.at + Fraction.ONE}."
    }

    fun resumeWritingAtEnd() {
        // Clear all edit anchors before appending. A selected old bar must not trap the piano.
        focusedMeasure = null
        selectedId = null
        selectedPitchIndex = 0
        insertionGap = null
        replaceMode = false
        multiSelectMode = false
        rangeSelectMode = false
        dragRangeMode = false
        rangeStartId = null
        multiSelectedIds = emptySet()
        showQuickDynamics = false
        clipboardStatus = null
        val index = displayedMeasureNumbers.indexOf(cursor.measure)
        if (index >= 0) pianoScope.launch { scoreListState.animateScrollToItem(index + 1) }
    }

    fun focusMeasureAt(number: Int, staffId: String) {
        if (focusedMeasure == number && selectedId == null && insertionGap == null) {
            resumeWritingAtEnd()
            return
        }
        focusedMeasure = number
        selectedStaffId = staffId
        selectedId = null
        insertionGap = null
        replaceMode = false
        showQuickDynamics = false
        clipboardStatus = "Compás $number seleccionado. El piano escribe en el primer silencio o hueco disponible."
    }

    fun chooseEvent(staffId: String, voiceNumber: Int, eventId: String?, pitchIndex: Int?) {
        selectedStaffId = staffId
        selectedVoice = voiceNumber
        if (eventId != null) {
            multiFocusMeasure = ScoreStaffTargets.staff(score, staffId).measures.firstOrNull { measure ->
                measure.voices.any { voice -> voice.events.any { it.id == eventId } }
            }?.number ?: multiFocusMeasure
            focusedMeasure = multiFocusMeasure
        }
        insertionGap = null
        replaceMode = false
        showQuickDynamics = false
        if (multiSelectMode) {
            selectedId = null
            if (eventId != null && rangeSelectMode) {
                val start = rangeStartId
                if (start == null) {
                    rangeStartId = eventId
                    multiSourceStaffId = staffId
                    multiSourceVoice = voiceNumber
                    multiSelectedIds = setOf(eventId)
                    clipboardStatus = "Ahora toca la última nota del rango."
                } else {
                    runCatching { ScoreSelection.range(score, start, eventId) }
                        .onSuccess { ids ->
                            multiSelectedIds = ids
                            multiSourceStaffId = staffId
                            multiSourceVoice = voiceNumber
                            rangeStartId = null
                            rangeSelectMode = false
                            clipboardStatus = "Rango seleccionado: ${ids.size} eventos."
                        }.onFailure { error ->
                            rangeStartId = eventId
                            multiSourceStaffId = staffId
                            multiSourceVoice = voiceNumber
                            multiSelectedIds = setOf(eventId)
                            clipboardStatus = "${error.message ?: "Rango no válido"}. Elige el final del nuevo rango."
                        }
                }
            } else if (eventId != null) {
                if (multiSourceStaffId != staffId || multiSourceVoice != voiceNumber) {
                    if (multiSelectedIds.isNotEmpty()) {
                        clipboardStatus = "La seleccion multiple debe pertenecer a una sola voz y pentagrama."
                    }
                    multiSelectedIds = setOf(eventId)
                    multiSourceStaffId = staffId
                    multiSourceVoice = voiceNumber
                } else {
                    multiSelectedIds = if (eventId in multiSelectedIds)
                        multiSelectedIds - eventId else multiSelectedIds + eventId
                }
            }
        } else {
            selectedId = eventId
            selectedPitchIndex = pitchIndex ?: 0
            val tapped = ScoreStaffTargets.staff(score, staffId).measures
                .flatMap { it.voices }.flatMap { it.events }
                .firstOrNull { it.id == eventId }
            // Short tap only selects a note; long press opens dynamics.
            // Rests should be immediately editable from the piano, without
            // searching for a hidden "Convertir en nota" button.
            if (tapped is ScoreEvent.Rest) {
                replaceMode = true
                keyboardVisible = true
            }
        }
    }


    fun holdNoteForDynamics(staffId: String, voiceNumber: Int, eventId: String, pitchIndex: Int) {
        if (state.isPlaying || state.isPaused || multiSelectMode || dragRangeMode) return
        val note = ScoreStaffTargets.staff(score, staffId).measures
            .flatMap { it.voices }.flatMap { it.events }
            .firstOrNull { it.id == eventId } as? ScoreEvent.Note ?: return
        chooseEvent(staffId, voiceNumber, eventId, pitchIndex)
        showQuickDynamics = note.pitches.isNotEmpty()
    }

    fun auditionPitchDrag(staffId: String, written: WrittenPitch) {
        if (state.isPlaying || state.isPaused || multiSelectMode || dragRangeMode) return
        // The gesture layer invokes this only on a semitone transition.
        // preview cancels its predecessor so fast movements do not overlap notes.
        viewModel.preview(written, staffId)
    }

    fun finishPitchDrag(staffId: String, voiceNumber: Int, eventId: String,
                        pitchIndex: Int, written: WrittenPitch) {
        if (state.isPlaying || state.isPaused || multiSelectMode || dragRangeMode) return
        val current = ScoreStaffTargets.staff(score, staffId).measures
            .flatMap { it.voices }.flatMap { it.events }
            .firstOrNull { it.id == eventId } as? ScoreEvent.Note ?: return
        if (pitchIndex !in current.pitches.indices ||
            current.pitches[pitchIndex].written == written) return
        viewModel.changeSinglePitch(eventId, pitchIndex, written)
        chooseEvent(staffId, voiceNumber, eventId, pitchIndex)
        clipboardStatus = "Nota movida a ${written.pitchClass.spanishName}${written.octave}. Puedes deshacer el cambio."
    }


    // Five responsive work areas share exactly the same state and ViewModel commands.
    // Nothing below this line changes a score or alters note-entry semantics.
    val titleBar: @Composable () -> Unit = {
        Surface(color = Color.White, shadowElevation = 2.dp) {
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack,
                    modifier = if (isCompact) Modifier.width(40.dp) else Modifier.widthIn(min = 42.dp),
                    contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Text(if (isCompact) "‹" else "‹ Volver")
                }
                Column(Modifier.weight(1f)) {
                    Text(score.title, fontWeight = FontWeight.Bold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium, color = Ink)
                    Text(if (state.isSaving) "Guardando…" else "Guardado local",
                        style = MaterialTheme.typography.labelSmall, color = Muted)
                }
                TextButton(onClick = { toolsVisible = !toolsVisible },
                    modifier = (if (isCompact) Modifier.width(42.dp) else Modifier)
                        .semantics { contentDescription = "Mostrar u ocultar herramientas" },
                    contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text(if (isCompact) "☰" else if (toolsVisible) "☰ Cerrar" else "☰ Herramientas")
                }
                TextButton(onClick = onInstructions,
                    modifier = Modifier.width(38.dp).semantics { contentDescription = "Instrucciones" },
                    contentPadding = PaddingValues(horizontal = 4.dp)) { Text("?") }
                TextButton(onClick = viewModel::undo, enabled = state.canUndo,
                    modifier = Modifier.width(38.dp), contentPadding = PaddingValues(horizontal = 3.dp)) { Text("↶", fontSize = 23.sp) }
                TextButton(onClick = viewModel::redo, enabled = state.canRedo,
                    modifier = Modifier.width(38.dp), contentPadding = PaddingValues(horizontal = 3.dp)) { Text("↷", fontSize = 23.sp) }
            }
        }
    }

    val transportBar: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().heightIn(min = 46.dp)
                .padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            FilledTonalButton(onClick = {
                val startBar = selectedMeasure ?: focusedMeasure
                if (!state.isPlaying && !state.isPaused && startBar != null &&
                    (state.loopRange == null || startBar in state.loopRange!!)) {
                    viewModel.playFromPosition(startBar)
                } else viewModel.playPause()
            }, modifier = Modifier.height(40.dp),
                contentPadding = PaddingValues(horizontal = 10.dp)) {
                Text(if (state.isPlaying) "Ⅱ Pausa" else if (state.isPaused) "▶ Seguir" else "▶ Reproducir")
            }
            TextButton(onClick = viewModel::stopPlayback, enabled = state.isPlaying || state.isPaused,
                contentPadding = PaddingValues(horizontal = 5.dp)) { Text("■ Detener") }
            TextButton(onClick = { viewModel.setMetronomeEnabled(!state.metronomeEnabled) },
                modifier = Modifier.semantics { contentDescription = "Metrónomo" },
                contentPadding = PaddingValues(horizontal = 3.dp)) {
                Text(if (state.metronomeEnabled) "♩ ✓" else "♩")
            }
            if (focusedMeasure != null && !state.isPlaying) {
                Text("▶ Desde ${focusedMeasure}", style = MaterialTheme.typography.labelSmall,
                    color = Accent, maxLines = 1)
            }
            Spacer(Modifier.weight(1f))
            Text("${score.initialTempoBpm} BPM", style = MaterialTheme.typography.labelMedium,
                color = Ink, maxLines = 1)
        }
    }

    val settingsPanel: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("HERRAMIENTAS", style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold, color = Muted)
            TextButton(onClick = { actionsExpanded = !actionsExpanded },
                modifier = Modifier.fillMaxWidth()) { Text(if (actionsExpanded) "▴ Acciones" else "▾ Acciones") }
            if (actionsExpanded) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    SmallTool("Renombrar") { showRename = true }
                    SmallTool("Transponer") { showTranspose = true }
                    SmallTool("Cambiar armadura") { showKey = true }
                    SmallTool("Ajustar grafía a tonalidad") { confirmNormalize = true }
                    SmallTool("Tempo") { showTempo = true }
                    SmallTool("Anacrusa…") { showPickup = true }
                    SmallTool("Compás desde…") {
                        contextMeasure = selectedMeasure ?: cursor.measure
                        showMeterAt = true
                    }
                    SmallTool("Clave desde…") {
                        contextMeasure = selectedMeasure ?: cursor.measure
                        showClefAt = true
                    }
                    SmallTool("Tempo desde…") {
                        contextMeasure = selectedMeasure ?: cursor.measure
                        showTempoAt = true
                    }
                    SmallTool("|: :| · 1.ª/2.ª") {
                        repeatDialogMeasure = selectedMeasure ?: focusedMeasure ?: cursor.measure
                        showRepeats = true
                    }
                    SmallTool("Exportar copia") { onExportNative() }
                    SmallTool("Exportar MIDI") { onExportMidi() }
                    SmallTool("Exportar MusicXML") { onExportMusicXml() }
                    SmallTool("Exportar MXL") { onExportMxl() }
                    SmallTool("Exportar PDF") { onExportPdf() }
                    SmallTool("Instrucciones", onInstructions)
                    SmallTool("Acerca de", onAbout)
                }
            }
            HorizontalDivider(color = Border)
            TextButton(onClick = { ensembleExpanded = !ensembleExpanded },
                modifier = Modifier.fillMaxWidth()) { Text(if (ensembleExpanded) "▴ Partes / voces" else "▾ Partes / voces") }
        if (ensembleExpanded) {
            if (isSplit) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("PARTES", style = MaterialTheme.typography.labelSmall,
                        color = Muted, fontWeight = FontWeight.Bold)
                    score.parts.forEachIndexed { index, part ->
                        FilterChip(selected = part.id == selectedPart.id,
                            onClick = { selectedStaffId = part.staves.first().id },
                            label = { Text("${index + 1} · ${part.name}",
                                maxLines = 2, overflow = TextOverflow.Ellipsis) })
                    }
                    SmallTool("+ Parte") { showAddPart = true }
                    SmallTool("Renombrar parte") { showRenamePart = true }
                    SmallTool("Timbre: ${selectedPart.instrument?.name ?: "Piano por defecto"}") {
                        showPartTimbre = true
                    }
                    Spacer(Modifier.height(5.dp))
                    Text("PENTAGRAMAS", style = MaterialTheme.typography.labelSmall,
                        color = Muted, fontWeight = FontWeight.Bold)
                    selectedPart.staves.forEachIndexed { index, staff ->
                        FilterChip(selected = staff.id == activeStaff.id,
                            onClick = { selectedStaffId = staff.id },
                            label = { Text("${index + 1} · ${staff.clef.label}") })
                    }
                    SmallTool("+ Pentagrama") { showAddStaff = true }
                    SmallTool("Cambiar clave") { showClef = true }
                    val emptyStaff = ScoreParts.isEmpty(activeStaff)
                    val emptyPart = selectedPart.staves.all(ScoreParts::isEmpty)
                    if ((selectedPart.staves.size > 1 && emptyStaff) ||
                        (score.parts.size > 1 && emptyPart)) {
                        SmallTool("Quitar vacío") { confirmRemoveEmpty = true }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text("Editar", style = MaterialTheme.typography.labelSmall, color = Muted)
                    Row(Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        FilterChip(selected = selectedVoice == 1, onClick = {
                            selectedVoice = 1; selectedId = null; insertionGap = null
                            replaceMode = false; chordPitches = emptyList()
                        }, label = { Text("Voz 1 ↑") })
                        FilterChip(selected = selectedVoice == 2, onClick = {
                            viewModel.enableSecondVoice(activeStaff.id)
                            selectedVoice = 2; selectedId = null; insertionGap = null
                            replaceMode = false; chordPitches = emptyList()
                        }, label = { Text("Voz 2 ↓") })
                    }
                }
            } else {

        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("PARTES", style = MaterialTheme.typography.labelSmall,
                color = Muted, fontWeight = FontWeight.Bold)
            score.parts.forEachIndexed { index, part ->
                FilterChip(selected = part.id == selectedPart.id, onClick = {
                    selectedStaffId = part.staves.first().id
                }, label = { Text("${index + 1} · ${part.name}", maxLines = 1) })
            }
            TextButton(onClick = { showAddPart = true }) { Text("+ Parte") }
            TextButton(onClick = { showRenamePart = true }) { Text("Renombrar parte") }
            TextButton(onClick = { showPartTimbre = true }) {
                Text("Timbre: ${selectedPart.instrument?.name ?: "Piano por defecto"}")
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Text("PENTAGRAMAS", style = MaterialTheme.typography.labelSmall,
                color = Muted, fontWeight = FontWeight.Bold)
            selectedPart.staves.forEachIndexed { index, staff ->
                FilterChip(selected = staff.id == activeStaff.id, onClick = {
                    selectedStaffId = staff.id
                }, label = { Text("${index + 1} · ${staff.clef.label}") })
            }
            TextButton(onClick = { showAddStaff = true }) { Text("+ Pentagrama") }
            TextButton(onClick = { showClef = true }) { Text("Cambiar clave") }
            val empty = ScoreParts.isEmpty(activeStaff)
            val partEmpty = selectedPart.staves.all(ScoreParts::isEmpty)
            if ((selectedPart.staves.size > 1 && empty) || (score.parts.size > 1 && partEmpty)) {
                TextButton(onClick = { confirmRemoveEmpty = true }) { Text("Quitar vacío") }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Editar", style = MaterialTheme.typography.labelSmall, color = Muted)
            FilterChip(selected = selectedVoice == 1, onClick = {
                selectedVoice = 1; selectedId = null; insertionGap = null; replaceMode = false
                chordPitches = emptyList()
            }, label = { Text("Voz 1 ↑") })
            FilterChip(selected = selectedVoice == 2, onClick = {
                viewModel.enableSecondVoice(activeStaff.id)
                selectedVoice = 2; selectedId = null; insertionGap = null; replaceMode = false
                chordPitches = emptyList()
            }, label = { Text("Voz 2 ↓") })
        }
                    }
        }

            HorizontalDivider(color = Border)
            TextButton(onClick = { displayExpanded = !displayExpanded },
                modifier = Modifier.fillMaxWidth()) { Text(if (displayExpanded) "▴ Vista" else "▾ Vista") }
        if (displayExpanded) {
            if (isSplit) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Espaciado", modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelSmall, color = Muted)
                        TextButton(onClick = {
                            horizontalSpacing = (horizontalSpacing - 0.25f).coerceAtLeast(1f)
                        }, enabled = horizontalSpacing > 1f,
                            modifier = Modifier.width(38.dp),
                            contentPadding = PaddingValues(0.dp)) { Text("−") }
                        Text("${(horizontalSpacing * 100).toInt()} %",
                            style = MaterialTheme.typography.labelSmall, color = Ink)
                        TextButton(onClick = {
                            horizontalSpacing = (horizontalSpacing + 0.25f).coerceAtMost(2f)
                        }, enabled = horizontalSpacing < 2f,
                            modifier = Modifier.width(38.dp),
                            contentPadding = PaddingValues(0.dp)) { Text("+") }
                    }
                    Text("Compás ${state.playMeasure}",
                        style = MaterialTheme.typography.labelSmall, color = Muted)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Zoom", modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.labelSmall, color = Muted)
                        TextButton(onClick = { staffZoom = ScoreViewportZoom.button(staffZoom, -1) },
                            enabled = staffZoom > ScoreViewportZoom.MIN,
                            modifier = Modifier.width(36.dp),
                            contentPadding = PaddingValues(0.dp)) { Text("−") }
                        Text("${(staffZoom * 100).roundToInt()} %",
                            style = MaterialTheme.typography.labelSmall, color = Ink)
                        TextButton(onClick = { staffZoom = ScoreViewportZoom.button(staffZoom, 1) },
                            enabled = staffZoom < ScoreViewportZoom.MAX,
                            modifier = Modifier.width(36.dp),
                            contentPadding = PaddingValues(0.dp)) { Text("+") }
                        TextButton(onClick = { staffZoom = 1f },
                            enabled = staffZoom != 1f,
                            modifier = Modifier.width(60.dp),
                            contentPadding = PaddingValues(0.dp)) { Text("100 %") }
                    }
                    Text("También con dos dedos sobre el pentagrama",
                        style = MaterialTheme.typography.labelSmall, color = Muted)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Volumen", style = MaterialTheme.typography.labelSmall,
                            color = Muted)
                        Slider(value = state.playbackVolume,
                            onValueChange = viewModel::setPlaybackVolume,
                            valueRange = 0f..1f, modifier = Modifier.weight(1f))
                        Text("${(state.playbackVolume * 100).roundToInt()} %",
                            style = MaterialTheme.typography.labelSmall, color = Ink)
                    }
                    if (allStaves.size > 1) {
                        Text("Vista", style = MaterialTheme.typography.labelSmall, color = Muted)
                        FilterChip(selected = simultaneousView,
                            onClick = { showAllStaves = true },
                            label = { Text("Todos los pentagramas") })
                        FilterChip(selected = !simultaneousView,
                            onClick = { showAllStaves = false },
                            label = { Text("Solo el seleccionado") })
                    }
                }
            } else {

        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Espaciado", style = MaterialTheme.typography.labelSmall, color = Muted)
            TextButton(onClick = { horizontalSpacing = (horizontalSpacing - 0.25f).coerceAtLeast(1f) },
                enabled = horizontalSpacing > 1f) { Text("−") }
            Text("${(horizontalSpacing * 100).toInt()} %", style = MaterialTheme.typography.labelSmall)
            TextButton(onClick = { horizontalSpacing = (horizontalSpacing + 0.25f).coerceAtMost(2f) },
                enabled = horizontalSpacing < 2f) { Text("+") }
            Spacer(Modifier.weight(1f))
            Text("Compás ${state.playMeasure}", style = MaterialTheme.typography.labelSmall, color = Muted)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Text("Zoom", style = MaterialTheme.typography.labelSmall, color = Muted)
            TextButton(onClick = { staffZoom = ScoreViewportZoom.button(staffZoom, -1) },
                enabled = staffZoom > ScoreViewportZoom.MIN) { Text("−") }
            Text("${(staffZoom * 100).roundToInt()} %", style = MaterialTheme.typography.labelSmall,
                color = Ink)
            TextButton(onClick = { staffZoom = ScoreViewportZoom.button(staffZoom, 1) },
                enabled = staffZoom < ScoreViewportZoom.MAX) { Text("+") }
            TextButton(onClick = { staffZoom = 1f }, enabled = staffZoom != 1f) { Text("100 %") }
            if (!isCompact) Text("También con dos dedos sobre el pentagrama",
                style = MaterialTheme.typography.labelSmall, color = Muted)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Volumen", style = MaterialTheme.typography.labelSmall, color = Muted)
            Slider(value = state.playbackVolume, onValueChange = viewModel::setPlaybackVolume,
                valueRange = 0f..1f, modifier = Modifier.weight(1f))
            Text("${(state.playbackVolume * 100).roundToInt()} %",
                style = MaterialTheme.typography.labelSmall, color = Ink)
        }
        if (allStaves.size > 1) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Vista", style = MaterialTheme.typography.labelSmall, color = Muted)
                FilterChip(selected = simultaneousView, onClick = { showAllStaves = true },
                    label = { Text("Todos los pentagramas") })
                FilterChip(selected = !simultaneousView, onClick = { showAllStaves = false },
                    label = { Text("Solo el seleccionado") })
            }
        }
                    }
        }

            HorizontalDivider(color = Border)
            Text("REPRODUCCIÓN", style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold, color = Muted)
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = state.metronomeEnabled,
                onClick = { viewModel.setMetronomeEnabled(!state.metronomeEnabled) },
                label = { Text("♩ Metrónomo") })
            val seekMeasure = selectedMeasure ?: focusedMeasure ?: activeGap?.measure ?: cursor.measure
            val seekOffsetCandidate = if (selectedMeasure == seekMeasure) selectedEvent?.at ?: Fraction.ZERO
                else if (activeGap?.measure == seekMeasure) activeGap.start
                else if (focusedMeasure == seekMeasure) Fraction.ZERO else cursor.offset
            val seekOffset = seekOffsetCandidate.takeIf {
                it >= Fraction.ZERO && it < ScoreEditing.measureLength(score, seekMeasure)
            } ?: Fraction.ZERO
            val activeLoop = state.loopRange
            OutlinedButton(onClick = { viewModel.playFromPosition(seekMeasure, seekOffset) },
                enabled = activeLoop == null || seekMeasure in activeLoop) {
                Text("▶ Desde $seekMeasure")
            }
            FilterChip(selected = activeLoop != null,
                onClick = { if (activeLoop != null) viewModel.setLoopRange(null, null)
                    else showLoopEditor = true },
                label = { Text(if (activeLoop == null) "Bucle de ensayo"
                    else "Bucle ${activeLoop.first}–${activeLoop.last} · Desactivar") })
            TextButton(onClick = { showLoopEditor = true }) { Text("Ajustar bucle") }
        }

        }
    }

    val statusLine: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { detailsVisible = !detailsVisible },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                modifier = Modifier.widthIn(min = 40.dp).heightIn(min = 32.dp)
                    .semantics { contentDescription = if (detailsVisible)
                        "Ocultar datos de la partitura" else "Mostrar datos de la partitura" }) {
                Text(if (detailsVisible) "▴" else "▾")
            }
            if (detailsVisible) {
                if (isCompact) {
                    Text(
                        "${score.initialMeter} · ${KeyCatalog.name(score.initialKey)} · " +
                            "${selectedPart.name} · Voz $selectedVoice · compás ${selectedMeasure ?: focusedMeasure ?: cursor.measure}",
                        modifier = Modifier.weight(1f).padding(vertical = 3.dp),
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = Ink, style = MaterialTheme.typography.labelMedium
                    )
                } else {
                    Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ToolBadge(score.initialMeter.toString())
                        ToolBadge(KeyCatalog.name(score.initialKey))
                        ToolBadge("Clave de ${clef.label}")
                        ToolBadge("${selectedPart.name} · Voz $selectedVoice · compás ${selectedMeasure ?: focusedMeasure ?: cursor.measure}")
                    }
                }
            }
            if (focusedMeasure != null || selectedId != null || activeGap != null) {
                TextButton(onClick = { resumeWritingAtEnd() },
                    modifier = Modifier.heightIn(min = 40.dp)
                        .semantics { contentDescription = "Escribir al final de la partitura" },
                    contentPadding = PaddingValues(horizontal = 8.dp)) {
                    Text("Escribir al final", maxLines = 1,
                        style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
    val selectionModes: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            FilterChip(selected = directEntryMode, onClick = {
                directEntryMode = !directEntryMode
                multiSelectMode = false
                dragRangeMode = false
                rangeSelectMode = false
                rangeStartId = null
                multiSelectedIds = emptySet()
                replaceMode = false
                clipboardStatus = if (directEntryMode)
                    "Elige figura y voz; toca una línea o espacio libre para insertar. Toca notas existentes para editarlas."
                    else null
            }, label = { Text("Escribir tocando") })
            FilterChip(selected = multiSelectMode, onClick = {
                multiSelectMode = !multiSelectMode
                multiFocusMeasure = selectedMeasure ?: cursor.measure
                rangeSelectMode = false
                dragRangeMode = false
                directEntryMode = false
                rangeStartId = null
                multiSelectedIds = emptySet()
                multiSourceStaffId = null
                selectedId = null
                replaceMode = false
                clipboardStatus = null
            }, label = { Text("Seleccionar varias") })
            if (multiSelectMode) {
                FilterChip(selected = rangeSelectMode, onClick = {
                    rangeSelectMode = !rangeSelectMode
                    dragRangeMode = false
                    rangeStartId = null
                    multiSelectedIds = emptySet()
                    multiSourceStaffId = null
                    clipboardStatus = if (rangeSelectMode) "Toca la primera nota y la última del rango."
                        else null
                }, label = { Text("Rango (2 toques)") })
                FilterChip(selected = dragRangeMode, onClick = {
                    dragRangeMode = !dragRangeMode
                    rangeSelectMode = false
                    rangeStartId = null
                    multiSelectedIds = emptySet()
                    multiSourceStaffId = null
                    clipboardStatus = if (dragRangeMode)
                        "Desliza un dedo desde una nota hasta la última del rango, en el mismo compás y voz."
                        else null
                }, label = { Text("Arrastrar notas") })
                OutlinedButton(onClick = {
                    val number = activeGap?.measure ?: multiFocusMeasure
                    runCatching { ScoreSelection.measure(score, activeStaff.id, selectedVoice, number) }
                        .onSuccess { ids ->
                            multiSelectedIds = ids
                            multiSourceStaffId = activeStaff.id
                            multiSourceVoice = selectedVoice
                            rangeSelectMode = false
                            rangeStartId = null
                            clipboardStatus = if (ids.isEmpty()) "No hay eventos en este compás y voz."
                                else "Compás $number: ${ids.size} eventos seleccionados."
                        }.onFailure { error ->
                            clipboardStatus = error.message ?: "No se puede seleccionar el compás."
                        }
                }) { Text("Compás completo") }
                Text("${multiSelectedIds.size} seleccionadas",
                    style = MaterialTheme.typography.labelSmall, color = Muted)
                OutlinedButton(onClick = { showTranspose = true },
                    enabled = multiSelectedIds.isNotEmpty() && !rangeSelectMode) {
                    Text("Transponer selección")
                }
                OutlinedButton(onClick = {
                    runCatching { ScoreSelection.copy(score, multiSelectedIds) }
                        .onSuccess { copied ->
                            musicClipboard = copied
                            clipboardStatus = "${copied.events.size} eventos copiados."
                            multiSelectedIds = emptySet()
                            multiSourceStaffId = null
                            multiSelectMode = false
                        }.onFailure { error ->
                            clipboardStatus = error.message ?: "No se puede copiar la seleccion."
                        }
                }, enabled = multiSelectedIds.isNotEmpty() && !rangeSelectMode) { Text("Copiar") }
                OutlinedButton(onClick = {
                    runCatching { ScoreSelection.copy(score, multiSelectedIds) }
                        .onSuccess { copied ->
                            musicClipboard = copied
                            viewModel.eraseSelected(multiSelectedIds)
                            multiSelectedIds = emptySet()
                            multiSourceStaffId = null
                            clipboardStatus = "Fragmento cortado. Puedes pegarlo en otro lugar."
                        }.onFailure { error ->
                            clipboardStatus = error.message ?: "No se puede cortar la selección."
                        }
                }, enabled = multiSelectedIds.isNotEmpty() && !rangeSelectMode) { Text("Cortar") }
                OutlinedButton(onClick = {
                    runCatching { ScoreSelection.copy(score, multiSelectedIds) }
                        .onSuccess {
                            viewModel.eraseSelected(multiSelectedIds)
                            multiSelectedIds = emptySet()
                            multiSourceStaffId = null
                            clipboardStatus = null
                        }.onFailure { error ->
                            clipboardStatus = error.message ?: "No se puede borrar la seleccion."
                        }
                }, enabled = multiSelectedIds.isNotEmpty() && !rangeSelectMode) { Text("Borrar seleccion") }
                TextButton(onClick = {
                    multiSelectedIds = emptySet(); multiSourceStaffId = null
                    rangeSelectMode = false; rangeStartId = null
                }, enabled = multiSelectedIds.isNotEmpty() || rangeStartId != null) { Text("Limpiar") }
            }
            val clip = musicClipboard
            if (clip != null) {
                Text("Copiados: ${clip.events.size}",
                    style = MaterialTheme.typography.labelSmall, color = Muted)
                OutlinedButton(onClick = {
                    val gap = activeGap
                    if (gap != null) viewModel.pasteExcerpt(clip, gap.measure, gap.start,
                        gap.voiceNumber, gap.staffId)
                }, enabled = activeGap != null) { Text("Pegar en hueco") }
                OutlinedButton(onClick = {
                    viewModel.pasteExcerpt(clip, cursor.measure, cursor.offset,
                        selectedVoice, activeStaff.id)
                }) { Text("Pegar al final") }
                TextButton(onClick = { musicClipboard = null; clipboardStatus = null }) {
                    Text("Vaciar copia")
                }
            }
        }
        if (clipboardStatus != null) {
            Text(clipboardStatus.orEmpty(), color = Accent,
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 2.dp))
        }

    }
    val scorePanel: @Composable (Modifier) -> Unit = { listModifier ->
        LazyColumn(
            state = scoreListState,
            modifier = listModifier,
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item(key = "score-editor-instructions") {
                Text(if (directEntryMode) "Escritura: selecciona una figura; toca un hueco del pentagrama para poner la nota."
                    else if (dragRangeMode) "Selección por arrastre: desliza un dedo desde una nota hasta otra del mismo compás."
                    else if (isCompact && !multiSelectMode) "Toca una nota para editarla."
                    else if (multiSelectMode && rangeSelectMode)
                    "Selecciona un rango tocando su nota inicial y su nota final en la misma voz."
                    else if (multiSelectMode)
                    "Toca notas de una misma voz, o usa Rango / Compás completo para seleccionar más rápido."
                    else "Toca cualquier nota o silencio para seleccionarlo, cambiarlo o borrarlo.",
                    style = MaterialTheme.typography.labelSmall, color = Muted)
            }
            items(items = displayedMeasureNumbers, key = { "measure-$it" }) { measureNumber ->
                val meter = ScoreEditing.meterAt(score, measureNumber)
                val layoutMeter = ScoreEditing.layoutMeterAt(score, measureNumber)
                val key = ScoreEditing.keyAt(score, measureNumber)
                val repeatMark = ScoreRepeats.markAt(score.repeats, measureNumber)
                if (simultaneousView) {
                    ScoreSystemCard(
                        measureNumber = measureNumber,
                        rows = allStaves,
                        activeStaffId = activeStaff.id,
                        meter = meter,
                        layoutMeter = layoutMeter,
                        key = key,
                        repeatMark = repeatMark,
                        onEditRepeat = {
                            repeatDialogMeasure = measureNumber
                            showRepeats = true
                        },
                        isPlaying = state.isPlaying && state.playMeasure == measureNumber,
                        playQuarterOffset = state.playQuarterOffset,
                        playingEventIds = if (state.isPlaying) state.playingEventIds else emptySet(),
                        selectedId = selectedId,
                        multiSelectedIds = multiSelectedIds,
                        selectedPitchIndex = activePitchIndex,
                        activeVoice = selectedVoice,
                        insertionCursor = if (cursor.measure == measureNumber) cursor.offset else null,
                        editingFollowEnabled = !state.isPlaying && !state.isPaused,
                        spacing = horizontalSpacing,
                        zoom = staffZoom,
                        onZoomChange = { factor -> staffZoom = ScoreViewportZoom.pinch(staffZoom, factor) },
                        dragRangeMode = dragRangeMode,
                        directEntryMode = directEntryMode && !state.isPlaying && !state.isPaused,
                        directDuration = duration,
                        onDragRange = { staffId, voiceNumber, first, last ->
                            chooseDraggedRange(staffId, voiceNumber, first, last)
                        },
                        onDirectNote = { staffId, touch -> writeTouch(staffId, measureNumber, touch) },
                        noteGesturesEnabled = !multiSelectMode && !state.isPlaying &&
                            !state.isPaused && !showQuickDynamics,
                        onHoldNote = { staffId, voice, eventId, pitchIndex ->
                            holdNoteForDynamics(staffId, voice, eventId, pitchIndex)
                        },
                        onPitchPreview = { staffId, written ->
                            auditionPitchDrag(staffId, written)
                        },
                        onPitchDrag = { staffId, voice, eventId, pitchIndex, written ->
                            finishPitchDrag(staffId, voice, eventId, pitchIndex, written)
                        },
                        gaps = if (activeStaff.measures.any { it.number == measureNumber })
                            PositionEditing.gaps(score, measureNumber, selectedVoice, activeStaff.id)
                            else emptyList(),
                        activeGap = activeGap,
                        onGap = { insertionGap = it; focusedMeasure = it.measure;
                            selectedId = null; replaceMode = false },
                        onStaff = { staffId -> selectedStaffId = staffId; selectedId = null },
                        onChooseMeasure = { staffId -> focusMeasureAt(measureNumber, staffId) },
                        focusedMeasure = focusedMeasure == measureNumber,
                        onSelect = { staffId, voiceNumber, eventId, pitchIndex ->
                            if (eventId == null) focusMeasureAt(measureNumber, staffId)
                            else chooseEvent(staffId, voiceNumber, eventId, pitchIndex)
                        }
                    )
                } else {
                    val measure = measures.first { it.number == measureNumber }
                    MeasureCard(
                        measure = measure,
                        clef = ScoreEditing.clefAt(activeStaff, measureNumber),
                        meter = meter,
                        layoutMeter = layoutMeter,
                        key = key,
                        repeatMark = repeatMark,
                        onEditRepeat = {
                            repeatDialogMeasure = measureNumber
                            showRepeats = true
                        },
                        isPlaying = state.isPlaying && state.playMeasure == measureNumber,
                        playQuarterOffset = state.playQuarterOffset,
                        playingEventIds = if (state.isPlaying) state.playingEventIds else emptySet(),
                        selectedId = selectedId,
                        multiSelectedIds = multiSelectedIds,
                        selectedPitchIndex = activePitchIndex,
                        activeVoice = selectedVoice,
                        insertionCursor = if (cursor.measure == measureNumber) cursor.offset else null,
                        editingFollowEnabled = !state.isPlaying && !state.isPaused,
                        spacing = horizontalSpacing,
                        zoom = staffZoom,
                        onZoomChange = { factor -> staffZoom = ScoreViewportZoom.pinch(staffZoom, factor) },
                        dragRangeMode = dragRangeMode,
                        directEntryMode = directEntryMode && !state.isPlaying && !state.isPaused,
                        directDuration = duration,
                        onDragRange = { voiceNumber, first, last ->
                            chooseDraggedRange(activeStaff.id, voiceNumber, first, last)
                        },
                        onDirectNote = { touch -> writeTouch(activeStaff.id, measureNumber, touch) },
                        noteGesturesEnabled = !multiSelectMode && !state.isPlaying &&
                            !state.isPaused && !showQuickDynamics,
                        onHoldNote = { voice, eventId, pitchIndex ->
                            holdNoteForDynamics(activeStaff.id, voice, eventId, pitchIndex)
                        },
                        onPitchPreview = { written -> auditionPitchDrag(activeStaff.id, written) },
                        onPitchDrag = { voice, eventId, pitchIndex, written ->
                            finishPitchDrag(activeStaff.id, voice, eventId, pitchIndex, written)
                        },
                        activeGap = activeGap,
                        gaps = PositionEditing.gaps(score, measureNumber, selectedVoice, activeStaff.id),
                        onGap = { insertionGap = it; focusedMeasure = it.measure;
                            selectedId = null; replaceMode = false },
                        onChooseMeasure = { focusMeasureAt(measureNumber, activeStaff.id) },
                        focusedMeasure = focusedMeasure == measureNumber,
                        onSelect = { voiceNumber, eventId, pitchIndex ->
                            if (eventId == null) focusMeasureAt(measureNumber, activeStaff.id)
                            else chooseEvent(activeStaff.id, voiceNumber, eventId, pitchIndex)
                        }
                    )
                }
            }
            if (activeGap != null) {
                item(key = "score-editor-gap") {
                    Surface(color = Color(0xFFE7F8F5), shape = RoundedCornerShape(10.dp)) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Insertar en compás ${activeGap.measure}, pulso ${activeGap.start + Fraction.ONE} · espacio ${activeGap.length} negras", modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodySmall, color = Ink)
                            TextButton(onClick = { insertionGap = null }) { Text("Cancelar") }
                        }
                    }
                }
            }
        }

    }
    val selectedNotePanel: @Composable () -> Unit = {
        if (selectedEvent != null) {
            Surface(color = Color(0xFFEAF6F7), shadowElevation = 3.dp) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Compás ${selectedMeasure ?: "?"} · Voz $selectedVoice · ${eventDescription(selectedEvent)}",
                            modifier = Modifier.weight(1f), maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                            color = Ink, fontWeight = FontWeight.SemiBold)
                        TextButton(onClick = { selectedId = null; replaceMode = false }) { Text("Cerrar") }
                    }
                    if (selectedEvent is ScoreEvent.Note && selectedEvent.pitches.size > 1) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            selectedEvent.pitches.forEachIndexed { index, pitch ->
                                FilterChip(selected = activePitchIndex == index,
                                    onClick = { selectedPitchIndex = index; replaceMode = false },
                                    label = { Text("${pitch.written.pitchClass.spanishName}${pitch.written.octave}") })
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = {
                            when (selectedEvent) {
                                is ScoreEvent.Rest -> viewModel.removeRest(selectedEvent.id)
                                is ScoreEvent.Note -> viewModel.eraseSinglePitch(selectedEvent.id, activePitchIndex)
                            }
                            selectedId = null; replaceMode = false
                        }, contentPadding = PaddingValues(horizontal = 12.dp)) {
                            Text(if (selectedEvent is ScoreEvent.Rest) "Borrar silencio" else "Borrar nota")
                        }
                        if (selectedEvent is ScoreEvent.Note) {
                            OutlinedButton(onClick = {
                                viewModel.toggleTieWithNext(selectedEvent.id)
                            }, enabled = tieNeighbour != null) {
                                Text(if (tieNeighbour?.alreadyTied == true) "Quitar ligadura"
                                    else "Ligar con siguiente")
                            }
                            OutlinedButton(onClick = { showExpression = true }) {
                                Text("Articulación · dinámica")
                            }
                        }
                        if (selectedEvent is ScoreEvent.Note && selectedEvent.pitches.size > 1) {
                            OutlinedButton(onClick = {
                                viewModel.erase(selectedEvent.id); selectedId = null; replaceMode = false
                            }) { Text("Borrar acorde") }
                        }
                        if (selectedEvent is ScoreEvent.Rest) {
                            OutlinedButton(onClick = {
                                replaceMode = !replaceMode
                                if (replaceMode) keyboardVisible = true
                            }) { Text(if (replaceMode) "Cancelar cambio" else "Convertir en nota") }
                        }
                        OutlinedButton(onClick = { viewModel.changeDuration(selectedEvent.id, duration) },
                            enabled = duration != selectedEvent.duration && !selectedEvent.tiedFrom() && !selectedEvent.tiedTo()) {
                            Text("Aplicar duración")
                        }
                        if (selectedEvent is ScoreEvent.Note && Enharmonics.alternatives(
                                selectedEvent.pitches[activePitchIndex].written).isNotEmpty()) {
                            TextButton(onClick = { viewModel.cycleEnharmonic(selectedEvent.id, activePitchIndex) }) {
                                Text("♯ / ♭")
                            }
                        }
                    }
                    if (selectedEvent is ScoreEvent.Note && tieNeighbour == null) {
                        Text(if (canAppendTiedNote)
                            "Ligadura: elige la duración y pulsa ⌣ + igual, junto a las figuras. " +
                                "También puedes escribir otra nota igual y ligarlas después."
                            else "Para ligar notas ya escritas, selecciona la primera de dos " +
                                "notas consecutivas con la misma altura y voz.",
                            style = MaterialTheme.typography.labelSmall, color = Muted)
                    }
                    if (selectedEvent is ScoreEvent.Note) {
                        Text("Toca una tecla del piano para sustituir la altura seleccionada. Al arrastrarla, escucharás cada semitono.",
                            style = MaterialTheme.typography.labelSmall, color = Accent)
                    } else if (replaceMode) {
                        Text("Toca una tecla del piano para sustituir el silencio seleccionado.",
                            style = MaterialTheme.typography.labelSmall, color = Accent)
                    }
                }
            }
        }

    }
    // Every writing action remains available in the tablet rail. Unlike a single
    // horizontally scrolling strip, the two-column groups do not hide controls
    // beyond the sidebar's right edge. Compact/mobile keeps its familiar strip.
    val tripletControl: @Composable () -> Unit = {
        FilterChip(
            selected = DurationPaletteSelection.isTriplet(durationIndex),
            enabled = DurationPaletteSelection.tripletAvailable(durationIndex),
            onClick = {
                durationIndex = DurationPaletteSelection.toggleTriplet(durationIndex)
                if (durationOptions[durationIndex].triplet) dotCount = 0
            },
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            label = { Text("3:2 Tresillo") }
        )
    }
    val dotControl: @Composable () -> Unit = {
        FilterChip(selected = dotCount == 1 && !durationOptions[durationIndex].triplet,
            enabled = !durationOptions[durationIndex].triplet,
            onClick = { dotCount = if (dotCount == 1) 0 else 1 },
            label = { Text("· Puntillo") })
    }
    val doubleDotControl: @Composable () -> Unit = {
        FilterChip(selected = dotCount == 2 && !durationOptions[durationIndex].triplet,
            enabled = !durationOptions[durationIndex].triplet,
            onClick = { dotCount = if (dotCount == 2) 0 else 2 },
            label = { Text("·· Doble") })
    }
    val restControl: @Composable () -> Unit = {
        TextButton(onClick = {
            if (activeGap != null) viewModel.insertAt(activeGap.measure, activeGap.start,
                emptyList(), duration, selectedVoice, activeStaff.id)
            else viewModel.addRest(duration, selectedVoice, activeStaff.id)
            insertionGap = null
        }, enabled = activeGap == null || duration <= activeGap.length) { Text("+ Silencio") }
    }
    val chordControl: @Composable () -> Unit = {
        FilterChip(selected = chordMode, onClick = {
            chordMode = !chordMode
            chordPitches = emptyList()
            replaceMode = false
        }, label = { Text("Acorde") })
    }
    val insertChordControl: @Composable () -> Unit = {
        Button(onClick = {
            if (activeGap != null) viewModel.insertAt(activeGap.measure, activeGap.start,
                chordPitches, duration, selectedVoice, activeStaff.id)
            else viewModel.addChord(chordPitches, duration, selectedVoice, activeStaff.id)
            chordPitches = emptyList(); insertionGap = null
        }, enabled = chordPitches.isNotEmpty() &&
            (activeGap == null || duration <= activeGap.length)) { Text("Insertar acorde") }
    }
    val tieControl: @Composable () -> Unit = {
        val note = selectedEvent as? ScoreEvent.Note
        if (note != null) {
            OutlinedButton(
                onClick = {
                    if (tieNeighbour != null) {
                        viewModel.toggleTieWithNext(note.id)
                    } else {
                        val newTip = viewModel.appendTiedContinuation(note.id, duration)
                        if (newTip != null) {
                            selectedId = newTip
                            selectedPitchIndex = 0
                            insertionGap = null
                            replaceMode = false
                        }
                    }
                },
                enabled = tieNeighbour != null || canAppendTiedNote,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    .semantics {
                        contentDescription = if (tieNeighbour?.alreadyTied == true)
                            "Quitar ligadura de prolongación"
                        else if (tieNeighbour != null)
                            "Ligar con la siguiente nota igual"
                        else "Añadir otra nota de igual altura y ligar usando la duración elegida"
                    },
                contentPadding = PaddingValues(horizontal = 10.dp)
            ) {
                Text(when {
                    tieNeighbour?.alreadyTied == true -> "⌣ Quitar"
                    tieNeighbour != null -> "⌣ Ligar"
                    else -> "⌣ + igual"
                })
            }
        }
    }
    val notePalette: @Composable () -> Unit = {
        Surface(color = Color.White) {
            Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                if (isSplit) {
                    repeat(2) { row ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (row * 3 until row * 3 + 3).forEach { index ->
                                val option = durationOptions[index]
                                DurationFigureChip(figureIndex = index, label = option.label,
                                    selected = DurationPaletteSelection.regularIndex(durationIndex) == index,
                                    onClick = {
                                        durationIndex = DurationPaletteSelection.chooseFigure(durationIndex, index)
                                        if (durationOptions[durationIndex].triplet) dotCount = 0
                                    })
                            }
                        }
                    }
                    Text(durationOptions[durationIndex].label,
                        modifier = Modifier.padding(start = 9.dp, top = 2.dp),
                        style = MaterialTheme.typography.labelSmall, color = Muted)
                    Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        tripletControl()
                        dotControl()
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        doubleDotControl()
                        restControl()
                    }
                    Row(Modifier.fillMaxWidth().padding(horizontal = 7.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        chordControl()
                        tieControl()
                    }
                    if (chordMode) {
                        Text("${chordPitches.size} notas", modifier = Modifier.padding(start = 9.dp),
                            style = MaterialTheme.typography.bodySmall)
                        insertChordControl()
                    }
                } else {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        tieControl()
                        durationOptions.take(DurationPaletteSelection.NORMAL_FIGURES)
                            .forEachIndexed { index, option ->
                                DurationFigureChip(
                                    figureIndex = index, label = option.label,
                                    selected = DurationPaletteSelection.regularIndex(durationIndex) == index,
                                    onClick = {
                                        durationIndex = DurationPaletteSelection.chooseFigure(durationIndex, index)
                                        if (durationOptions[durationIndex].triplet) dotCount = 0
                                    }
                                )
                            }
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(durationOptions[durationIndex].label,
                            style = MaterialTheme.typography.labelSmall, color = Muted)
                        tripletControl()
                        dotControl()
                        doubleDotControl()
                        restControl()
                        chordControl()
                        if (chordMode) {
                            Text("${chordPitches.size} notas", style = MaterialTheme.typography.bodySmall)
                            insertChordControl()
                        }
                    }
                }
            }
        }
    }

    val pianoPanel: @Composable () -> Unit = {
        Surface(color = Color.White, shadowElevation = 5.dp) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val availablePx = with(LocalDensity.current) { maxWidth.roundToPx().coerceAtLeast(1) }
                val whitePx = with(LocalDensity.current) {
                    viewport.whiteKeyWidthDp.dp.roundToPx().coerceAtLeast(1)
                }
                // Recompose the octave indicator only when it changes, not on every
                // horizontal drag pixel across the 88-key keyboard.
                val octaveAtCentre by remember(pianoScroll, availablePx, whitePx) {
                    derivedStateOf { PianoViewport.centreOctave(pianoScroll.value, availablePx, whitePx) }
                }
                Column {
                    Row(Modifier.fillMaxWidth().heightIn(min = 40.dp)
                            .padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("PIANO · 88 teclas", style = MaterialTheme.typography.labelSmall,
                            color = Muted, fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f))
                        if (keyboardVisible) {
                            Box {
                                TextButton(onClick = { octaveMenu = true }) {
                                    Text("Do$octaveAtCentre ▾")
                                }
                                DropdownMenu(expanded = octaveMenu,
                                    onDismissRequest = { octaveMenu = false }) {
                                    (1..PianoViewport.OCTAVES).forEach { chosen ->
                                        DropdownMenuItem(text = { Text("Do$chosen") }, onClick = {
                                            octaveMenu = false
                                            val target = PianoViewport.targetPx(chosen, availablePx, whitePx)
                                            pianoScope.launch { pianoScroll.animateScrollTo(target) }
                                        })
                                    }
                                }
                            }
                            TextButton(onClick = {
                                pianoScope.launch {
                                    pianoScroll.animateScrollTo(PianoViewport.targetPx(4, availablePx, whitePx))
                                }
                            }, contentPadding = PaddingValues(horizontal = 5.dp)) {
                                Text("Centrar Do4")
                            }
                        }
                        TextButton(onClick = { keyboardVisible = !keyboardVisible },
                            contentPadding = PaddingValues(horizontal = 4.dp)) {
                            Text(if (keyboardVisible) "Ocultar" else "Mostrar")
                        }
                    }
                    if (keyboardVisible) {
                        // scroll.maxValue becomes positive after the full 88-key piano is laid out.
                        LaunchedEffect(score.id, pianoScroll.maxValue, availablePx, whitePx) {
                            if (!pianoCentered && pianoScroll.maxValue > 0) {
                                pianoScroll.scrollTo(PianoViewport.targetPx(4, availablePx, whitePx))
                                pianoCentered = true
                            }
                        }
                PianoKeyboard(
                    whiteWidthDp = viewport.whiteKeyWidthDp,
                    keyboardHeightDp = viewport.keyboardHeightDp,
                    scroll = pianoScroll,
                    onKey = { pressed ->
                    // A selected note always takes priority over an old measure/cursor.
                    // Piano keys replace only the chosen head (also in chords and ties),
                    // preserving duration, voice and score position. The selection stays
                    // active so subsequent piano keys can audition/change the same note.
                    val selectedNote = selectedEvent as? ScoreEvent.Note
                    val writeMeasure = if (selectedNote != null && selectedMeasure != null)
                        selectedMeasure
                    else if (replaceMode && selectedMeasure != null) selectedMeasure
                    else activeGap?.measure ?: focusedMeasure ?: cursor.measure
                    val written = ContextualSpelling.forMidi(pressed.chromaticMidi,
                        ScoreEditing.keyAt(score, writeMeasure))
                    viewModel.preview(written, activeStaff.id)
                    if (selectedNote != null) {
                        if (selectedNote.pitches.getOrNull(activePitchIndex)?.written != written) {
                            viewModel.changeSinglePitch(selectedNote.id, activePitchIndex, written)
                        }
                        replaceMode = false
                    } else if (replaceMode && selectedEvent is ScoreEvent.Rest) {
                        viewModel.fillRest(selectedEvent.id, written, duration)
                        replaceMode = false
                        selectedId = null
                    } else if (chordMode) {
                        if (chordPitches.none { it.chromaticMidi == written.chromaticMidi }) {
                            chordPitches = chordPitches + written
                        }
                    } else if (activeGap != null) {
                        if (duration <= activeGap.length) {
                            viewModel.insertAt(activeGap.measure, activeGap.start, listOf(written),
                                duration, selectedVoice, activeStaff.id)
                            insertionGap = null
                        }
                    } else if (focusedMeasure != null) {
                        val number = focusedMeasure!!
                        when (val target = ScoreMeasureTargets.firstAvailable(score, activeStaff.id,
                            selectedVoice, number, duration)) {
                            is MeasureWritingTarget.ReplaceRest ->
                                viewModel.fillRest(target.eventId, written, duration)
                            is MeasureWritingTarget.InsertGap ->
                                viewModel.insertAt(number, target.at, listOf(written), duration,
                                    selectedVoice, activeStaff.id)
                            null -> clipboardStatus = "Compás $number completo. Selecciona una nota para modificarla."
                        }
                    } else {
                        viewModel.addNote(written, duration, selectedVoice, activeStaff.id)
                    }
                })

                    }
                }
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        titleBar()
        transportBar()
        Row(Modifier.fillMaxWidth().weight(1f)) {
            if (isSplit && toolsVisible) {
                Surface(Modifier.width(viewport.sidebarWidthDp.dp).fillMaxHeight(),
                    color = Color(0xFFF9FBFD)) {
                    Column(Modifier.fillMaxSize()) {
                        if (selectedEvent != null) {
                            Box(Modifier.fillMaxWidth().heightIn(max = 158.dp)
                                .verticalScroll(rememberScrollState())) {
                                selectedNotePanel()
                            }
                        }
                        notePalette()
                        HorizontalDivider(color = Border)
                        Column(Modifier.fillMaxWidth().weight(1f)
                                .verticalScroll(rememberScrollState())) {
                            settingsPanel()
                        }
                    }
                }
                VerticalDivider(color = Border)
            }
            Column(Modifier.weight(1f).fillMaxHeight()) {
                statusLine()
                selectionModes()
                if (isSplit && selectedEvent != null && !toolsVisible) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(eventDescription(selectedEvent), modifier = Modifier.weight(1f),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.labelSmall)
                        TextButton(onClick = { toolsVisible = true }) { Text("Editar nota") }
                    }
                }
                // The score owns the remaining height; tool panels never scroll it away.
                scorePanel(Modifier.fillMaxWidth().weight(1f))
                if (!isSplit) {
                    if (selectedEvent != null) {
                        TextButton(onClick = { mobileNoteControls = !mobileNoteControls },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp),
                            contentPadding = PaddingValues(horizontal = 9.dp, vertical = 0.dp)) {
                            Text(if (mobileNoteControls) "▴ Editar nota" else "▾ Editar nota")
                        }
                        if (mobileNoteControls) {
                            Box(Modifier.fillMaxWidth().heightIn(max = 142.dp)
                                .verticalScroll(rememberScrollState())) { selectedNotePanel() }
                        }
                    }
                    notePalette()
                }
                pianoPanel()
            }
        }
    }
    if (!isSplit && toolsVisible) {
        ModalBottomSheet(onDismissRequest = { toolsVisible = false }) {
            Column(Modifier.fillMaxWidth().heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState())) {
                settingsPanel()
            }
        }
    }

    if (showPartTimbre) PartTimbreDialog(selectedPart,
        useRecordedSounds = state.useRecordedSounds,
        onRecordedSoundsChange = viewModel::setRecordedSounds,
        onDismiss = { viewModel.stopTimbrePreview(); showPartTimbre = false },
        onPreview = { program -> viewModel.previewTimbre(program) },
        onStopPreview = viewModel::stopTimbrePreview,
        onApply = { name, program ->
            viewModel.setPartTimbre(selectedPart.id, name, program)
            showPartTimbre = false
        })
    if (showAddPart) AddPartDialog(onDismiss = { showAddPart = false }) { name, clef ->
        pendingPartCount = score.parts.size
        viewModel.addPart(name, clef)
        showAddPart = false
    }
    if (showAddStaff) ClefChoiceDialog("Añadir pentagrama", clef,
        onDismiss = { showAddStaff = false }) { chosen ->
        pendingStaffPartId = selectedPart.id
        pendingStaffCount = selectedPart.staves.size
        viewModel.addStaff(selectedPart.id, chosen)
        showAddStaff = false
    }
    if (showClef) ClefChoiceDialog("Cambiar clave de este pentagrama", clef,
        onDismiss = { showClef = false }) { chosen ->
        viewModel.changeStaffClef(activeStaff.id, chosen)
        showClef = false
    }
    if (showRenamePart) RenameDialogMusic(selectedPart.name, { showRenamePart = false }) {
        viewModel.renamePart(selectedPart.id, it)
        showRenamePart = false
    }
    if (confirmRemoveEmpty) AlertDialog(onDismissRequest = { confirmRemoveEmpty = false },
        title = { Text("Eliminar elementos vacíos") },
        text = {
            Column {
                if (selectedPart.staves.size > 1 && ScoreParts.isEmpty(activeStaff)) {
                    TextButton(onClick = {
                        viewModel.removeEmptyStaff(activeStaff.id)
                        selectedStaffId = selectedPart.staves.firstOrNull { it.id != activeStaff.id }?.id
                        confirmRemoveEmpty = false
                    }) { Text("Eliminar pentagrama ${selectedPart.staves.indexOf(activeStaff) + 1}") }
                }
                if (score.parts.size > 1 && selectedPart.staves.all(ScoreParts::isEmpty)) {
                    TextButton(onClick = {
                        viewModel.removeEmptyPart(selectedPart.id)
                        selectedStaffId = score.parts.firstOrNull { it.id != selectedPart.id }?.staves?.firstOrNull()?.id
                        confirmRemoveEmpty = false
                    }) { Text("Eliminar parte ${selectedPart.name}") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { confirmRemoveEmpty = false }) { Text("Cancelar") } }
    )
    if (showRename) RenameDialogMusic(score.title, { showRename = false }) {
        onRename(it); showRename = false
    }
    if (showQuickDynamics && selectedEvent is ScoreEvent.Note) {
        val note = selectedEvent
        AlertDialog(onDismissRequest = { showQuickDynamics = false },
            title = { Text("Nota seleccionada · dinámica") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(eventDescription(note), style = MaterialTheme.typography.bodySmall)
                    Text("Marca desde esta nota (hasta la siguiente dinámica):",
                        style = MaterialTheme.typography.bodySmall)
                    listOf(
                        listOf<DynamicMark?>(null, DynamicMark.PPP, DynamicMark.PP, DynamicMark.P),
                        listOf(DynamicMark.MP, DynamicMark.MF, DynamicMark.F, DynamicMark.FF, DynamicMark.FFF)
                    ).forEach { row ->
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { mark ->
                                FilterChip(selected = note.dynamic == mark,
                                    onClick = {
                                        viewModel.changeExpression(note.id, note.articulations, mark)
                                        showQuickDynamics = false
                                    }, label = { Text(mark?.symbol ?: "Sin marca") })
                            }
                        }
                    }
                    Text("La enarmonía puede cambiarse desde Editar nota; no cambia el sonido.",
                        style = MaterialTheme.typography.labelSmall, color = Muted)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showQuickDynamics = false
                    if (isSplit) toolsVisible = true else mobileNoteControls = true
                }) { Text("Editar nota") }
            },
            dismissButton = {
                TextButton(onClick = { showQuickDynamics = false }) { Text("Cerrar") }
            }
        )
    }
    if (confirmNormalize) AlertDialog(onDismissRequest = { confirmNormalize = false },
        title = { Text("Ajustar grafía a la tonalidad") },
        text = { Text("Reescribe enarmonías antiguas según la armadura de cada compás. " +
            "Conserva alturas, sonidos, duraciones y ligaduras. Las grafías elegidas " +
            "manualmente también se normalizarán. Se puede deshacer.") },
        confirmButton = { TextButton(onClick = {
            viewModel.normalizeSpelling()
            confirmNormalize = false
        }) { Text("Normalizar") } },
        dismissButton = { TextButton(onClick = { confirmNormalize = false }) { Text("Cancelar") } }
    )
    if (showExpression && selectedEvent is ScoreEvent.Note) {
        ExpressionDialog(selectedEvent, onDismiss = { showExpression = false }, onApply = { marks, dynamic ->
            viewModel.changeExpression(selectedEvent.id, marks, dynamic)
            showExpression = false
        })
    }
    if (showTranspose) TransposeDialog(score, selectedPart.id, multiSelectedIds,
        onDismiss = { showTranspose = false }, onApply = {
        viewModel.transpose(it); showTranspose = false
    })
    if (showKey) KeyOnlyDialog(score.initialKey, onDismiss = { showKey = false }, onChange = {
        viewModel.changeKeyOnly(it); showKey = false
    })
    if (showTempo) TempoEditorDialog(score.initialTempoBpm, onDismiss = { showTempo = false }, onChange = {
        viewModel.changeTempo(it); showTempo = false
    })
    if (showPickup) PickupEditorDialog(score,
        onDismiss = { showPickup = false }, onChange = { length ->
            viewModel.changePickupLength(length)
            showPickup = false
        })
    if (showMeterAt) MeterAtDialog(score, contextMeasure,
        onDismiss = { showMeterAt = false }, onChange = { measure, meter ->
            viewModel.changeMeterAt(measure, meter)
            showMeterAt = false
        })
    if (showClefAt) ClefAtDialog(activeStaff, contextMeasure,
        onDismiss = { showClefAt = false }, onChange = { measure, newClef ->
            viewModel.changeStaffClefAt(activeStaff.id, measure, newClef)
            showClefAt = false
        })
    if (showTempoAt) TempoAtDialog(score, contextMeasure,
        onDismiss = { showTempoAt = false }, onChange = { measure, bpm ->
            viewModel.changeTempoAt(measure, bpm)
            showTempoAt = false
        })
    if (showLoopEditor) RehearsalLoopDialog(
        totalMeasures = displayedMeasureNumbers.maxOrNull() ?: 1,
        initialRange = state.loopRange,
        initialMeasure = selectedMeasure ?: cursor.measure,
        onDismiss = { showLoopEditor = false },
        onApply = { from, to ->
            viewModel.setLoopRange(from, to)
            showLoopEditor = false
        }
    )
    if (showRepeats) RepeatEditorDialog(
        totalMeasures = displayedMeasureNumbers.maxOrNull() ?: 1,
        initialMeasure = repeatDialogMeasure,
        repeats = score.repeats,
        onDismiss = { showRepeats = false },
        onUpsert = { section, oldStart ->
            viewModel.upsertRepeat(section, oldStart)
            showRepeats = false
        },
        onRemove = { start ->
            viewModel.removeRepeat(start)
            showRepeats = false
        }
    )
}

/** Selected chord/event expression is edited atomically and can be undone. */
@Composable
private fun ExpressionDialog(note: ScoreEvent.Note, onDismiss: () -> Unit,
                             onApply: (Set<NoteArticulation>, DynamicMark?) -> Unit) {
    var marks by remember(note.id) { mutableStateOf(note.articulations) }
    var dynamic by remember(note.id) { mutableStateOf(note.dynamic) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Articulación y dinámica") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Articulación", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    NoteArticulation.entries.forEach { option ->
                        FilterChip(selected = option in marks,
                            onClick = {
                                marks = if (option in marks) marks - option else {
                                    val exclusive = if (option == NoteArticulation.STACCATO)
                                        NoteArticulation.TENUTO else NoteArticulation.STACCATO
                                    (marks - exclusive) + option
                                }
                            }, label = { Text(option.label) })
                    }
                }
                Text("Dinámica desde esta nota", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    FilterChip(selected = dynamic == null, onClick = { dynamic = null },
                        label = { Text("Sin marca") })
                    DynamicMark.entries.forEach { option ->
                        FilterChip(selected = dynamic == option,
                            onClick = { dynamic = option }, label = { Text(option.symbol) })
                    }
                }
                Text("La dinámica se mantiene en esta voz hasta la siguiente marca.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { onApply(marks, dynamic) }) { Text("Aplicar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } })
}

/**
 * Compact, accessible preset picker. Only the instrument rows scroll: the sound
 * mode, audition button and Save/Cancel remain reachable on short Android phones.
 * Do not put verticalScroll before heightIn: that makes the viewport measure
 * against unbounded height and can clip the next radio button under the footer.
 */
@Composable
private fun PartTimbreDialog(part: ScorePart, useRecordedSounds: Boolean,
                             onRecordedSoundsChange: (Boolean) -> Unit,
                             onDismiss: () -> Unit,
                             onPreview: (Int) -> Unit,
                             onStopPreview: () -> Unit,
                             onApply: (String?, Int?) -> Unit) {
    var chosen by remember(part.id, part.instrument?.gmProgramZeroBased) {
        mutableStateOf(part.instrument?.gmProgramZeroBased)
    }
    val options = remember(part.id, part.instrument) {
        InstrumentTimbrePicker.options(part.instrument)
    }
    val initialRecordedMode = remember(part.id) { useRecordedSounds }
    var currentRecordedMode by remember(part.id) { mutableStateOf(useRecordedSounds) }
    fun selectSoundMode(enabled: Boolean) {
        if (currentRecordedMode != enabled) {
            onStopPreview()
            currentRecordedMode = enabled
            onRecordedSoundsChange(enabled)
        }
    }
    fun dismissWithRestore() {
        onStopPreview()
        // Cancel cancels BOTH the instrument selection and the temporary A/B mode.
        if (currentRecordedMode != initialRecordedMode) {
            onRecordedSoundsChange(initialRecordedMode)
        }
        onDismiss()
    }
    val listState = rememberLazyListState()
    val deviceHeight = LocalConfiguration.current.screenHeightDp
    // Reserve room for dialog title, sound mode, audition, and action buttons.
    // The list can be shorter on a small phone but is never hidden completely.
    // Whole 56dp rows fit initially; no half radio button peeks below the list.
    val listMaxHeight = ((deviceHeight - 405).coerceIn(168, 392) / 56 * 56).dp
    LaunchedEffect(part.id, part.instrument?.gmProgramZeroBased) {
        val index = options.indexOfFirst { it.program == chosen }
        if (index >= 0) listState.scrollToItem(index)
    }
    fun choose(program: Int?) {
        if (chosen != program) {
            onStopPreview() // previous instrument must not sound after switching selection
            chosen = program
        }
    }
    AlertDialog(onDismissRequest = { dismissWithRestore() },
        title = { Text("Timbre de ${part.name}") },
        text = {
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Elige el timbre de esta parte. No cambia notas, " +
                    "tonalidad ni transposición instrumental.",
                    style = MaterialTheme.typography.bodySmall)
                Text("Modo de sonido", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = currentRecordedMode,
                        onClick = { selectSoundMode(true) },
                        label = { Text("Muestras") })
                    FilterChip(selected = !currentRecordedMode,
                        onClick = { selectSoundMode(false) },
                        label = { Text("Sintetizado") })
                }
                TextButton(onClick = { onPreview(chosen ?: 0) }) {
                    Text("▶ Escuchar timbre seleccionado")
                }
                Text("Instrumentos (desliza para ver más)",
                    style = MaterialTheme.typography.labelSmall)
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxWidth().heightIn(max = listMaxHeight),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    items(count = options.size, key = { index -> "preset-$index" }) { index ->
                        val option = options[index]
                        val selected = chosen == option.program
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                .selectable(selected = selected, role = Role.RadioButton,
                                    onClick = { choose(option.program) }),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(option.label, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = {
            onStopPreview()
            val selected = options.firstOrNull { it.program == chosen }
            onApply(selected?.storedName, selected?.program)
        }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = { dismissWithRestore() }) { Text("Cancelar") } }
    )
}

/** Adds a part with its own first staff. Does not overwrite or transpose existing parts. */
@Composable
private fun AddPartDialog(onDismiss: () -> Unit, onCreate: (String, Clef) -> Unit) {
    var name by remember { mutableStateOf("") }
    var clef by remember { mutableStateOf(Clef.TREBLE) }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("Nueva parte") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true,
                    label = { Text("Nombre de la parte") })
                Text("Clave inicial", style = MaterialTheme.typography.labelMedium)
                Row(Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Clef.entries.forEach { option ->
                        FilterChip(selected = clef == option, onClick = { clef = option },
                            label = { Text(option.label) })
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name.trim(), clef) },
            enabled = name.isNotBlank()) { Text("Añadir parte") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun ClefChoiceDialog(title: String, current: Clef, onDismiss: () -> Unit,
                             onConfirm: (Clef) -> Unit) {
    var selected by remember(title, current) { mutableStateOf(current) }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Column {
            Clef.entries.forEach { clef ->
                Row(Modifier.fillMaxWidth().clickable { selected = clef }.padding(7.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = selected == clef, onClick = { selected = clef })
                    Text(clef.label)
                }
            }
        } },
        confirmButton = { TextButton(onClick = { onConfirm(selected) }) { Text("Aceptar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

private fun ScoreEvent.tiedFrom(): Boolean = this is ScoreEvent.Note && tiedFromPrevious
private fun ScoreEvent.tiedTo(): Boolean = this is ScoreEvent.Note && tiedToNext

@Composable
private fun SmallTool(text: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick,
        modifier = Modifier.fillMaxWidth().heightIn(min = 40.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 3.dp)) {
        Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 2,
            overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ToolBadge(value: String) {
    Text(value, style = MaterialTheme.typography.labelSmall, color = Ink,
        modifier = Modifier.background(Color.White, RoundedCornerShape(8.dp)).padding(8.dp))
}

private fun eventDescription(event: ScoreEvent): String = when (event) {
    is ScoreEvent.Rest -> "Silencio ${event.duration}"
    is ScoreEvent.Note -> "${event.pitches.joinToString(" + ") {
        "${it.written.pitchClass.spanishName}${it.written.octave}"
    }} · ${event.duration}"
}

private data class VisibleScoreEvent(val voiceNumber: Int, val event: ScoreEvent)

private data class ZoomScrollAnchor(val scroll: Int, val oldZoom: Float, val viewportX: Float)

/** A system in which every staff shares the SAME time axis and horizontal scroll. */
@Composable
private fun ScoreSystemCard(
    measureNumber: Int,
    rows: List<NotationStaffRow>,
    activeStaffId: String,
    meter: Meter,
    layoutMeter: Meter,
    key: KeySignature,
    repeatMark: RepeatMark,
    onEditRepeat: () -> Unit,
    onChooseMeasure: (String) -> Unit,
    focusedMeasure: Boolean,
    isPlaying: Boolean,
    playQuarterOffset: Double,
    playingEventIds: Set<String>,
    selectedId: String?,
    multiSelectedIds: Set<String>,
    selectedPitchIndex: Int,
    activeVoice: Int,
    insertionCursor: Fraction?,
    editingFollowEnabled: Boolean,
    spacing: Float,
    zoom: Float,
    onZoomChange: (Float) -> Unit,
    dragRangeMode: Boolean,
    directEntryMode: Boolean,
    directDuration: Fraction,
    onDragRange: (String, Int, String, String) -> Unit,
    onDirectNote: (String, StaffTouchTarget?) -> Unit,
    noteGesturesEnabled: Boolean,
    onHoldNote: (String, Int, String, Int) -> Unit,
    onPitchPreview: (String, WrittenPitch) -> Unit,
    onPitchDrag: (String, Int, String, Int, WrittenPitch) -> Unit,
    gaps: List<EntryGap>,
    activeGap: EntryGap?,
    onGap: (EntryGap) -> Unit,
    onStaff: (String) -> Unit,
    onSelect: (String, Int, String?, Int?) -> Unit
) {
    val measures = rows.map { row -> ScoreSystems.measure(row.staff, measureNumber) }
    val visibleRows = measures.map { measure ->
        measure?.voices.orEmpty().filter { it.number in 1..2 }.sortedBy { it.number }
            .flatMap { voice -> voice.events.map { VisibleScoreEvent(voice.number, it) } }
    }
    val allVisible = visibleRows.flatten()
    val staffViewports = rows.mapIndexed { index, row ->
        staffCanvasViewport(visibleRows[index], ScoreEditing.clefAt(row.staff, measureNumber))
    }
    Surface(color = if (isPlaying) Color(0xFFE7F8F5) else Color.White,
        shape = RoundedCornerShape(14.dp), shadowElevation = 2.dp) {
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 8.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { onChooseMeasure(activeStaffId) },
                    contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (focusedMeasure) Text("● ", color = Accent)
                        Text("COMPÁS $measureNumber", color = Accent,
                            fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                }
                TextButton(onClick = onEditRepeat, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text(if (repeatMark == RepeatMark()) "|: :|" else repeatMark.label(),
                        style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.weight(1f))
                Text("${if (meter != layoutMeter) "Anacrusa · " else ""}$meter  ·  ${KeyCatalog.name(key)}", color = Muted,
                    style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.height(2.dp))
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val onsets = allVisible.map { it.event.at }.distinct().sorted()
                val labelWidth = 94.dp
                val canvasWidth = maxOf(maxWidth - labelWidth,
                    (235f + contextExtraWidthDp(key) + max(1, onsets.size) * 57f * spacing).dp)
                val density = LocalDensity.current
                val viewportPixels = with(density) { (maxWidth - labelWidth).roundToPx() }
                val canvasPixels = with(density) { canvasWidth.roundToPx() }
                val sharedScroll = rememberScrollState()
                var pendingZoomAnchor by remember { mutableStateOf<ZoomScrollAnchor?>(null) }
                LaunchedEffect(zoom, sharedScroll.maxValue) {
                    pendingZoomAnchor?.let { anchor ->
                        if (anchor.oldZoom != zoom) {
                            sharedScroll.scrollTo(ScoreViewportZoom.anchoredScroll(
                                anchor.scroll, anchor.oldZoom, zoom,
                                anchor.viewportX, sharedScroll.maxValue))
                            pendingZoomAnchor = null
                        }
                    }
                }
                val pinchZoom: (Float, Float) -> Unit = { factor, contentX ->
                    if (ScoreViewportZoom.pinch(zoom, factor) != zoom) {
                        pendingZoomAnchor = ZoomScrollAnchor(sharedScroll.value, zoom,
                            (contentX - sharedScroll.value).coerceIn(0f, viewportPixels.toFloat()))
                        onZoomChange(factor)
                    }
                }
                val soundingBeat = allVisible.asSequence()
                    .filter { it.event is ScoreEvent.Note && it.event.id in playingEventIds }
                    .map { it.event.at.toDouble() }.maxOrNull()
                val focusBeat = if (isPlaying) soundingBeat ?: playQuarterOffset
                    else if (editingFollowEnabled) insertionCursor?.toDouble() else null
                LaunchedEffect(isPlaying, focusBeat, viewportPixels, canvasPixels,
                    sharedScroll.maxValue, meter, onsets) {
                    if (focusBeat != null && sharedScroll.maxValue > 0 && pendingZoomAnchor == null) {
                        val startX = with(density) { notesStartDp(key).dp.toPx() }
                        val endX = canvasPixels.toFloat() - with(density) { 23.dp.toPx() }
                        val axis = NotationSpacing.positions(onsets, layoutMeter,
                            startX, endX, with(density) { 56.dp.toPx() })
                        val focusX = ScoreViewportZoom.screenCoordinate(
                            NotationSpacing.xAt(focusBeat, layoutMeter, startX, endX, axis), zoom)
                        val target = ScoreEditorNavigation.horizontalTarget(
                            focusX, sharedScroll.value, viewportPixels, sharedScroll.maxValue)
                        if (target != sharedScroll.value) sharedScroll.animateScrollTo(target)
                    }
                }
                Row(Modifier.fillMaxWidth()) {
                    Column(Modifier.width(labelWidth)) {
                        rows.forEachIndexed { index, row ->
                            Surface(
                                modifier = Modifier.fillMaxWidth().height(staffViewports[index].heightDp.dp * zoom)
                                    .clickable { onStaff(row.staff.id) },
                                color = if (row.staff.id == activeStaffId)
                                    Color(0xFFE4F4F4) else Color.Transparent,
                                shape = RoundedCornerShape(7.dp)
                            ) {
                                Column(Modifier.padding(horizontal = 5.dp),
                                    verticalArrangement = Arrangement.Center) {
                                    Text(row.partName, style = MaterialTheme.typography.labelSmall,
                                        color = if (row.staff.id == activeStaffId) Accent else Ink,
                                        fontWeight = FontWeight.SemiBold, maxLines = 2,
                                        overflow = TextOverflow.Ellipsis)
                                    Text("Pent. ${row.staffNumber} · ${ScoreEditing.clefAt(row.staff, measureNumber).label}",
                                        style = MaterialTheme.typography.labelSmall, color = Muted,
                                        maxLines = 2)
                                }
                            }
                        }
                    }
                    Column(Modifier.weight(1f).horizontalScroll(sharedScroll, enabled = !dragRangeMode)) {
                        rows.forEachIndexed { index, row ->
                            MeasureCanvas(
                                visible = visibleRows[index],
                                axisMoments = onsets,
                                beamGroups = measures[index]?.let { NotationBeams.groups(it, layoutMeter) }.orEmpty(),
                                clef = ScoreEditing.clefAt(row.staff, measureNumber),
                                meter = meter,
                                layoutMeter = layoutMeter,
                                key = key,
                                playingEventIds = playingEventIds,
                                selectedId = if (row.staff.id == activeStaffId) selectedId else null,
                                multiSelectedIds = multiSelectedIds,
                                selectedPitchIndex = selectedPitchIndex,
                                activeVoice = activeVoice,
                                insertionCursor = if (row.staff.id == activeStaffId) insertionCursor else null,
                                zoom = zoom,
                                onPinch = pinchZoom,
                                dragRangeMode = dragRangeMode,
                                directEntryMode = directEntryMode && row.staff.id == activeStaffId,
                                directDuration = directDuration,
                                availableGaps = if (row.staff.id == activeStaffId) gaps else emptyList(),
                                onDragRange = { voiceNumber, first, last ->
                                    onDragRange(row.staff.id, voiceNumber, first, last)
                                },
                                onDirectNote = { touch -> onDirectNote(row.staff.id, touch) },
                                noteGesturesEnabled = noteGesturesEnabled,
                                onHoldNote = { voice, eventId, pitchIndex ->
                                    onHoldNote(row.staff.id, voice, eventId, pitchIndex)
                                },
                                onPitchPreview = { written -> onPitchPreview(row.staff.id, written) },
                                onPitchDrag = { voice, eventId, pitchIndex, written ->
                                    onPitchDrag(row.staff.id, voice, eventId, pitchIndex, written)
                                },
                                onSelect = { voiceNumber, eventId, pitchIndex ->
                                    onSelect(row.staff.id, voiceNumber, eventId, pitchIndex)
                                },
                                repeatMark = repeatMark,
                                verticalViewport = staffViewports[index],
                                modifier = Modifier.width(canvasWidth * zoom)
                                    .height(staffViewports[index].heightDp.dp * zoom)
                            )
                        }
                    }
                }
            }
            if (gaps.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    gaps.forEach { gap ->
                        FilterChip(selected = gap == activeGap, onClick = { onGap(gap) },
                            label = { Text("V${gap.voiceNumber}: hueco en ${gap.start + Fraction.ONE} · ${gap.length} negras",
                                style = MaterialTheme.typography.labelSmall) })
                    }
                }
            }
        }
    }
}


// Reserve enough room for wide key signatures before the meter and first note.
// This also keeps the G clef and key accidents from overlapping on small screens.
private fun meterCenterDp(key: KeySignature): Float =
    maxOf(118f, if (key.fifths == 0) 0f else 56f + (abs(key.fifths) - 1) * 11f + 36f)

private fun notesStartDp(key: KeySignature): Float = maxOf(155f, meterCenterDp(key) + 40f)

private fun contextExtraWidthDp(key: KeySignature): Float = notesStartDp(key) - 155f

private fun xAtMoment(at: Fraction, meter: Meter, left: Float, right: Float,
                      axis: Map<Fraction, Float>): Float =
    NotationSpacing.xAt(at.toDouble(), meter, left, right, axis)

private fun staffBottomDiatonic(clef: Clef): Int = when (clef) {
    Clef.TREBLE -> 4 * 7 + NoteStep.E.ordinal
    Clef.BASS -> 2 * 7 + NoteStep.G.ordinal
    Clef.ALTO -> 3 * 7 + NoteStep.F.ordinal
}

private fun yAtPitch(pitch: WrittenPitch, clef: Clef, top: Float, space: Float): Float {
    val bottom = top + space * 4f
    val diatonic = pitch.octave * 7 + pitch.pitchClass.step.ordinal
    return bottom - (diatonic - staffBottomDiatonic(clef)) * space / 2f
}

/** Translate a staff's written pitches into the same geometry used by drawing and touch. */
private fun staffCanvasViewport(visible: List<VisibleScoreEvent>, clef: Clef): StaffCanvasViewport {
    val bottomDiatonic = staffBottomDiatonic(clef)
    val offsets = visible.flatMap { item ->
        (item.event as? ScoreEvent.Note)?.pitches.orEmpty().map { pitch ->
            pitch.written.octave * 7 + pitch.written.pitchClass.step.ordinal - bottomDiatonic
        }
    }
    return StaffCanvasViewport.forDiatonicOffsets(offsets)
}

/** Shared geometry is computed in core-score for both hit targets and drawing. */
private fun chordHeadDx(pitches: List<NotatedPitch>, index: Int, up: Boolean, shift: Float): Float =
    NotationChordEngraving.layout(pitches, up)[index].headColumn * shift

@Composable
private fun MeasureCard(
    measure: Measure,
    clef: Clef,
    meter: Meter,
    layoutMeter: Meter,
    key: KeySignature,
    repeatMark: RepeatMark,
    onEditRepeat: () -> Unit,
    onChooseMeasure: () -> Unit,
    focusedMeasure: Boolean,
    isPlaying: Boolean,
    playQuarterOffset: Double,
    playingEventIds: Set<String>,
    selectedId: String?,
    multiSelectedIds: Set<String>,
    selectedPitchIndex: Int,
    activeVoice: Int,
    insertionCursor: Fraction?,
    editingFollowEnabled: Boolean,
    spacing: Float,
    zoom: Float,
    onZoomChange: (Float) -> Unit,
    dragRangeMode: Boolean,
    directEntryMode: Boolean,
    directDuration: Fraction,
    onDragRange: (Int, String, String) -> Unit,
    onDirectNote: (StaffTouchTarget?) -> Unit,
    noteGesturesEnabled: Boolean,
    onHoldNote: (Int, String, Int) -> Unit,
    onPitchPreview: (WrittenPitch) -> Unit,
    onPitchDrag: (Int, String, Int, WrittenPitch) -> Unit,
    activeGap: EntryGap?,
    gaps: List<EntryGap>,
    onGap: (EntryGap) -> Unit,
    onSelect: (Int, String?, Int?) -> Unit
) {
    val displayedVoices = measure.voices.filter { it.number in 1..2 }.sortedBy { it.number }
    val visible = displayedVoices.flatMap { voice ->
        voice.events.map { VisibleScoreEvent(voice.number, it) }
    }
    val verticalViewport = staffCanvasViewport(visible, clef)
    Surface(
        color = if (isPlaying) Color(0xFFE7F8F5) else Color.White,
        shape = RoundedCornerShape(14.dp), shadowElevation = 2.dp
    ) {
        Column(Modifier.fillMaxWidth().padding(vertical = 7.dp, horizontal = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onChooseMeasure,
                    contentPadding = PaddingValues(horizontal = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (focusedMeasure) Text("● ", color = Accent)
                        Text("COMPÁS ${measure.number}", color = Accent,
                            fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelMedium)
                    }
                }
                TextButton(onClick = onEditRepeat, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text(if (repeatMark == RepeatMark()) "|: :|" else repeatMark.label(),
                        style = MaterialTheme.typography.labelSmall)
                }
                Spacer(Modifier.weight(1f))
                Text("${if (meter != layoutMeter) "Anacrusa · " else ""}$meter  ·  ${KeyCatalog.name(key)}", color = Muted,
                    style = MaterialTheme.typography.labelSmall)
            }
            Spacer(Modifier.height(2.dp))
            BoxWithConstraints {
                val onsets = visible.map { it.event.at }.distinct().sorted()
                val width = maxOf(maxWidth,
                    (235f + contextExtraWidthDp(key) + max(1, onsets.size) * 57f * spacing).dp)
                val staffScroll = rememberScrollState()
                val density = LocalDensity.current
                val viewportPixels = with(density) { maxWidth.roundToPx() }
                val staffPixels = with(density) { width.roundToPx() }
                var pendingZoomAnchor by remember { mutableStateOf<ZoomScrollAnchor?>(null) }
                LaunchedEffect(zoom, staffScroll.maxValue) {
                    pendingZoomAnchor?.let { anchor ->
                        if (anchor.oldZoom != zoom) {
                            staffScroll.scrollTo(ScoreViewportZoom.anchoredScroll(
                                anchor.scroll, anchor.oldZoom, zoom,
                                anchor.viewportX, staffScroll.maxValue))
                            pendingZoomAnchor = null
                        }
                    }
                }
                val pinchZoom: (Float, Float) -> Unit = { factor, contentX ->
                    if (ScoreViewportZoom.pinch(zoom, factor) != zoom) {
                        pendingZoomAnchor = ZoomScrollAnchor(staffScroll.value, zoom,
                            (contentX - staffScroll.value).coerceIn(0f, viewportPixels.toFloat()))
                        onZoomChange(factor)
                    }
                }
                // Follow the most recently attacked *audible* note rather than always
                // following the clock: a long held note must stay in view. During
                // rests follow the rhythmic playhead so that the next note appears.
                val soundingBeat = visible.asSequence()
                    .filter { it.event is ScoreEvent.Note && it.event.id in playingEventIds }
                    .map { it.event.at.toDouble() }.maxOrNull()
                val focusBeat = if (isPlaying) soundingBeat ?: playQuarterOffset
                    else if (editingFollowEnabled) insertionCursor?.toDouble() else null
                LaunchedEffect(isPlaying, focusBeat, viewportPixels, staffPixels,
                    staffScroll.maxValue, meter, onsets) {
                    if (focusBeat != null && staffScroll.maxValue > 0 && pendingZoomAnchor == null) {
                        val startX = with(density) { notesStartDp(key).dp.toPx() }
                        val endX = staffPixels.toFloat() - with(density) { 23.dp.toPx() }
                        val axis = NotationSpacing.positions(onsets, layoutMeter,
                            startX, endX, with(density) { 56.dp.toPx() })
                        val focusX = ScoreViewportZoom.screenCoordinate(
                            NotationSpacing.xAt(focusBeat, layoutMeter, startX, endX, axis), zoom)
                        val target = ScoreEditorNavigation.horizontalTarget(
                            focusX, staffScroll.value, viewportPixels, staffScroll.maxValue)
                        if (target != staffScroll.value) staffScroll.animateScrollTo(target)
                    }
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(staffScroll, enabled = !dragRangeMode)) {
                    MeasureCanvas(visible, onsets, NotationBeams.groups(measure, layoutMeter), clef, meter, layoutMeter, key, playingEventIds,
                        selectedId, multiSelectedIds, selectedPitchIndex, activeVoice,
                        insertionCursor, zoom, pinchZoom, dragRangeMode, directEntryMode,
                        directDuration, gaps, onDragRange, onDirectNote,
                        noteGesturesEnabled, onHoldNote, onPitchPreview, onPitchDrag, onSelect,
                        repeatMark, verticalViewport,
                        Modifier.width(width * zoom).height(verticalViewport.heightDp.dp * zoom))
                }
            }
            if (gaps.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    gaps.forEach { gap ->
                        FilterChip(selected = gap == activeGap, onClick = { onGap(gap) },
                            label = { Text("V${gap.voiceNumber}: hueco en ${gap.start + Fraction.ONE} · ${gap.length} negras",
                                style = MaterialTheme.typography.labelSmall) })
                    }
                }
            }
            displayedVoices.forEach { voice ->
                Row(Modifier.fillMaxWidth().padding(top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Voz ${voice.number} ${if (voice.number == 1) "↑" else "↓"}",
                        style = MaterialTheme.typography.labelSmall, color = if (activeVoice == voice.number) Accent else Muted,
                        fontWeight = FontWeight.SemiBold)
                    if (voice.events.isEmpty()) {
                        Text(" · sin eventos", style = MaterialTheme.typography.labelSmall, color = Muted)
                    }
                }
                if (voice.events.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        voice.events.forEachIndexed { index, event ->
                            FilterChip(selected = selectedId == event.id || event.id in multiSelectedIds,
                                onClick = { onSelect(voice.number, event.id, 0) },
                                label = { Text("${index + 1}: ${eventDescription(event)}",
                                    maxLines = 1, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.heightIn(min = 40.dp))
                        }
                    }
                }
            }
        }
    }
}

private data class PitchDragPreview(val eventId: String, val pitchIndex: Int, val written: WrittenPitch)

private data class CanvasTouchHit(val voice: Int, val id: String, val pitchIndex: Int?, val x: Float, val y: Float)

/** Same note-head coordinates for tap and one-finger range selection, at any zoom. */
private fun canvasTouchHit(
    point: Offset, logicalWidth: Float, density: Float,
    visible: List<VisibleScoreEvent>, onsets: List<Fraction>,
    meter: Meter, key: KeySignature, clef: Clef, activeVoice: Int,
    verticalViewport: StaffCanvasViewport,
    onlyVoice: Int? = null, byTimeOnly: Boolean = false
): CanvasTouchHit? {
    val left = notesStartDp(key) * density
    val right = logicalWidth - 23f * density
    if (point.x < left - 28f * density || point.x > right + 28f * density) return null
    val top = verticalViewport.staffTopDp * density
    val space = StaffCanvasViewport.STAFF_SPACE_DP * density
    val axis = NotationSpacing.positions(onsets, meter, left, right, 56f * density)
    val polyphony = visible.map { it.voiceNumber to it.event }
    val unison = NotationChordEngraving.sharedUnisonIdsForNotes(visible.mapNotNull { item ->
        (item.event as? ScoreEvent.Note)?.let { item.voiceNumber to it }
    })
    val candidates = visible.filter { onlyVoice == null || it.voiceNumber == onlyVoice }.flatMap { item ->
        val x = xAtMoment(item.event.at, meter, left, right, axis) +
            NotationChordEngraving.voiceOffset(item.voiceNumber,
                item.event.id in unison, 7f * density, 6f * density)
        when (val event = item.event) {
            is ScoreEvent.Rest -> listOf(CanvasTouchHit(item.voiceNumber, event.id, null, x,
                top + NotationPolyphonyEngraving.restYSpaces(event, item.voiceNumber, polyphony, clef) * space))
            is ScoreEvent.Note -> event.pitches.mapIndexed { index, pitch ->
                CanvasTouchHit(item.voiceNumber, event.id, index,
                    x + chordHeadDx(event.pitches, index, item.voiceNumber == 1, 11f * density),
                    yAtPitch(pitch.written, clef, top, space))
            }
        }
    }
    return candidates.filter { candidate ->
        byTimeOnly || (abs(candidate.x - point.x) <= 28f * density &&
            abs(candidate.y - point.y) <= 15f * density)
    }.minByOrNull { candidate ->
        val dx = abs(candidate.x - point.x)
        if (byTimeOnly) dx
        else dx * dx + abs(candidate.y - point.y) * abs(candidate.y - point.y) * 1.6f -
            if (candidate.voice == activeVoice) 10f * density else 0f
    }
}

@Composable
private fun MeasureCanvas(
    visible: List<VisibleScoreEvent>,
    axisMoments: List<Fraction>,
    beamGroups: List<NotationBeamGroup>,
    clef: Clef,
    meter: Meter,
    layoutMeter: Meter,
    key: KeySignature,
    playingEventIds: Set<String>,
    selectedId: String?,
    multiSelectedIds: Set<String>,
    selectedPitchIndex: Int,
    activeVoice: Int,
    insertionCursor: Fraction?,
    zoom: Float,
    onPinch: (Float, Float) -> Unit,
    dragRangeMode: Boolean,
    directEntryMode: Boolean,
    directDuration: Fraction,
    availableGaps: List<EntryGap>,
    onDragRange: (Int, String, String) -> Unit,
    onDirectNote: (StaffTouchTarget?) -> Unit,
    noteGesturesEnabled: Boolean,
    onHoldNote: (Int, String, Int) -> Unit,
    onPitchPreview: (WrittenPitch) -> Unit,
    onPitchDrag: (Int, String, Int, WrittenPitch) -> Unit,
    onSelect: (Int, String?, Int?) -> Unit,
    repeatMark: RepeatMark,
    verticalViewport: StaffCanvasViewport,
    modifier: Modifier
) {
    val currentOnPinch by rememberUpdatedState(onPinch)
    val currentOnPitchPreview by rememberUpdatedState(onPitchPreview)
    var draggedPreviewIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pitchDragPreview by remember { mutableStateOf<PitchDragPreview?>(null) }
    val polyphonyEvents = visible.map { it.voiceNumber to it.event }
    val unisonNoteIds = NotationChordEngraving.sharedUnisonIdsForNotes(
        visible.mapNotNull { item ->
            (item.event as? ScoreEvent.Note)?.let { item.voiceNumber to it }
        }
    )
    Canvas(modifier
        .semantics {
            contentDescription = "Pentagrama: toque corto para editar; mantener pulsada la nota para dinamicas; arrastrar verticalmente para cambiar la altura escuchando cada semitono; piano sobre nota seleccionada para sustituir su altura."
        }
        .pointerInput(visible, axisMoments, layoutMeter, key, clef, activeVoice, zoom,
            directEntryMode, directDuration, availableGaps, dragRangeMode) {
            // Range mode uses drag selection; ordinary mode uses tap/long press.
            // A separate recognizer below handles pitch drags from noteheads only.
            if (dragRangeMode) {
                var firstHit: CanvasTouchHit? = null
                var lastHit: CanvasTouchHit? = null
                detectDragGestures(
                    onDragStart = { start ->
                        val point = Offset(ScoreViewportZoom.logicalCoordinate(start.x, zoom),
                            ScoreViewportZoom.logicalCoordinate(start.y, zoom))
                        firstHit = canvasTouchHit(point,
                            ScoreViewportZoom.logicalCoordinate(size.width.toFloat(), zoom), density,
                            visible, axisMoments, layoutMeter, key, clef, activeVoice,
                            verticalViewport)
                        lastHit = firstHit
                        draggedPreviewIds = firstHit?.let { setOf(it.id) } ?: emptySet()
                    },
                    onDragEnd = {
                        val first = firstHit
                        val last = lastHit
                        if (first != null && last != null)
                            onDragRange(first.voice, first.id, last.id)
                        firstHit = null
                        lastHit = null
                        draggedPreviewIds = emptySet()
                    },
                    onDragCancel = {
                        firstHit = null
                        lastHit = null
                        draggedPreviewIds = emptySet()
                    },
                    onDrag = { change, _ ->
                        val first = firstHit
                        if (first != null) {
                            val point = Offset(ScoreViewportZoom.logicalCoordinate(change.position.x, zoom),
                                ScoreViewportZoom.logicalCoordinate(change.position.y, zoom))
                            lastHit = canvasTouchHit(point,
                                ScoreViewportZoom.logicalCoordinate(size.width.toFloat(), zoom), density,
                                visible, axisMoments, layoutMeter, key, clef, activeVoice,
                                verticalViewport, onlyVoice = first.voice, byTimeOnly = true) ?: lastHit
                            val last = lastHit
                            val firstEvent = visible.firstOrNull { it.event.id == first.id }?.event
                            val lastEvent = visible.firstOrNull { it.event.id == last?.id }?.event
                            if (firstEvent != null && lastEvent != null) {
                                val from = minOf(firstEvent.at, lastEvent.at)
                                val to = maxOf(firstEvent.at, lastEvent.at)
                                draggedPreviewIds = visible.filter { it.voiceNumber == first.voice &&
                                    it.event.at >= from && it.event.at <= to }.map { it.event.id }.toSet()
                            }
                            change.consume()
                        }
                    }
                )
            } else {
            detectTapGestures(
                onLongPress = { screenPoint ->
                    if (noteGesturesEnabled) {
                        val point = Offset(ScoreViewportZoom.logicalCoordinate(screenPoint.x, zoom),
                            ScoreViewportZoom.logicalCoordinate(screenPoint.y, zoom))
                        val hit = canvasTouchHit(point,
                            ScoreViewportZoom.logicalCoordinate(size.width.toFloat(), zoom), density,
                            visible, axisMoments, layoutMeter, key, clef, activeVoice,
                            verticalViewport)
                        if (hit != null && hit.pitchIndex != null &&
                            visible.any { it.event.id == hit.id && it.event is ScoreEvent.Note }) {
                            onHoldNote(hit.voice, hit.id, hit.pitchIndex)
                        }
                    }
                },
                onTap = { screenPoint ->
                val point = Offset(ScoreViewportZoom.logicalCoordinate(screenPoint.x, zoom),
                    ScoreViewportZoom.logicalCoordinate(screenPoint.y, zoom))
                val hit = canvasTouchHit(point,
                    ScoreViewportZoom.logicalCoordinate(size.width.toFloat(), zoom), density,
                    visible, axisMoments, layoutMeter, key, clef, activeVoice,
                    verticalViewport)
                when {
                    hit != null -> onSelect(hit.voice, hit.id, hit.pitchIndex)
                    directEntryMode -> {
                        val left = notesStartDp(key).dp.toPx()
                        val right = ScoreViewportZoom.logicalCoordinate(size.width.toFloat(), zoom) - 23.dp.toPx()
                        if (point.x in (left - 12.dp.toPx())..(right + 12.dp.toPx()) &&
                            StaffCanvasViewport.includesTouchY(point.y / density, verticalViewport)) {
                            onDirectNote(ScoreTouchEditing.at(point.x, point.y, left, right,
                                verticalViewport.staffTopDp.dp.toPx(), 16.dp.toPx(), clef, key, layoutMeter,
                                directDuration, axisMoments, availableGaps))
                        }
                    }
                    else -> onSelect(activeVoice, null, null)
                }
            }
            )
            }
        }
        // A drag begins only over a note head. Otherwise the score can scroll
        // normally, and the previous tap-to-edit behavior remains unchanged.
        .pointerInput(visible, axisMoments, layoutMeter, key, clef, zoom,
            verticalViewport, noteGesturesEnabled, dragRangeMode, activeVoice) {
            if (noteGesturesEnabled && !dragRangeMode) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = Offset(ScoreViewportZoom.logicalCoordinate(down.position.x, zoom),
                        ScoreViewportZoom.logicalCoordinate(down.position.y, zoom))
                    val hit = canvasTouchHit(start,
                        ScoreViewportZoom.logicalCoordinate(size.width.toFloat(), zoom), density,
                        visible, axisMoments, layoutMeter, key, clef, activeVoice,
                        verticalViewport)
                    val note = visible.firstOrNull { it.event.id == hit?.id }?.event as? ScoreEvent.Note
                    val index = hit?.pitchIndex
                    if (note != null && hit != null && index != null && index in note.pitches.indices) {
                        val original = note.pitches[index].written
                        // Physical drag sensitivity stays constant at any zoom.
                        val perSemitone = 18.dp.toPx()
                        var distance = 0f
                        var lastAuditionMidi = original.chromaticMidi
                        val startDrag = awaitVerticalTouchSlopOrCancellation(down.id) { change, _ ->
                            distance = change.position.y - down.position.y
                            change.consume()
                        }
                        if (startDrag != null) {
                            fun updatePreview() {
                                val next = ScorePitchDrag.preview(original, distance, perSemitone, key)
                                pitchDragPreview = PitchDragPreview(hit.id, index, next)
                                if (next.chromaticMidi != lastAuditionMidi) {
                                    lastAuditionMidi = next.chromaticMidi
                                    // No repeated audio within one semitone; changes are
                                    // heard through the selected staff's instrument.
                                    currentOnPitchPreview(next)
                                }
                            }
                            updatePreview()
                            val completed = verticalDrag(startDrag.id) { change ->
                                distance = change.position.y - down.position.y
                                updatePreview()
                                change.consume()
                            }
                            val moved = pitchDragPreview?.written
                            pitchDragPreview = null
                            if (completed && moved != null && moved != original) {
                                onPitchDrag(hit.voice, hit.id, index, moved)
                            }
                        }
                    }
                }
            }
        }
        // Two-finger pinch is independent of one-finger note editing.
        // Drags starting outside noteheads remain available for score scrolling.
        .pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                do {
                    val gesture = awaitPointerEvent()
                    if (gesture.changes.count { it.pressed } >= 2) {
                        val factor = gesture.calculateZoom()
                        if (factor.isFinite() && factor > 0f && abs(factor - 1f) > 0.001f) {
                            currentOnPinch(factor, gesture.calculateCentroid().x)
                            gesture.changes.forEach { it.consume() }
                        }
                    }
                } while (gesture.changes.any { it.pressed })
            }
        }
    ) {
        val logicalWidth = ScoreViewportZoom.logicalCoordinate(size.width, zoom)
        scale(scaleX = zoom, scaleY = zoom, pivot = Offset.Zero) {
        val left = 5.dp.toPx()
        val startX = notesStartDp(key).dp.toPx()
        val endX = logicalWidth - 23.dp.toPx()
        val axis = NotationSpacing.positions(axisMoments, layoutMeter, startX, endX, 56.dp.toPx())
        val top = verticalViewport.staffTopDp.dp.toPx()
        val space = StaffCanvasViewport.STAFF_SPACE_DP.dp.toPx()
        val bottom = top + space * 4f
        repeat(5) { line ->
            val y = top + line * space
            drawLine(Ink.copy(alpha = 0.78f), Offset(left, y), Offset(endX, y), 1.05.dp.toPx())
        }
        drawLine(Ink, Offset(endX + 8.dp.toPx(), top), Offset(endX + 8.dp.toPx(), bottom), 1.3.dp.toPx())
        if (repeatMark.repeatStart) {
            drawLine(Ink, Offset(left + 3.dp.toPx(), top), Offset(left + 3.dp.toPx(), bottom), 3.dp.toPx())
            drawLine(Ink, Offset(left + 9.dp.toPx(), top), Offset(left + 9.dp.toPx(), bottom), 1.dp.toPx())
            drawCircle(Ink, 2.3.dp.toPx(), Offset(left + 15.dp.toPx(), top + 1.5f * space))
            drawCircle(Ink, 2.3.dp.toPx(), Offset(left + 15.dp.toPx(), top + 2.5f * space))
        }
        if (repeatMark.repeatEnd) {
            drawLine(Ink, Offset(endX + 8.dp.toPx(), top), Offset(endX + 8.dp.toPx(), bottom), 3.2.dp.toPx())
            drawLine(Ink, Offset(endX + 2.dp.toPx(), top), Offset(endX + 2.dp.toPx(), bottom), 1.dp.toPx())
            drawCircle(Ink, 2.3.dp.toPx(), Offset(endX - 4.dp.toPx(), top + 1.5f * space))
            drawCircle(Ink, 2.3.dp.toPx(), Offset(endX - 4.dp.toPx(), top + 2.5f * space))
        }
        if (repeatMark.ending != null) {
            val bracketY = top - 17.dp.toPx()
            val bracketFrom = left + 2.dp.toPx()
            val bracketTo = endX + 8.dp.toPx()
            drawLine(Ink, Offset(bracketFrom, bracketY), Offset(bracketTo, bracketY), 1.2.dp.toPx())
            if (repeatMark.endingStart) {
                drawLine(Ink, Offset(bracketFrom, bracketY), Offset(bracketFrom, bracketY + 9.dp.toPx()), 1.2.dp.toPx())
            }
            if (repeatMark.endingEnd) {
                drawLine(Ink, Offset(bracketTo, bracketY), Offset(bracketTo, bracketY + 9.dp.toPx()), 1.2.dp.toPx())
            }
        }
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(23, 52, 81)
            textSize = 17.sp.toPx()
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        if (repeatMark.endingStart) {
            paint.textSize = 12.sp.toPx()
            drawContext.canvas.nativeCanvas.drawText("${repeatMark.ending}.",
                left + 9.dp.toPx(), top - 20.dp.toPx(), paint)
            paint.textSize = 17.sp.toPx()
        }
        ScoreGlyphs.drawClef(drawContext.canvas.nativeCanvas,
            clef, left + 24.dp.toPx(), top, space, paint.color)
        val meterX = meterCenterDp(key).dp.toPx()
        drawContext.canvas.nativeCanvas.drawText(meter.numerator.toString(), meterX, top + 1.7f * space, paint)
        drawContext.canvas.nativeCanvas.drawText(meter.denominator.toString(), meterX, top + 3.5f * space, paint)

        val sharpSteps = listOf(NoteStep.F, NoteStep.C, NoteStep.G, NoteStep.D, NoteStep.A, NoteStep.E, NoteStep.B)
        val flatSteps = listOf(NoteStep.B, NoteStep.E, NoteStep.A, NoteStep.D, NoteStep.G, NoteStep.C, NoteStep.F)
        val steps = if (key.fifths > 0) sharpSteps.take(key.fifths) else flatSteps.take(-key.fifths)
        val sharpOctaves = when (clef) {
            Clef.TREBLE -> listOf(5, 5, 5, 5, 4, 5, 4)
            Clef.BASS -> listOf(3, 3, 3, 3, 2, 3, 2)
            Clef.ALTO -> listOf(4, 4, 4, 4, 3, 4, 3)
        }
        val flatOctaves = when (clef) {
            Clef.TREBLE -> listOf(4, 5, 4, 5, 4, 5, 4)
            Clef.BASS -> listOf(2, 3, 2, 3, 2, 3, 2)
            Clef.ALTO -> listOf(3, 4, 3, 4, 3, 4, 3)
        }
        val octaves = if (key.fifths > 0) sharpOctaves else flatOctaves
        steps.forEachIndexed { index, step ->
            val y = yAtPitch(WrittenPitch(SpelledPitchClass(step), octaves[index]), clef, top, space)
            ScoreGlyphs.drawAccidental(drawContext.canvas.nativeCanvas,
                if (key.fifths > 0) 1 else -1,
                (56 + index * 11).dp.toPx(), y, space / 12f, paint.color)
        }
        val cursorX = insertionCursor?.let { xAtMoment(it, layoutMeter, startX, endX, axis) }
        if (cursorX != null) {
            drawLine(Accent.copy(alpha = 0.75f), Offset(cursorX, top - 14.dp.toPx()),
                Offset(cursorX, bottom + 19.dp.toPx()), strokeWidth = 1.8.dp.toPx())
            paint.textSize = 12.sp.toPx()
            paint.color = android.graphics.Color.rgb(5, 127, 131)
            drawContext.canvas.nativeCanvas.drawText("V$activeVoice", cursorX + 3.dp.toPx(), top - 17.dp.toPx(), paint)
        }
        val accidentalPlan = NotationAccidentalEngraving.planEvents(polyphonyEvents, key)
        val notesById = visible.mapNotNull { item ->
            (item.event as? ScoreEvent.Note)?.let { item.event.id to item }
        }.toMap()
        // Within a bar a tie must reach the following note head, not the barline.
        val tieNextWithinBar = visible.groupBy { it.voiceNumber }.values.flatMap { voiceItems ->
            voiceItems.sortedBy { it.event.at }.zipWithNext().mapNotNull { (a, b) ->
                val before = a.event as? ScoreEvent.Note
                val after = b.event as? ScoreEvent.Note
                if (before?.tiedToNext == true && after?.tiedFromPrevious == true &&
                    before.at + before.duration == after.at && before.pitches == after.pitches)
                    listOf(before.id to b) else emptyList()
            }.flatten()
        }.toMap()
        val tieContinuationIds = tieNextWithinBar.values.map { it.event.id }.toSet()
        // A common, flat beam tip lets unequal chord heights share one real beam.
        val groupTips = beamGroups.mapNotNull { group ->
            val notes = group.noteIds.mapNotNull { notesById[it]?.event as? ScoreEvent.Note }
            if (notes.size != group.noteIds.size || notes.any { it.pitches.isEmpty() }) null
            else {
                val ys = notes.flatMap { note -> note.pitches.map { pitch ->
                    yAtPitch(pitch.written, clef, top, space)
                } }
                val tip = if (group.voiceNumber == 1) ys.min() - 31.dp.toPx()
                    else ys.max() + 31.dp.toPx()
                group to tip
            }
        }.toMap()
        val noteBeamTips = buildMap<String, Float> {
            groupTips.forEach { (group, tip) -> group.noteIds.forEach { put(it, tip) } }
        }
        val notePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 17.sp.toPx()
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
        visible.sortedWith(compareBy<VisibleScoreEvent>({ it.event.at }, { it.voiceNumber })).forEach { item ->
            val event = item.event
            val x = xAtMoment(event.at, meter, startX, endX, axis) +
                NotationChordEngraving.voiceOffset(item.voiceNumber,
                    event.id in unisonNoteIds, 7.dp.toPx(), 6.dp.toPx())
            val selected = event.id == selectedId || event.id in multiSelectedIds || event.id in draggedPreviewIds
            val notation = NotationDurations.ofLength(event.duration)
            // Audible note heads, stems, dots and ties are red; rests remain dark.
            // Playback takes priority over the blue editing selection.
            val ink = if (event is ScoreEvent.Note && event.id in playingEventIds) PlayingRed
                else if (selected) Accent
                else if (item.voiceNumber == activeVoice) Ink else Ink.copy(alpha = 0.58f)
            if (selected) {
                drawLine(Accent.copy(alpha = 0.16f), Offset(x, top - 13.dp.toPx()),
                    Offset(x, bottom + 38.dp.toPx()), strokeWidth = 27.dp.toPx())
            }
            when (event) {
                is ScoreEvent.Rest -> {
                    // The SAME rest glyph and collision-free vertical plan are used in PDF.
                    val y = top + NotationPolyphonyEngraving.restYSpaces(
                        event, item.voiceNumber, polyphonyEvents, clef) * space
                    ScoreGlyphs.drawRest(drawContext.canvas.nativeCanvas,
                        x, y, space, event.duration, ink.toArgb())
                }
                is ScoreEvent.Note -> {
                    val paintedDots = mutableSetOf<Int>()
                    val figureLength = notation?.base ?: event.duration
                    val up = item.voiceNumber == 1
                    val headPlan = NotationChordEngraving.layout(event.pitches, up)
                    val extremeY = if (up) event.pitches.maxOf {
                        yAtPitch(it.written, clef, top, space)
                    } else event.pitches.minOf { yAtPitch(it.written, clef, top, space) }
                    // Opposite the stem: under an up-stem chord, above a down-stem chord.
                    val markY = extremeY + (if (up) 15.dp.toPx() else -15.dp.toPx())
                    notePaint.color = ink.toArgb()
                    if (NoteArticulation.STACCATO in event.articulations) {
                        drawCircle(ink, 2.dp.toPx(), Offset(x, markY))
                    }
                    if (NoteArticulation.TENUTO in event.articulations) {
                        drawLine(ink, Offset(x - 5.dp.toPx(), markY),
                            Offset(x + 5.dp.toPx(), markY), 1.8.dp.toPx())
                    }
                    val hasNearMark = NoteArticulation.STACCATO in event.articulations ||
                        NoteArticulation.TENUTO in event.articulations
                    val accentY = markY + (if (hasNearMark)
                        (if (up) 14.dp.toPx() else -14.dp.toPx()) else 0f)
                    if (NoteArticulation.ACCENT in event.articulations) {
                        drawContext.canvas.nativeCanvas.drawText(">", x - 5.dp.toPx(),
                            accentY + 5.dp.toPx(), notePaint)
                    }
                    event.dynamic?.let { mark ->
                        notePaint.textSize = 14.sp.toPx()
                        val baseline = bottom + (if (item.voiceNumber == 1) 29.dp.toPx() else 37.dp.toPx())
                        val belowArticulation = if (up && event.articulations.isNotEmpty())
                            (if (NoteArticulation.ACCENT in event.articulations) accentY else markY) +
                                17.dp.toPx() else baseline
                        drawContext.canvas.nativeCanvas.drawText(mark.symbol, x - 7.dp.toPx(),
                            maxOf(baseline, belowArticulation), notePaint)
                        notePaint.textSize = 17.sp.toPx()
                    }
                    val leftmostHead = headPlan.minOf { it.headColumn }
                    val rightmostHead = headPlan.maxOf { it.headColumn }
                    event.pitches.forEachIndexed { pitchIndex, pitch ->
                    val y = yAtPitch(pitch.written, clef, top, space)
                    val headX = x + headPlan[pitchIndex].headColumn * 11.dp.toPx()
                    if (selected && (event.id in multiSelectedIds || pitchIndex == selectedPitchIndex)) {
                        drawCircle(Accent.copy(alpha = 0.25f), 12.dp.toPx(), center = Offset(headX, y))
                    }
                    var ledger = bottom + space
                    while (y >= ledger - 1.dp.toPx()) {
                        drawLine(Ink, Offset(headX - 13.dp.toPx(), ledger), Offset(headX + 13.dp.toPx(), ledger), 1.1.dp.toPx())
                        ledger += space
                    }
                    ledger = top - space
                    while (y <= ledger + 1.dp.toPx()) {
                        drawLine(Ink, Offset(headX - 13.dp.toPx(), ledger), Offset(headX + 13.dp.toPx(), ledger), 1.1.dp.toPx())
                        ledger -= space
                    }
                    // A dotted half still uses a HALF note head; compare base length,
                    // not the extended duration (e.g. 3/2 is a dotted QUARTER).
                    val outlined = figureLength >= Fraction.of(2)
                    rotate(-17f, pivot = Offset(headX, y)) {
                        drawOval(ink, Offset(headX - 7.7.dp.toPx(), y - 5.2.dp.toPx()),
                            Size(15.4.dp.toPx(), 10.4.dp.toPx()))
                        if (outlined) drawOval(Color.White, Offset(headX - 5.2.dp.toPx(), y - 3.1.dp.toPx()),
                            Size(10.4.dp.toPx(), 6.2.dp.toPx()))
                    }
                    // Dots are visible for notes AND rests. On a staff line the dot
                    // is engraved in the space above; double dots are side by side.
                    if (notation != null && notation.dots > 0) {
                        val diatonic = pitch.written.octave * 7 + pitch.written.pitchClass.step.ordinal
                        val onLine = (diatonic - staffBottomDiatonic(clef)) % 2 == 0
                        val dotY = if (onLine) y - space / 2f else y
                        if (paintedDots.add(dotY.toInt())) {
                            repeat(notation.dots) { dotIndex ->
                                drawCircle(ink, radius = 2.2.dp.toPx(),
                                    center = Offset(x + rightmostHead * 11.dp.toPx() +
                                        (17 + dotIndex * 8).dp.toPx(), dotY))
                            }
                        }
                    }
                    val written = pitch.written
                    val alteration = written.pitchClass.alteration
                    accidentalPlan.column(event.id, pitchIndex)?.let { lane ->
                        val glyphScale = space / 10f
                        val glyphWidth = if (kotlin.math.abs(alteration) == 2) 12f else 0f
                        ScoreGlyphs.drawAccidental(drawContext.canvas.nativeCanvas,
                            alteration, x + leftmostHead * 11.dp.toPx() -
                                (30 + lane * 25).dp.toPx() - glyphWidth * glyphScale / 2f,
                            y, glyphScale, ink.toArgb())
                    }
                    val tieY = y + NotationPolyphonyEngraving.tieOffsetSpaces(
                        event, pitchIndex, item.voiceNumber) * space
                    val tieMiddle = if (item.voiceNumber == 1) 13.dp.toPx() else -13.dp.toPx()
                    if (event.tiedFromPrevious && event.id !in tieContinuationIds) {
                        val tie = Path().apply {
                            moveTo(startX - 9.dp.toPx(), tieY)
                            quadraticTo((startX + headX) / 2f, tieY + tieMiddle, headX - 7.dp.toPx(), tieY)
                        }
                        drawPath(tie, ink, style = Stroke(width = 1.3.dp.toPx()))
                    }
                    if (event.tiedToNext) {
                        val next = tieNextWithinBar[event.id]
                        val nextHeadX = next?.let { continuation ->
                            val note = continuation.event as ScoreEvent.Note
                            val columns = NotationChordEngraving.layout(note.pitches, item.voiceNumber == 1)
                            xAtMoment(note.at, layoutMeter, startX, endX, axis) +
                                NotationChordEngraving.voiceOffset(item.voiceNumber,
                                    note.id in unisonNoteIds, 7.dp.toPx(), 6.dp.toPx()) +
                                columns[pitchIndex].headColumn * 11.dp.toPx()
                        }
                        val toX = (nextHeadX?.minus(7.dp.toPx()) ?: endX)
                        if (toX > headX + 8.dp.toPx()) {
                            val tie = Path().apply {
                                moveTo(headX + 7.dp.toPx(), tieY)
                                quadraticTo((headX + toX) / 2f, tieY + tieMiddle, toX, tieY)
                            }
                            drawPath(tie, ink, style = Stroke(width = 1.3.dp.toPx()))
                        }
                    }
                    }
                    // One stem for the whole chord; previously each pitch got a stem.
                    if (figureLength < Fraction.of(4) && event.pitches.isNotEmpty()) {
                        val up = item.voiceNumber == 1
                        val ys = event.pitches.map { yAtPitch(it.written, clef, top, space) }
                        val stemStartY = if (up) ys.max() else ys.min()
                        val stemX = x + (if (up) 7.dp.toPx() else -7.dp.toPx())
                        val tip = noteBeamTips[event.id] ?: if (up) ys.min() - 31.dp.toPx()
                            else ys.max() + 31.dp.toPx()
                        drawLine(ink, Offset(stemX, stemStartY), Offset(stemX, tip), 1.5.dp.toPx())
                        if (event.id !in noteBeamTips) {
                            val flags = NotationBeams.beamLevel(event.duration).let { level ->
                                if (level == 0 && figureLength < Fraction.ONE) 1 else level
                            }
                            repeat(flags) { flag ->
                                val flagY = tip + (if (up) 1f else -1f) * flag * 6.dp.toPx()
                                drawLine(ink, Offset(stemX, flagY),
                                    Offset(stemX + (if (up) 11.dp.toPx() else -11.dp.toPx()),
                                        flagY + (if (up) 14.dp.toPx() else -14.dp.toPx())),
                                    strokeWidth = 1.8.dp.toPx())
                            }
                        }
                    }
                }
            }
        }
        // Primary beams and the secondary levels/partial hooks of shorter values.
        groupTips.forEach { (group, tip) ->
            val up = group.voiceNumber == 1
            val stemShift = if (up) 7.dp.toPx() else -7.dp.toPx()
            val xs = group.noteIds.map { id ->
                val item = notesById.getValue(id)
                xAtMoment(item.event.at, meter, startX, endX, axis) +
                    NotationChordEngraving.voiceOffset(item.voiceNumber,
                        item.event.id in unisonNoteIds, 7.dp.toPx(), 6.dp.toPx()) + stemShift
            }
            val ink = if (group.voiceNumber == activeVoice) Ink else Ink.copy(alpha = 0.58f)
            for (i in 0 until xs.lastIndex) {
                drawLine(ink, Offset(xs[i], tip), Offset(xs[i + 1], tip),
                    strokeWidth = 4.dp.toPx())
            }
            for (level in 2..3) {
                val beamY = tip + (if (up) 1f else -1f) * (level - 1) * 6.dp.toPx()
                for (i in group.noteIds.indices) {
                    if (group.levels[i] < level) continue
                    val leftConnected = i > 0 && group.levels[i - 1] >= level
                    val rightConnected = i < xs.lastIndex && group.levels[i + 1] >= level
                    if (rightConnected) {
                        drawLine(ink, Offset(xs[i], beamY), Offset(xs[i + 1], beamY),
                            strokeWidth = 3.4.dp.toPx())
                    } else if (!leftConnected) {
                        val direction = if (i < xs.lastIndex) 1f else -1f
                        val neighbor = if (i < xs.lastIndex) xs[i + 1] else xs[i - 1]
                        val stub = minOf(10.dp.toPx(), abs(neighbor - xs[i]) * 0.42f)
                        drawLine(ink, Offset(xs[i], beamY), Offset(xs[i] + direction * stub, beamY),
                            strokeWidth = 3.4.dp.toPx())
                    }
                }
            }
        }
        // Tuplet group numbers are drawn on the music canvas (and in vector PDF),
        // not as fixed UI overlays that move incorrectly while scrolling/zooming.
        val tupletMeasure = Measure("draw", 1, visible.groupBy { it.voiceNumber }
            .map { (number, events) -> Voice("draw-$number", number, events.map { it.event }) })
        val tupletPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Ink.toArgb()
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            textSize = 14.sp.toPx()
            textAlign = android.graphics.Paint.Align.CENTER
        }
        NotationTuplets.groups(tupletMeasure).forEach { group ->
            val members = group.eventIds.mapNotNull { id ->
                visible.firstOrNull { it.event.id == id }?.let { item ->
                    xAtMoment(item.event.at, meter, startX, endX, axis) +
                        NotationChordEngraving.voiceOffset(item.voiceNumber,
                            item.event.id in unisonNoteIds, 7.dp.toPx(), 6.dp.toPx())
                }
            }
            if (members.isEmpty()) return@forEach
            val left = members.min() - 5.dp.toPx()
            val right = members.max() + 5.dp.toPx()
            val center = (left + right) / 2f
            val y = if (group.voiceNumber == 1) {
                val beam = group.eventIds.mapNotNull { noteBeamTips[it] }.minOrNull()
                minOf(top - 19.dp.toPx(), (beam ?: top - 19.dp.toPx()) - 13.dp.toPx())
            } else {
                val beam = group.eventIds.mapNotNull { noteBeamTips[it] }.maxOrNull()
                maxOf(bottom + 45.dp.toPx(), (beam ?: bottom + 45.dp.toPx()) + 13.dp.toPx())
            }
            if (members.size > 1) {
                drawLine(Ink, Offset(left, y + 3.dp.toPx()),
                    Offset(center - 8.dp.toPx(), y + 3.dp.toPx()), strokeWidth = 1.dp.toPx())
                drawLine(Ink, Offset(center + 8.dp.toPx(), y + 3.dp.toPx()),
                    Offset(right, y + 3.dp.toPx()), strokeWidth = 1.dp.toPx())
            }
            drawContext.canvas.nativeCanvas.drawText("3", center, y + 3.dp.toPx(), tupletPaint)
        }
        pitchDragPreview?.let { preview ->
            val item = visible.firstOrNull { it.event.id == preview.eventId }
            val event = item?.event as? ScoreEvent.Note
            if (item != null && event != null && preview.pitchIndex in event.pitches.indices) {
                val x = xAtMoment(event.at, meter, startX, endX, axis) +
                    NotationChordEngraving.voiceOffset(item.voiceNumber,
                        event.id in unisonNoteIds, 7.dp.toPx(), 6.dp.toPx()) +
                    chordHeadDx(event.pitches, preview.pitchIndex, item.voiceNumber == 1, 11.dp.toPx())
                val actualY = yAtPitch(preview.written, clef, top, space)
                val displayY = actualY.coerceIn(19.dp.toPx(), size.height / zoom - 23.dp.toPx())
                drawCircle(Accent.copy(alpha = 0.19f), radius = 16.dp.toPx(), center = Offset(x, displayY))
                drawCircle(Accent, radius = 6.dp.toPx(), center = Offset(x, displayY))
                val label = "${preview.written.pitchClass.spanishName}${preview.written.octave}"
                val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = Accent.toArgb()
                    textSize = 13.sp.toPx()
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                }
                drawContext.canvas.nativeCanvas.drawText(label,
                    (x + 14.dp.toPx()).coerceAtMost(logicalWidth - 68.dp.toPx()),
                    (displayY - 12.dp.toPx()).coerceAtLeast(16.dp.toPx()), labelPaint)
            }
        }
        }
    }
}

/** Full 88-key piano, A0 to C8. Horizontal swipes scroll; taps insert/preview notes.
 * The score's LazyColumn retains a separate, independent scroll state.
 */
@Composable
private fun PianoKeyboard(
    whiteWidthDp: Int,
    keyboardHeightDp: Int,
    scroll: ScrollState,
    onKey: (WrittenPitch) -> Unit
) {
    val steps = NoteStep.entries
    val blackPositions = listOf(0, 1, 3, 4, 5)
    val blackWidth = (whiteWidthDp * 0.62f).roundToInt().dp
    val blackHeight = (keyboardHeightDp * 0.63f).roundToInt().dp
    Row(Modifier.fillMaxWidth().horizontalScroll(scroll)
        .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)) {
        // Low end before C1: A0, A#0, B0.
        Box(Modifier.width((whiteWidthDp * PianoViewport.LEADING_WHITE_KEYS).dp)
            .height(keyboardHeightDp.dp)) {
            Row {
                PianoWhiteKey(NoteStep.A, 0, whiteWidthDp, onKey)
                PianoWhiteKey(NoteStep.B, 0, whiteWidthDp, onKey)
            }
            PianoBlackKey(NoteStep.A, 0, (whiteWidthDp * 0.69f).roundToInt(),
                blackWidth, blackHeight, onKey)
        }
        // Seven complete octaves C1-B7; white and black keys are not resized
        // to fit the screen. The keyboard scrolls independently from the score.
        repeat(PianoViewport.OCTAVES) { octaveIndex ->
            val current = octaveIndex + 1
            Box(Modifier.width((whiteWidthDp * PianoViewport.WHITE_PER_OCTAVE).dp)
                .height(keyboardHeightDp.dp)) {
                Row {
                    steps.forEach { step ->
                        PianoWhiteKey(step, current, whiteWidthDp, onKey)
                    }
                }
                blackPositions.forEach { position ->
                    PianoBlackKey(steps[position], current,
                        (whiteWidthDp * (position + 0.69f)).roundToInt(),
                        blackWidth, blackHeight, onKey)
                }
            }
        }
        // High endpoint: C8 (MIDI 108).
        Box(Modifier.width(whiteWidthDp.dp).height(keyboardHeightDp.dp)) {
            PianoWhiteKey(NoteStep.C, 8, whiteWidthDp, onKey)
        }
    }
}

@Composable
private fun PianoWhiteKey(
    step: NoteStep,
    octave: Int,
    whiteWidthDp: Int,
    onKey: (WrittenPitch) -> Unit
) {
    val pitch = WrittenPitch(SpelledPitchClass(step), octave)
    Box(Modifier.width(whiteWidthDp.dp).fillMaxHeight()
        .border(1.dp, Border)
        .background(Color.White)
        .clickable { onKey(pitch) }
        .semantics { contentDescription = "${step.solfege} $octave" },
        contentAlignment = Alignment.BottomCenter) {
        Text("${step.solfege}$octave", color = Ink, fontSize = 10.sp,
            modifier = Modifier.padding(bottom = 6.dp))
    }
}

@Composable
private fun PianoBlackKey(
    step: NoteStep,
    octave: Int,
    offsetDp: Int,
    blackWidth: androidx.compose.ui.unit.Dp,
    blackHeight: androidx.compose.ui.unit.Dp,
    onKey: (WrittenPitch) -> Unit
) {
    val pitch = WrittenPitch(SpelledPitchClass(step, 1), octave)
    Box(Modifier.offset(x = offsetDp.dp).width(blackWidth).height(blackHeight)
        .background(Ink, RoundedCornerShape(bottomStart = 5.dp, bottomEnd = 5.dp))
        .clickable { onKey(pitch) }
        .semantics { contentDescription = "${step.solfege} sostenido $octave" },
        contentAlignment = Alignment.BottomCenter) {
        Text("♯", color = Color.White, fontSize = 12.sp,
            modifier = Modifier.padding(bottom = 6.dp))
    }
}

@Composable
private fun RenameDialogMusic(title: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var edit by remember(title) { mutableStateOf(title) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Renombrar partitura") },
        text = { OutlinedTextField(edit, onValueChange = { edit = it },
            label = { Text("Título") }, modifier = Modifier.fillMaxWidth(), singleLine = true) },
        confirmButton = { TextButton(onClick = { onSave(edit) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } })
}

@Composable
private fun KeyOnlyDialog(current: KeySignature, onDismiss: () -> Unit, onChange: (KeySignature) -> Unit) {
    var chosen by remember(current) { mutableStateOf(current) }
    var expanded by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Cambiar solo la armadura") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Las notas conservan sus alturas escritas y sonoras. No se transponen.")
                Box {
                    OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                        Text(KeyCatalog.name(chosen)); Spacer(Modifier.weight(1f)); Text("▾")
                    }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        KeyCatalog.allKeys().forEach { key ->
                            DropdownMenuItem(text = { Text(KeyCatalog.name(key)) }, onClick = {
                                chosen = key; expanded = false
                            })
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onChange(chosen) }) { Text("Cambiar armadura") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun TempoEditorDialog(current: Int, onDismiss: () -> Unit, onChange: (Int) -> Unit) {
    var text by remember(current) { mutableStateOf(current.toString()) }
    val bpm = text.toIntOrNull()?.takeIf { it in 20..400 }
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Cambiar tempo") },
        text = { OutlinedTextField(text, onValueChange = { text = it }, label = { Text("BPM (20–400)") },
            isError = bpm == null, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
        confirmButton = { TextButton(enabled = bpm != null, onClick = { bpm?.let(onChange) }) {
            Text("Aplicar")
        } }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } })
}

@Composable
private fun TransposeDialog(score: ScoreDocument, selectedPartId: String,
                            selectedEventIds: Set<String>, onDismiss: () -> Unit,
                            onApply: (TransposeRequest) -> Unit) {
    var direction by remember { mutableStateOf(TransposeDirection.UP) }
    var unit by remember { mutableStateOf(TransposeUnit.SEMITONES) }
    var amountText by remember { mutableStateOf("2") }
    var preference by remember { mutableStateOf(EnharmonicPreference.AUTOMATIC) }
    var adjustKeys by remember { mutableStateOf(true) }
    // Scope 0 = full score, 1 = currently selected part, 2 = selected events.
    // Preserve this choice while changing the amount or enharmonic preference.
    var scopeIndex by remember(score.id, selectedPartId, selectedEventIds) {
        mutableIntStateOf(if (selectedEventIds.isNotEmpty()) 2 else 0)
    }
    val amount = amountText.toIntOrNull()?.takeIf { it in 0..127 }
    val request = amount?.let {
        TransposeRequest(direction, unit, it,
            scope = when (scopeIndex) {
                1 -> TransposeScope.Parts(setOf(selectedPartId))
                2 -> TransposeScope.Selection(selectedEventIds)
                else -> TransposeScope.EntireScore
            },
            enharmonicPreference = preference,
            adjustKeySignatures = scopeIndex == 0 && adjustKeys)
    }
    val preview = remember(score, request) {
        runCatching { request?.let { ScoreTransposer.apply(score, it, System.currentTimeMillis()) } }
    }
    val result = preview.getOrNull()
    fun notesInScope(document: ScoreDocument): List<ScoreEvent.Note> =
        document.parts.asSequence()
            .filter { scopeIndex != 1 || it.id == selectedPartId }
            .flatMap { it.staves.asSequence() }
            .flatMap { it.measures.asSequence() }
            .flatMap { it.voices.asSequence() }
            .flatMap { it.events.asSequence() }
            .filterIsInstance<ScoreEvent.Note>()
            .filter { scopeIndex != 2 || it.id in selectedEventIds }
            .take(3).toList()
    val firstNotes = notesInScope(score)
    val newNotes = result?.let(::notesInScope)
    val beforeNames = firstNotes.flatMap { it.pitches }.take(4)
        .joinToString(" · ") { it.written.pitchClass.spanishName + it.written.octave }
    val afterNames = newNotes?.flatMap { it.pitches }?.take(4)
        ?.joinToString(" · ") { it.written.pitchClass.spanishName + it.written.octave }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Transponer") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 510.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Aplicar a", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = scopeIndex == 0, onClick = { scopeIndex = 0 },
                        label = { Text("Toda la partitura") })
                    FilterChip(selected = scopeIndex == 1, onClick = { scopeIndex = 1 },
                        label = { Text("Parte actual") })
                    if (selectedEventIds.isNotEmpty()) {
                        FilterChip(selected = scopeIndex == 2, onClick = { scopeIndex = 2 },
                            label = { Text("Selección (${selectedEventIds.size})") })
                    }
                }
                if (scopeIndex != 0) {
                    Text("Solo cambian las alturas de las notas del ámbito elegido. " +
                        "No se modifican armaduras, silencios, compases ni notas ajenas.",
                        style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = direction == TransposeDirection.UP,
                        onClick = { direction = TransposeDirection.UP }, label = { Text("↑ Subir") })
                    FilterChip(selected = direction == TransposeDirection.DOWN,
                        onClick = { direction = TransposeDirection.DOWN }, label = { Text("↓ Bajar") })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = unit == TransposeUnit.SEMITONES,
                        onClick = { unit = TransposeUnit.SEMITONES }, label = { Text("Semitonos") })
                    FilterChip(selected = unit == TransposeUnit.TONES,
                        onClick = { unit = TransposeUnit.TONES }, label = { Text("Tonos") })
                }
                OutlinedTextField(amountText, onValueChange = { amountText = it },
                    label = { Text("Cantidad") }, singleLine = true,
                    isError = amount == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth())
                if (scopeIndex == 0) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = adjustKeys, onCheckedChange = { adjustKeys = it })
                        Text("Ajustar armaduras")
                    }
                }
                Text("Enarmonía", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(
                        EnharmonicPreference.AUTOMATIC to "Automática",
                        EnharmonicPreference.SHARPS to "Sostenidos ♯",
                        EnharmonicPreference.FLATS to "Bemoles ♭"
                    ).forEach { (value, label) ->
                        FilterChip(selected = preference == value, onClick = { preference = value },
                            label = { Text(label) })
                    }
                }
                Surface(color = Color(0xFFF0F7F9), shape = RoundedCornerShape(9.dp)) {
                    Column(Modifier.fillMaxWidth().padding(12.dp)) {
                        Text("Previsualización (sin modificar)", fontWeight = FontWeight.SemiBold)
                        Text(if (scopeIndex == 0) "${KeyCatalog.name(score.initialKey)} → ${result?.let {
                            KeyCatalog.name(it.initialKey)
                        } ?: "—"}" else "Armadura: ${KeyCatalog.name(score.initialKey)} (sin cambios)")
                        if (beforeNames.isNotEmpty()) {
                            Text("Antes: $beforeNames", style = MaterialTheme.typography.bodySmall)
                            Text("Después: ${afterNames ?: "—"}", style = MaterialTheme.typography.bodySmall)
                        }
                        preview.exceptionOrNull()?.let { e ->
                            Text("No se puede transponer: ${e.message}",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { request?.let(onApply) }, enabled = result != null && request != null) {
                Text("Aplicar transposición")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}


private fun RepeatMark.label(): String = buildString {
    if (repeatStart) append("|: ")
    if (endingStart) append("${ending}.ª ")
    if (ending != null && !endingStart) append("[${ending}] ")
    if (repeatEnd) append(":|")
}.trim().ifBlank { "|: :|" }

/** The loop is a rehearsal-only transport setting and never alters the score. */
@Composable
private fun RehearsalLoopDialog(totalMeasures: Int, initialRange: IntRange?, initialMeasure: Int,
                                onDismiss: () -> Unit, onApply: (Int, Int) -> Unit) {
    var fromText by remember { mutableStateOf((initialRange?.first ?: initialMeasure).toString()) }
    var toText by remember { mutableStateOf((initialRange?.last ?: totalMeasures).toString()) }
    val from = fromText.toIntOrNull()
    val to = toText.toIntOrNull()
    val valid = from != null && to != null && from in 1..totalMeasures && to in from..totalMeasures
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Bucle de ensayo") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Reproduce estos compases de manera continua, incluyendo las repeticiones que contienen. " +
                    "El bucle no modifica la partitura ni la exportación MIDI.",
                    style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(fromText, { fromText = it }, label = { Text("Desde") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(toText, { toText = it }, label = { Text("Hasta") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, modifier = Modifier.weight(1f))
                }
                if (!valid) Text("Indica compases entre 1 y $totalMeasures (desde ≤ hasta).",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(onClick = { if (valid) onApply(from!!, to!!) },
            enabled = valid) { Text("Activar bucle") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

/** A bounded two-pass section; explicit numeric fields make multi-bar endings editable. */
@Composable
private fun RepeatEditorDialog(
    totalMeasures: Int,
    initialMeasure: Int,
    repeats: List<RepeatSection>,
    onDismiss: () -> Unit,
    onUpsert: (RepeatSection, Int?) -> Unit,
    onRemove: (Int) -> Unit
) {
    val initial = repeats.firstOrNull { initialMeasure in it.startMeasure..it.lastMeasure }
    var editingStart by remember(initialMeasure) { mutableStateOf(initial?.startMeasure) }
    var fromText by remember(initialMeasure) { mutableStateOf((initial?.startMeasure ?: initialMeasure).toString()) }
    var toText by remember(initialMeasure) { mutableStateOf((initial?.endMeasure ?: initialMeasure).toString()) }
    var endings by remember(initialMeasure) { mutableStateOf(initial?.hasEndings ?: false) }
    var firstText by remember(initialMeasure) {
        mutableStateOf((initial?.firstEndingStartMeasure ?: initialMeasure).toString())
    }
    var secondText by remember(initialMeasure) {
        mutableStateOf((initial?.secondEndingEndMeasure ?: (initialMeasure + 1).coerceAtMost(totalMeasures)).toString())
    }
    val candidate = runCatching {
        val start = fromText.toInt()
        val end = toText.toInt()
        val first = if (endings) firstText.toInt() else null
        val second = if (endings) secondText.toInt() else null
        RepeatSection(start, end, first, second)
    }.getOrNull()
    val error = if (candidate == null) "Indica números de compás válidos" else runCatching {
        val others = repeats.filterNot { it.startMeasure == editingStart }
        ScoreRepeats.requireValid(others + candidate, totalMeasures)
    }.exceptionOrNull()?.message

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Repeticiones y casillas") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                Text("Marca |: al inicio y :| al final. Se interpreta dos veces.",
                    style = MaterialTheme.typography.bodySmall)
                // Multiple non-overlapping sections can coexist. Explicitly reset
                // edit state to create another section instead of replacing one.
                TextButton(onClick = {
                    editingStart = null
                    val from = (repeats.maxOfOrNull { it.lastMeasure }?.plus(1)
                        ?: initialMeasure).coerceIn(1, totalMeasures)
                    fromText = from.toString()
                    toText = from.toString()
                    endings = false
                    firstText = from.toString()
                    secondText = (from + 1).coerceAtMost(totalMeasures).toString()
                }) { Text("+ Añadir otra repetición") }
                if (repeats.isNotEmpty()) {
                    Text("Tramos existentes · toca uno para editarlo", fontWeight = FontWeight.SemiBold)
                    repeats.forEach { section ->
                        val description = "${section.startMeasure}–${section.endMeasure}" +
                            (if (section.hasEndings)
                                " · 1.ª: ${section.firstEndingStartMeasure}–${section.endMeasure}" +
                                " · 2.ª: ${section.endMeasure + 1}–${section.lastMeasure}"
                            else " · 2 pasadas")
                        TextButton(onClick = {
                            editingStart = section.startMeasure
                            fromText = section.startMeasure.toString()
                            toText = section.endMeasure.toString()
                            endings = section.hasEndings
                            firstText = (section.firstEndingStartMeasure ?: section.startMeasure).toString()
                            secondText = (section.secondEndingEndMeasure ?: (section.endMeasure + 1)).toString()
                        }) { Text((if (editingStart == section.startMeasure) "● " else "✎ ") + description) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    OutlinedTextField(fromText, { fromText = it }, label = { Text("Desde compás") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(toText, { toText = it }, label = { Text("Hasta compás") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true, modifier = Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = endings, onCheckedChange = { endings = it })
                    Text("Con casillas de 1.ª y 2.ª vez")
                }
                if (endings) {
                    OutlinedTextField(firstText, { firstText = it },
                        label = { Text("La 1.ª vez empieza en el compás") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true)
                    OutlinedTextField(secondText, { secondText = it },
                        label = { Text("La 2.ª vez termina en el compás") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true)
                    Text("La 2.ª vez comienza inmediatamente después de :|. Las dos casillas son consecutivas.",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
                if (editingStart != null) {
                    TextButton(onClick = { onRemove(editingStart!!) }) { Text("Eliminar repetición seleccionada") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (candidate != null && error == null) onUpsert(candidate, editingStart) },
                enabled = candidate != null && error == null) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}


/** A pickup is a shorter first bar; the displayed time signature stays unchanged. */
@Composable
private fun PickupEditorDialog(score: ScoreDocument, onDismiss: () -> Unit,
                               onChange: (Fraction?) -> Unit) {
    val initial = score.pickupLength?.let { Fraction.of(it.numerator, it.denominator * 4L) }
    var enabled by remember { mutableStateOf(initial != null) }
    var countText by remember { mutableStateOf((initial?.numerator ?: 1L).toString()) }
    var unitText by remember { mutableStateOf((initial?.denominator ?: 4L).toString()) }
    val value = runCatching {
        Fraction.of(Math.multiplyExact(countText.toLong(), 4L), unitText.toLong())
    }.getOrNull()
    val valid = !enabled || (value != null && value > Fraction.ZERO &&
        value < score.initialMeter.quarterNoteLength && value.numerator in 1..64 &&
        value.denominator <= 16 && (value.denominator * 4L).countOneBits() == 1 &&
        960L % value.denominator == 0L && value.denominator * 4L <= 64)
    AlertDialog(onDismissRequest = onDismiss, title = { Text("Anacrusa") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = enabled, onCheckedChange = { enabled = it })
                    Text("El primer compás es más corto")
                }
                Text("Ejemplo: 1/4 = una negra; 3/8 = tres corcheas. " +
                    "El compás general sigue siendo ${score.initialMeter}.",
                    style = MaterialTheme.typography.bodySmall)
                if (enabled) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(countText, { countText = it },
                            label = { Text("Número") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(unitText, { unitText = it },
                            label = { Text("Figura (4, 8, 16…)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                if (!valid) Text("La anacrusa debe ser menor que ${score.initialMeter} " +
                    "y una duración representable.", color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall)
                Text("No borra ni mueve notas: si el primer compás tiene demasiada duración, " +
                    "se rechazará el cambio.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { TextButton(enabled = valid,
            onClick = { if (valid) onChange(if (enabled) value else null) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun MeterAtDialog(score: ScoreDocument, initialMeasure: Int,
                          onDismiss: () -> Unit, onChange: (Int, Meter) -> Unit) {
    val maxMeasure = ScoreSystems.measureNumbers(score).lastOrNull() ?: 1
    var measureText by remember { mutableStateOf(initialMeasure.toString()) }
    var numeratorText by remember { mutableStateOf(ScoreEditing.meterAt(score, initialMeasure).numerator.toString()) }
    var denominatorText by remember { mutableStateOf(ScoreEditing.meterAt(score, initialMeasure).denominator.toString()) }
    val number = measureText.toIntOrNull()
    val meter = runCatching { Meter(numeratorText.toInt(), denominatorText.toInt()) }.getOrNull()
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("Cambiar compás") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(measureText, { measureText = it },
                    label = { Text("Desde el compás") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(numeratorText, { numeratorText = it },
                        label = { Text("Numerador") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f))
                    OutlinedTextField(denominatorText, { denominatorText = it },
                        label = { Text("Denominador") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f))
                }
                Text("Cambiar el compás no desplaza ni elimina notas. Si alguna sobrepasa el nuevo límite, se rechazará la operación.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (number != null && meter != null) onChange(number, meter)
            }, enabled = number != null && number in 1..maxMeasure && meter != null) {
                Text("Aplicar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun ClefAtDialog(staff: Staff, initialMeasure: Int,
                         onDismiss: () -> Unit, onChange: (Int, Clef) -> Unit) {
    var measureText by remember { mutableStateOf(initialMeasure.toString()) }
    var newClef by remember { mutableStateOf(ScoreEditing.clefAt(staff, initialMeasure)) }
    val number = measureText.toIntOrNull()
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("Cambiar clave dentro de la obra") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(measureText, { measureText = it },
                    label = { Text("Desde el compás") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                Clef.entries.forEach { option ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = newClef == option, onClick = { newClef = option })
                        Text("Clave de ${option.label}")
                    }
                }
                Text("La clave cambia en ese pentagrama a partir del compás indicado. Conserva todas las alturas escritas y de concierto.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { if (number != null) onChange(number, newClef) },
                enabled = number != null && number in 1..staff.measures.size) { Text("Aplicar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun TempoAtDialog(score: ScoreDocument, initialMeasure: Int,
                          onDismiss: () -> Unit, onChange: (Int, Int) -> Unit) {
    var measureText by remember { mutableStateOf(initialMeasure.toString()) }
    val initialTempo = score.tempoChanges.lastOrNull { it.at.measureNumber <= initialMeasure }?.bpm
        ?: score.initialTempoBpm
    var tempoText by remember { mutableStateOf(initialTempo.toString()) }
    val number = measureText.toIntOrNull()
    val tempo = tempoText.toIntOrNull()
    val maxMeasure = ScoreSystems.measureNumbers(score).lastOrNull() ?: 1
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text("Cambiar tempo desde un compás") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(measureText, { measureText = it },
                    label = { Text("Desde el compás") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                OutlinedTextField(tempoText, { tempoText = it },
                    label = { Text("Negras por minuto (20–400)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            }
        },
        confirmButton = {
            TextButton(onClick = { if (number != null && tempo != null) onChange(number, tempo) },
                enabled = number != null && number in 1..maxMeasure && tempo != null && tempo in 20..400) {
                Text("Aplicar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
