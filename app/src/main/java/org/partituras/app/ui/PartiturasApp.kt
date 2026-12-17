package org.partituras.app.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import org.partituras.app.updates.CloudflareUpdates
import org.partituras.app.updates.AvailableUpdate
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.ui.res.stringResource
import org.partituras.app.R
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.partituras.app.pdf.PdfScoreExporter
import org.partituras.app.pdf.PdfAndroidPrinter
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import org.partituras.app.CreateScoreOptions
import org.partituras.app.ScoreSort
import org.partituras.app.ScoreViewModel
import org.partituras.core.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PartiturasApp(viewModel: ScoreViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val active = state.activeScore
    var informationPage by remember { mutableStateOf<InformationPage?>(null) }
    var updateAvailable by remember { mutableStateOf<AvailableUpdate?>(null) }
    var updateChecking by remember { mutableStateOf(false) }
    var automaticUpdates by remember { mutableStateOf(CloudflareUpdates.automatic(context)) }
    val updatesConfigured = CloudflareUpdates.configured
    fun localizedMessage(message: String): String =
        UiTranslations.ids[message]?.let(context::getString) ?: message
    fun checkUpdates(manual: Boolean) {
        if (updateChecking || !updatesConfigured) return
        updateChecking = true
        scope.launch {
            try {
                val result = CloudflareUpdates.check(context, manual)
                if (result != null) updateAvailable = result
                else if (manual) snackbar.showSnackbar(localizedMessage("Sin actualizaciones disponibles"))
            } catch (_: Exception) {
                if (manual) snackbar.showSnackbar(localizedMessage("No se pudo consultar la versión"))
            } finally { updateChecking = false }
        }
    }
    LaunchedEffect(updatesConfigured) {
        if (CloudflareUpdates.shouldCheck(context)) checkUpdates(manual = false)
    }
    var pendingNativeExport by remember { mutableStateOf<ScoreDocument?>(null) }
    var pendingMidiExport by remember { mutableStateOf<ScoreDocument?>(null) }
    var pendingMusicXmlExport by remember { mutableStateOf<ScoreDocument?>(null) }
    var pendingMxlExport by remember { mutableStateOf<ScoreDocument?>(null) }
    var pdfDialogDocument by remember { mutableStateOf<ScoreDocument?>(null) }
    var pendingPdfExport by remember { mutableStateOf<Pair<ScoreDocument, ScorePrintOptions>?>(null) }
    val musicXmlImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.inspectMusicXml(uri)
    }
    val midiImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.inspectMidi(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importNative(uri)
    }
    val libraryImportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.importLibraryBackup(uri)
    }
    val libraryExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) viewModel.exportLibraryBackup(uri)
    }
    val nativeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val document = pendingNativeExport
        pendingNativeExport = null
        if (uri != null && document != null) viewModel.exportNative(document, uri)
    }
    val midiLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("audio/midi")) { uri ->
        val document = pendingMidiExport
        pendingMidiExport = null
        if (uri != null && document != null) viewModel.exportMidi(document, uri)
    }
    val musicXmlLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.recordare.musicxml+xml")) { uri ->
        val document = pendingMusicXmlExport
        pendingMusicXmlExport = null
        if (uri != null && document != null) viewModel.exportMusicXml(document, uri)
    }
    val mxlLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/vnd.recordare.musicxml")) { uri ->
        val document = pendingMxlExport
        pendingMxlExport = null
        if (uri != null && document != null) viewModel.exportMusicXmlCompressed(document, uri)
    }
    val pdfLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val pending = pendingPdfExport
        pendingPdfExport = null
        if (uri != null && pending != null) viewModel.exportPdf(pending.first, pending.second, uri)
    }
    val doPdfExport: (ScoreDocument) -> Unit = { document ->
        pdfDialogDocument = document
    }
    val doPdfPrint: (ScoreDocument, ScorePrintOptions) -> Unit = { document, options ->
        pdfDialogDocument = null
        scope.launch {
            try {
                // Rendering is off the UI thread; PrintManager displays Android's native PDF preview.
                val (pdf, pageCount) = withContext(Dispatchers.Default) {
                    PdfScoreExporter.export(document, options) to
                        ScorePrintLayout.plan(document, options).pageCount
                }
                PdfAndroidPrinter.print(context, document.title, pdf, pageCount, options)
            } catch (error: Exception) {
                snackbar.showSnackbar("No se puede abrir la vista previa: ${error.message ?: "error de impresión"}")
            }
        }
    }
    val doNativeExport: (ScoreDocument) -> Unit = { document ->
        pendingNativeExport = document
        nativeLauncher.launch("${exportBaseName(document)}.pentario.json")
    }
    val doMidiExport: (ScoreDocument) -> Unit = { document ->
        pendingMidiExport = document
        midiLauncher.launch("${exportBaseName(document)}.mid")
    }
    val doMusicXmlExport: (ScoreDocument) -> Unit = { document ->
        pendingMusicXmlExport = document
        musicXmlLauncher.launch("${exportBaseName(document)}.musicxml")
    }
    val doMxlExport: (ScoreDocument) -> Unit = { document ->
        pendingMxlExport = document
        mxlLauncher.launch("${exportBaseName(document)}.mxl")
    }
    BackHandler(enabled = active != null && informationPage == null) { viewModel.closeEditor() }
    BackHandler(enabled = informationPage != null) { informationPage = null }

    LaunchedEffect(state.message) {
        val message = state.message
        if (message != null) {
            viewModel.dismissMessage()
            snackbar.showSnackbar(message)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = Cloud
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (active == null) {
                DocumentsScreen(
                    documents = state.documents,
                    sort = state.sort,
                    onSort = viewModel::setSort,
                    onCreate = viewModel::create,
                    onOpen = viewModel::open,
                    onRename = viewModel::rename,
                    onDuplicate = viewModel::duplicate,
                    onDelete = viewModel::delete,
                    onImportMidi = { midiImportLauncher.launch(arrayOf("audio/midi", "audio/x-midi", "audio/mid", "application/octet-stream", "*/*")) },
                    onImportMusicXml = { musicXmlImportLauncher.launch(arrayOf(
                        "application/vnd.recordare.musicxml+xml", "application/vnd.recordare.musicxml",
                        "text/xml", "application/xml", "application/zip", "application/octet-stream", "*/*")) },
                    onImportNative = { importLauncher.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) },
                    onImportLibrary = { libraryImportLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*")) },
                    onExportLibrary = { libraryExportLauncher.launch("PENTARIO_biblioteca.zip") },
                    onExportNative = doNativeExport,
                    onExportMidi = doMidiExport,
                    onExportMusicXml = doMusicXmlExport,
                    onExportMxl = doMxlExport,
                    onExportPdf = doPdfExport,
                    onAbout = { informationPage = InformationPage.ABOUT },
                    onInstructions = { informationPage = InformationPage.INSTRUCTIONS }
                )
            } else {
                MusicEditor(
                    score = active,
                    state = state,
                    viewModel = viewModel,
                    onBack = viewModel::closeEditor,
                    onAbout = { informationPage = InformationPage.ABOUT },
                    onInstructions = { informationPage = InformationPage.INSTRUCTIONS },
                    onRename = { viewModel.rename(active.id, it) },
                    onExportNative = { doNativeExport(active) },
                    onExportMidi = { doMidiExport(active) },
                    onExportMusicXml = { doMusicXmlExport(active) },
                    onExportMxl = { doMxlExport(active) },
                    onExportPdf = { doPdfExport(active) }
                )
            }
            pdfDialogDocument?.let { document ->
                PdfExportDialog(document, onDismiss = { pdfDialogDocument = null },
                    onExport = { options ->
                        pendingPdfExport = document to options
                        pdfDialogDocument = null
                        pdfLauncher.launch("${exportBaseName(document)}.pdf")
                    }, onPrint = { options -> doPdfPrint(document, options) })
            }
            state.musicXmlPreview?.let { preview ->
                MusicXmlImportDialog(preview, onDismiss = viewModel::cancelMusicXmlImport,
                    onImport = viewModel::confirmMusicXmlImport)
            }
            state.midiPreview?.let { preview ->
                MidiImportDialog(preview, onDismiss = viewModel::cancelMidiImport,
                    onImport = viewModel::confirmMidiImport)
            }
            informationPage?.let { page ->
                AppInformationScreen(
                    page = page,
                    onClose = { informationPage = null },
                    onNavigate = { informationPage = it },
                    onCheckUpdates = { checkUpdates(manual = true) },
                    automaticUpdates = automaticUpdates,
                    onAutomaticUpdatesChanged = { enabled ->
                        CloudflareUpdates.setAutomatic(context, enabled)
                        automaticUpdates = enabled
                    },
                    updatesConfigured = updatesConfigured
                )
            }
            updateAvailable?.let { available ->
                AlertDialog(
                    onDismissRequest = { updateAvailable = null },
                    title = { Text("Nueva versión disponible") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("PENTARIO ${available.versionName}", fontWeight = FontWeight.SemiBold)
                            if (available.notes.isNotBlank()) Text(available.notes)
                            Text("La descarga se abrirá en el navegador.", style = MaterialTheme.typography.bodySmall)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            updateAvailable = null
                            try {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(available.apkUrl)))
                            } catch (_: ActivityNotFoundException) {
                                scope.launch { snackbar.showSnackbar(localizedMessage("No se pudo consultar la versión")) }
                            }
                        }) { Text("Actualizar") }
                    },
                    dismissButton = {
                        TextButton(onClick = { updateAvailable = null }) { Text("Más tarde") }
                    }
                )
            }
            if (state.busy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter))
            }
        }
    }
}

@Composable
private fun DocumentsScreen(
    documents: List<ScoreDocument>,
    sort: ScoreSort,
    onSort: (ScoreSort) -> Unit,
    onCreate: (CreateScoreOptions) -> Unit,
    onOpen: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDuplicate: (String) -> Unit,
    onDelete: (String) -> Unit,
    onImportNative: () -> Unit,
    onImportLibrary: () -> Unit,
    onExportLibrary: () -> Unit,
    onImportMidi: () -> Unit,
    onImportMusicXml: () -> Unit,
    onExportNative: (ScoreDocument) -> Unit,
    onExportMidi: (ScoreDocument) -> Unit,
    onExportMusicXml: (ScoreDocument) -> Unit,
    onExportMxl: (ScoreDocument) -> Unit,
    onExportPdf: (ScoreDocument) -> Unit,
    onAbout: () -> Unit,
    onInstructions: () -> Unit
) {
    var showNew by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<ScoreDocument?>(null) }
    var deleteTarget by remember { mutableStateOf<ScoreDocument?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    val sorted = remember(documents, sort) {
        when (sort) {
            ScoreSort.LAST_EDITED -> documents.sortedByDescending { it.modifiedAtEpochMs }
            ScoreSort.TITLE -> documents.sortedBy { it.title.lowercase(Locale.getDefault()) }
        }
    }

    val configuration = androidx.compose.ui.platform.LocalConfiguration.current
    val splitLibrary = EditorViewport.forWindow(configuration.screenWidthDp,
        configuration.screenHeightDp).splitWorkspace

    val libraryActions: @Composable () -> Unit = {
            Column(modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("PENTARIO", style = MaterialTheme.typography.labelLarge, color = Accent, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onInstructions) { Text("Instrucciones") }
                    TextButton(onClick = onAbout) { Text("Acerca de") }
                }
                Spacer(Modifier.height(6.dp))
                Text("Tus composiciones", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = Ink)
                Text("Documentos guardados únicamente en este dispositivo", style = MaterialTheme.typography.bodyMedium, color = Muted)
                Spacer(Modifier.height(24.dp))
                Button(
                    onClick = { showNew = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("+  Nueva partitura", style = MaterialTheme.typography.titleMedium) }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onImportMidi, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Importar MIDI (.mid) como partitura")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onImportMusicXml,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Importar MusicXML (.musicxml, .xml, .mxl)")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onImportNative, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Importar copia PENTARIO (.json)")
                }
                Spacer(Modifier.height(18.dp))
                Text("Copia de seguridad de la biblioteca", style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold, color = Ink)
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onExportLibrary, enabled = documents.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Guardar toda la biblioteca (.zip)")
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onImportLibrary,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Recuperar biblioteca desde ZIP")
                }
                Text("La recuperacion crea copias nuevas y no sustituye tus partituras.",
                    style = MaterialTheme.typography.bodySmall, color = Muted)
                Spacer(Modifier.height(24.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Recientes", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    Box {
                        TextButton(onClick = { sortMenu = true }) {
                            Text(if (sort == ScoreSort.LAST_EDITED) "Más recientes  ▾" else "Por título  ▾")
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            DropdownMenuItem(text = { Text("Más recientes") }, onClick = { onSort(ScoreSort.LAST_EDITED); sortMenu = false })
                            DropdownMenuItem(text = { Text("Por título") }, onClick = { onSort(ScoreSort.TITLE); sortMenu = false })
                        }
                    }
                }
            }
    }

    val documentsList: @Composable (Modifier) -> Unit = { listModifier ->
        LazyColumn(
            modifier = listModifier,
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!splitLibrary) item { libraryActions() }
        if (sorted.isEmpty()) {
            item {
                ElevatedCard(modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp), colors = CardDefaults.elevatedCardColors(containerColor = Color.White)) {
                    Column(modifier = Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("♪", fontSize = 44.sp, color = Accent)
                        Spacer(Modifier.height(8.dp))
                        Text("Todavía no tienes partituras", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("Crea una y empieza a escribir con el piano táctil.", style = MaterialTheme.typography.bodyMedium, color = Muted)
                    }
                }
            }
        } else {
            items(sorted, key = { it.id }) { doc ->
                ElevatedCard(
                    modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp).clickable { onOpen(doc.id) },
                    colors = CardDefaults.elevatedCardColors(containerColor = Color.White)
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(12.dp)) {
                                Text("♫", modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp), fontSize = 27.sp, color = Ink)
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.title, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Spacer(Modifier.height(4.dp))
                                Text("${doc.initialMeter}  ·  ${KeyCatalog.name(doc.initialKey)}  ·  ${doc.initialTempoBpm} BPM", style = MaterialTheme.typography.bodySmall, color = Muted)
                            }
                            Text("›", fontSize = 28.sp, color = Accent)
                        }
                        Spacer(Modifier.height(8.dp))
                        HorizontalDivider(color = Border)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(formatDate(doc.modifiedAtEpochMs), style = MaterialTheme.typography.labelSmall, color = Muted, modifier = Modifier.weight(1f))
                            var documentMenu by remember { mutableStateOf(false) }
                            Box {
                                TextButton(onClick = { documentMenu = true }) { Text("⋮ Opciones") }
                                DropdownMenu(expanded = documentMenu, onDismissRequest = { documentMenu = false }) {
                                    DropdownMenuItem(text = { Text("Exportar copia PENTARIO") }, onClick = {
                                        documentMenu = false; onExportNative(doc)
                                    })
                                    DropdownMenuItem(text = { Text("Exportar MIDI") }, onClick = {
                                        documentMenu = false; onExportMidi(doc)
                                    })
                                    DropdownMenuItem(text = { Text("Exportar MusicXML") }, onClick = {
                                        documentMenu = false; onExportMusicXml(doc)
                                    })
                                    DropdownMenuItem(text = { Text("Exportar MusicXML comprimido (.mxl)") }, onClick = {
                                        documentMenu = false; onExportMxl(doc)
                                    })
                                    DropdownMenuItem(text = { Text("Exportar PDF") }, onClick = {
                                        documentMenu = false; onExportPdf(doc)
                                    })
                                    DropdownMenuItem(text = { Text("Duplicar") }, onClick = {
                                        documentMenu = false; onDuplicate(doc.id)
                                    })
                                    DropdownMenuItem(text = { Text("Renombrar") }, onClick = {
                                        documentMenu = false; renameTarget = doc
                                    })
                                    DropdownMenuItem(text = { Text("Eliminar") }, onClick = {
                                        documentMenu = false; deleteTarget = doc
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
        item {
            Text(
                "Libre · Sin anuncios · Funciona sin conexión",
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
                modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(top = 14.dp)
            )
            Text(
                stringResource(R.string.app_credits),
                style = MaterialTheme.typography.labelSmall,
                color = Muted,
                modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
            )
        }
        }
    }

    if (splitLibrary) {
        Row(Modifier.fillMaxSize()) {
            Surface(Modifier.width(310.dp).fillMaxHeight(),
                color = Color(0xFFF9FBFD)) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 14.dp)) {
                    libraryActions()
                }
            }
            VerticalDivider(color = Border)
            documentsList(Modifier.fillMaxHeight().weight(1f))
        }
    } else {
        documentsList(Modifier.fillMaxSize())
    }

    if (showNew) NewScoreDialog(onDismiss = { showNew = false }, onCreate = { onCreate(it); showNew = false })
    renameTarget?.let { doc ->
        RenameDialog(title = doc.title, onDismiss = { renameTarget = null }, onSave = {
            onRename(doc.id, it); renameTarget = null
        })
    }
    deleteTarget?.let { doc ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Eliminar partitura") },
            text = { Text("¿Eliminar «${doc.title}» de este dispositivo? Esta acción no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = { onDelete(doc.id); deleteTarget = null }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancelar") } }
        )
    }
}

/** Print options are per export; the saved score and JSON schema are never modified. */
@Composable
private fun PdfExportDialog(score: ScoreDocument,
                            onDismiss: () -> Unit,
                            onExport: (ScorePrintOptions) -> Unit,
                            onPrint: (ScorePrintOptions) -> Unit) {
    var paper by remember(score.id) { mutableStateOf(PrintPaper.A4) }
    var orientation by remember(score.id) { mutableStateOf(PrintOrientation.PORTRAIT) }
    var scale by remember(score.id) { mutableFloatStateOf(1f) }
    var showTitle by remember(score.id) { mutableStateOf(true) }
    var showComposer by remember(score.id) { mutableStateOf(true) }
    var partIds by remember(score.id) { mutableStateOf(score.parts.map { it.id }.toSet()) }
    var pageBreaks by remember(score.id) { mutableStateOf("") }

    val options = remember(score, paper, orientation, scale, showTitle,
        showComposer, partIds, pageBreaks) {
        runCatching {
            require(partIds.isNotEmpty()) { "Selecciona al menos una parte." }
            val breaks = if (pageBreaks.isBlank()) emptySet() else {
                require(pageBreaks.matches(Regex("\\s*\\d+\\s*(,\\s*\\d+\\s*)*"))) {
                    "Indica números de compás separados por comas."
                }
                pageBreaks.split(',').map { it.trim().toInt() }.toSet()
            }
            ScorePrintOptions(paper = paper, orientation = orientation,
                staffScale = scale, includeTitle = showTitle,
                includeComposer = showComposer, selectedPartIds = partIds,
                pageBreakBeforeMeasures = breaks)
        }
    }
    val preview = remember(score, options) {
        options.mapCatching { chosen -> ScorePrintLayout.plan(score, chosen) }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exportar partitura a PDF") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 510.dp)
                .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("Papel", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PrintPaper.entries.forEach { option ->
                        FilterChip(selected = paper == option, onClick = { paper = option },
                            label = { Text(if (option == PrintPaper.A4) "A4" else "Carta") })
                    }
                }
                Text("Orientación", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = orientation == PrintOrientation.PORTRAIT,
                        onClick = { orientation = PrintOrientation.PORTRAIT },
                        label = { Text("Vertical") })
                    FilterChip(selected = orientation == PrintOrientation.LANDSCAPE,
                        onClick = { orientation = PrintOrientation.LANDSCAPE },
                        label = { Text("Horizontal") })
                }
                Text("Tamaño del pentagrama", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.85f to "Pequeño", 1f to "Normal", 1.15f to "Grande").forEach { (value, label) ->
                        FilterChip(selected = scale == value,
                            onClick = { scale = value }, label = { Text(label) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = showTitle, onCheckedChange = { showTitle = it })
                    Text("Incluir título")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = showComposer, onCheckedChange = { showComposer = it })
                    Text("Incluir compositor")
                }
                Text("Partes incluidas", style = MaterialTheme.typography.titleSmall)
                score.parts.forEach { part ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = part.id in partIds, onCheckedChange = { checked ->
                            partIds = if (checked) partIds + part.id else partIds - part.id
                        })
                        Text(part.name)
                    }
                }
                OutlinedTextField(
                    value = pageBreaks,
                    onValueChange = { pageBreaks = it.take(100) },
                    singleLine = true,
                    label = { Text("Nueva página antes del compás (opcional)") },
                    placeholder = { Text("Ej.: 5, 13") },
                    modifier = Modifier.fillMaxWidth()
                )
                preview.fold(onSuccess = { plan ->
                    Text("Distribución: ${plan.pageCount} página(s), ${plan.rows.size} pentagrama(s).",
                        style = MaterialTheme.typography.bodyMedium)
                    ScorePrintPreview.pages(plan).take(8).forEach { page ->
                        Text("Página ${page.number}: ${page.measureLabel} · ${page.systemCount} sistema(s)",
                            style = MaterialTheme.typography.bodySmall)
                    }
                    if (plan.pageCount > 8) Text("… y ${plan.pageCount - 8} páginas más.",
                        style = MaterialTheme.typography.bodySmall)
                }, onFailure = { error ->
                    Text(error.message ?: "Opciones no válidas",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall)
                })
                OutlinedButton(enabled = preview.isSuccess, modifier = Modifier.fillMaxWidth(),
                    onClick = { options.getOrNull()?.let(onPrint) }) {
                    Text("Vista previa / Imprimir")
                }
                Text("La vista previa se abre con el sistema de impresión de Android. También permite guardar un PDF.",
                    style = MaterialTheme.typography.bodySmall)
                Text("PDF vectorial; no se modifica la partitura original.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            Button(enabled = preview.isSuccess, onClick = {
                if (preview.isSuccess) options.getOrNull()?.let(onExport)
            }) { Text("Guardar PDF") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

/** New imported document is only saved after accepting this preview. */
@Composable
private fun MusicXmlImportDialog(
    preview: MusicXmlPreview,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var title by remember(preview) { mutableStateOf(preview.recommendedTitle) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Vista previa del MusicXML") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 500.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${preview.partCount} partes · ${preview.staffCount} pentagramas · " +
                    "${preview.measureCount} compases · ${preview.noteCount} notas")
                Text("${preview.initialMeter} · ${KeyCatalog.name(preview.initialKey)} · " +
                    "${preview.initialBpm} BPM")
                OutlinedTextField(title, onValueChange = { title = it.take(200) },
                    label = { Text("Título de la nueva partitura") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                Text("Se importará como una partitura nueva. No se modificarán otras partituras.",
                    style = MaterialTheme.typography.bodySmall)
                if (preview.warnings.isNotEmpty()) {
                    Text("Elementos no conservados o ajustados:",
                        style = MaterialTheme.typography.titleSmall)
                    preview.warnings.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onImport(title) }, enabled = title.isNotBlank()) { Text("Importar partitura") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

/** No document is created before the user has reviewed the import limitations. */
@Composable
private fun MidiImportDialog(
    preview: MidiPreview,
    onDismiss: () -> Unit,
    onImport: (MidiQuantization, String) -> Unit
) {
    var title by remember(preview) { mutableStateOf(preview.recommendedTitle) }
    var quantization by remember(preview) { mutableStateOf(MidiQuantization.AUTO) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Vista previa del MIDI") },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 510.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Tipo ${preview.format} · ${preview.trackCount} pistas · ${preview.partCount} partes · ${preview.noteCount} notas",
                    style = MaterialTheme.typography.bodyMedium)
                Text("${preview.initialMeter} · ${KeyCatalog.name(preview.initialKey)} · ${preview.initialBpm} BPM",
                    style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(title, onValueChange = { title = it.take(120) },
                    label = { Text("Título de la nueva partitura") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                Text("Cuantización de ritmo", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(MidiQuantization.AUTO to "Auto", MidiQuantization.QUARTER to "Negra",
                        MidiQuantization.EIGHTH to "Corchea").forEach { (value, label) ->
                        FilterChip(selected = quantization == value,
                            onClick = { quantization = value }, label = { Text(label) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(MidiQuantization.SIXTEENTH to "Semicorchea",
                        MidiQuantization.THIRTY_SECOND to "Fusa").forEach { (value, label) ->
                        FilterChip(selected = quantization == value,
                            onClick = { quantization = value }, label = { Text(label) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(MidiQuantization.TRIPLET_EIGHTH to "Tresillo",
                        MidiQuantization.MIXED_TRIPLET to "Mixto 1/6").forEach { (value, label) ->
                        FilterChip(selected = quantization == value,
                            onClick = { quantization = value }, label = { Text(label) })
                    }
                }
                Row {
                    FilterChip(selected = quantization == MidiQuantization.MIXED_FINE_TRIPLET,
                        onClick = { quantization = MidiQuantization.MIXED_FINE_TRIPLET },
                        label = { Text("Mixto 1/12") })
                }
                Text("Auto detecta ritmos binarios y tresillos. Las notas demasiado largas se escriben ligadas.",
                    style = MaterialTheme.typography.bodySmall)
                Text("Se crea un documento independiente. El MIDI original no se modifica.",
                    style = MaterialTheme.typography.bodySmall)
                Text("Advertencias de conversión", style = MaterialTheme.typography.titleSmall)
                preview.warnings.forEach { warning ->
                    Text("• $warning", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onImport(quantization, title) }, enabled = title.isNotBlank()) {
                Text("Importar")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun RenameDialog(title: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var edit by remember(title) { mutableStateOf(title) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Renombrar partitura") },
        text = { OutlinedTextField(edit, onValueChange = { edit = it }, singleLine = true, label = { Text("Título") }, modifier = Modifier.fillMaxWidth()) },
        confirmButton = { TextButton(onClick = { onSave(edit) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun NewScoreDialog(onDismiss: () -> Unit, onCreate: (CreateScoreOptions) -> Unit) {
    var title by remember { mutableStateOf("") }
    var numerator by remember { mutableStateOf("4") }
    var denominator by remember { mutableStateOf("4") }
    var bpm by remember { mutableStateOf("120") }
    var key by remember { mutableStateOf(KeySignature(0, Mode.MAJOR)) }
    var clef by remember { mutableStateOf(Clef.TREBLE) }
    var instrument by remember { mutableStateOf<InstrumentAssignment?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val choices = remember { KeyCatalog.allKeys().sortedWith(compareBy<KeySignature>({ it.mode }, { kotlin.math.abs(it.fifths) }, { it.fifths })) }
    val instruments = remember {
        listOf(
            null,
            InstrumentAssignment("Piano", 0),
            InstrumentAssignment("Guitarra acústica", 24, InstrumentTransposition(-12)),
            InstrumentAssignment("Flauta", 73)
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nueva partitura") },
        text = {
            Column(modifier = Modifier.fillMaxWidth().heightIn(max = 500.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Título (opcional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(value = numerator, onValueChange = { numerator = it }, label = { Text("Pulsos") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(value = denominator, onValueChange = { denominator = it }, label = { Text("Figura / compás") }, singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                OutlinedTextField(value = bpm, onValueChange = { bpm = it }, label = { Text("Tempo (BPM)") }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                SelectionDropdown("Tonalidad", KeyCatalog.name(key), choices, label = { KeyCatalog.name(it) }, onSelect = { key = it })
                SelectionDropdown("Clave", clef.label, Clef.entries, label = { it.label }, onSelect = { clef = it })
                SelectionDropdown("Instrumento (opcional)", instrument?.name ?: "Sin instrumento", instruments, label = { it?.name ?: "Sin instrumento" }, onSelect = { instrument = it })
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                try {
                    val newOptions = CreateScoreOptions(
                        title = title,
                        meter = Meter(numerator.toInt(), denominator.toInt()),
                        key = key,
                        bpm = bpm.toInt().also { require(it in 20..400) },
                        clef = clef,
                        instrument = instrument
                    )
                    onCreate(newOptions)
                } catch (_: IllegalArgumentException) {
                    error = "Comprueba el compás y el tempo (20–400 BPM)."
                }
            }) { Text("Crear") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}

@Composable
private fun <T> SelectionDropdown(
    title: String,
    selected: String,
    choices: List<T>,
    label: (T) -> String,
    onSelect: (T) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(title, style = MaterialTheme.typography.labelMedium, color = Muted)
        Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text(selected, modifier = Modifier.weight(1f), maxLines = 1)
                Text(" ▾")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                choices.forEach { choice ->
                    DropdownMenuItem(text = { Text(label(choice)) }, onClick = { onSelect(choice); expanded = false })
                }
            }
        }
    }
}

private fun formatDate(epochMs: Long): String =
    SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("es", "ES")).format(Date(epochMs))

/** Export file names are suggestions, never paths; the Android file picker owns the destination. */
private fun exportBaseName(document: ScoreDocument): String =
    document.title.replace(Regex("[\\/:*?\"<>|\\p{Cntrl}]"), "_")
        .trim().take(70).ifBlank { "Partitura" }
