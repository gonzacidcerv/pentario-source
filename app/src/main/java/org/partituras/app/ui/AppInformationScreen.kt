package org.partituras.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import org.partituras.app.AppLanguages
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

internal enum class InformationPage { ABOUT, INSTRUCTIONS }

private fun Context.hostActivity(): Activity? {
    var current: Context? = this
    while (current != null) {
        if (current is Activity) return current
        current = (current as? ContextWrapper)?.baseContext
    }
    return null
}

/** Full-screen, independently scrollable help. Does not dispose the editor underneath. */
@Composable
internal fun AppInformationScreen(
    page: InformationPage,
    onClose: () -> Unit,
    onNavigate: (InformationPage) -> Unit,
    onCheckUpdates: () -> Unit,
    automaticUpdates: Boolean,
    onAutomaticUpdatesChanged: (Boolean) -> Unit,
    updatesConfigured: Boolean
) {
    val context = LocalContext.current
    val version = remember(context) {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: ""
        }.getOrDefault("")
    }
    val about = page == InformationPage.ABOUT
    val sections = (if (about) InformationStringIds.aboutHeading else InformationStringIds.instructionHeading)
        .zip(if (about) InformationStringIds.aboutBody else InformationStringIds.instructionBody)
        .map { (heading, body) -> InformationSection(context.getString(heading), context.getString(body)) }
    var languageExpanded by remember { mutableStateOf(false) }
    val selectedLanguage = AppLanguages.selected(context)
    val languageNames = mapOf("auto" to "Automático / System", "es" to "Español", "en" to "English",
        "fr" to "Français", "de" to "Deutsch", "it" to "Italiano", "pt" to "Português")
    var search by remember(page) { mutableStateOf("") }
    val visibleSections = if (search.isBlank()) sections else sections.filter {
        it.heading.contains(search.trim(), ignoreCase = true) ||
            it.body.contains(search.trim(), ignoreCase = true)
    }
    val heading = if (about) "Acerca de" else "Instrucciones"
    val other = if (about) "Instrucciones" else "Acerca de"
    Surface(modifier = Modifier.fillMaxSize(), color = Cloud) {
        Column(Modifier.fillMaxSize()) {
            Surface(color = Color.White, shadowElevation = 2.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onClose) { Text("\u2039 Volver") }
                    Text(heading, color = Ink, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onNavigate(if (about) InformationPage.INSTRUCTIONS else InformationPage.ABOUT) }) {
                        Text(other)
                    }
                }
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                item {
                    Column(Modifier.fillMaxWidth().widthIn(max = 760.dp)) {
                        Text("PENTARIO", color = Accent, fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.headlineSmall)
                        if (about) {
                            Text("${context.getString(UiTranslations.ids.getValue("Versión"))} ${version.ifBlank { "—" }}", color = Muted,
                                style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(8.dp))
                            Text(AppInformationContent.author, style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold, color = Ink)
                            Text(AppInformationContent.originalCredits,
                                style = MaterialTheme.typography.bodyMedium, color = Accent)
                        } else {
                            Text("Gu\u00eda de uso sin conexi\u00f3n", color = Muted,
                                style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
                if (about) {
                    item {
                        ElevatedCard(modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp),
                            colors = CardDefaults.elevatedCardColors(containerColor = Color.White)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Idioma de la aplicación", fontWeight = FontWeight.SemiBold, color = Ink)
                                Box {
                                    OutlinedButton(onClick = { languageExpanded = true }) {
                                        Text(languageNames[selectedLanguage] ?: "Automático / System")
                                        Text(" ▾")
                                    }
                                    DropdownMenu(expanded = languageExpanded, onDismissRequest = { languageExpanded = false }) {
                                        AppLanguages.supported.forEach { code ->
                                            DropdownMenuItem(text = { Text(languageNames[code] ?: code) },
                                                onClick = {
                                                    languageExpanded = false
                                                    if (selectedLanguage != code) context.hostActivity()?.let { activity ->
                                                        AppLanguages.change(activity, code)
                                                    }
                                                })
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item {
                        ElevatedCard(modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp),
                            colors = CardDefaults.elevatedCardColors(containerColor = Color.White)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Actualizaciones", fontWeight = FontWeight.SemiBold, color = Ink)
                                Row(verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Buscar al abrir la aplicación", modifier = Modifier.weight(1f), color = Ink)
                                    Switch(checked = automaticUpdates, enabled = updatesConfigured,
                                        onCheckedChange = onAutomaticUpdatesChanged)
                                }
                                if (!updatesConfigured) {
                                    Text("Actualizaciones no configuradas", color = Muted)
                                }
                                OutlinedButton(onClick = onCheckUpdates, enabled = updatesConfigured) {
                                    Text("Buscar actualizaciones")
                                }
                                Text("El proyecto sigue funcionando sin conexión.",
                                    style = MaterialTheme.typography.bodySmall, color = Muted)
                            }
                        }
                    }
                }
                if (!about) {
                    item {
                        OutlinedTextField(
                            value = search, onValueChange = { search = it },
                            label = { Text("Buscar en instrucciones") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp)
                        )
                    }
                }
                if (visibleSections.isEmpty()) {
                    item {
                        Text("No hay instrucciones que coincidan con la búsqueda.",
                            color = Muted, modifier = Modifier.padding(vertical = 14.dp))
                    }
                }
                items(visibleSections, key = { it.heading }) { section ->
                    ElevatedCard(
                        modifier = Modifier.fillMaxWidth().widthIn(max = 760.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.elevatedCardColors(containerColor = Color.White)
                    ) {
                        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Text(section.heading, style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold, color = Ink)
                            Text(section.body, style = MaterialTheme.typography.bodyMedium, color = Muted)
                        }
                    }
                }
                item {
                    Text("PENTARIO \u00b7 Sin anuncios \u00b7 Sin conexi\u00f3n",
                        color = Muted, style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(vertical = 12.dp))
                }
            }
        }
    }
}
