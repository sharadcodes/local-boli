package `in`.sharadraj.localboli.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.InputChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import `in`.sharadraj.localboli.App
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.Settings
import `in`.sharadraj.localboli.engine.Download
import `in`.sharadraj.localboli.engine.DownloadState
import `in`.sharadraj.localboli.engine.aboutText
import `in`.sharadraj.localboli.engine.languageName
import `in`.sharadraj.localboli.explain
import `in`.sharadraj.localboli.engine.megabytes
import `in`.sharadraj.localboli.engine.nativeLanguageName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the current choice of languages and model still needs from the internet. */
fun missingDownloads(app: App, s: Settings, installed: Set<String>): List<Download> = app.catalog.needed(s, installed).filter { it.file !in installed }

fun modelName(app: App, s: Settings): String =
    if (s.model == null) "TinyASR" else app.catalog.models.firstOrNull { it.download.file == s.model }?.name ?: s.model.removeSuffix(".gguf")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpeechScreen(back: () -> Unit) {
    val (app, s) = rememberApp()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val installed by app.models.installed.collectAsState()
    val downloads by app.models.downloads.collectAsState()
    var picking by remember { mutableStateOf(false) }
    var all by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importing = context.getString(R.string.copying_model)
            scope.launch {
                importing = runCatching { withContext(Dispatchers.IO) { app.models.import(uri) } }
                    .fold({ file -> app.settings.update { it.copy(model = file) }; null }, { it.explain(context) })
            }
        }
    }

    Page(tr(R.string.languages_models), back) {
        item { Section(tr(R.string.languages_you_speak)) }
        item {
            Card {
                FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    s.languages.forEach { l ->
                        InputChip(true, { if (s.languages.size > 1) app.settings.update { it.copy(languages = it.languages - l) } }, { Text(localName(l)) },
                            trailingIcon = { if (s.languages.size > 1) androidx.compose.material3.Icon(androidx.compose.ui.res.painterResource(R.drawable.ic_close), tr(R.string.remove), Modifier.padding(2.dp)) })
                    }
                    TextButton({ picking = true }) { Text(tr(R.string.add_language)) }
                }
                Text(
                    if (s.languages.size == 1) tr(R.string.one_language) else tr(R.string.many_languages),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if ("hi" in s.languages) item {
            Card {
                Labelled(tr(R.string.hindi_letters)) {
                    Choice(listOf(false, true), s.latinHindi, { if (it) R.string.letters_latin else R.string.letters_hindi }) { v -> app.settings.update { it.copy(latinHindi = v, latinHindiApps = emptyMap()) } }
                }
                Text(
                    tr(R.string.hindi_letters_text),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        item { Section(tr(R.string.speech_model)) }
        item {
            val need = app.catalog.needed(s.copy(model = null), installed)
            ModelCard("TinyASR", tr(R.string.tinyasr_about), need, s.model == null, installed, downloads, app) { app.settings.update { it.copy(model = null) } }
        }
        val models = app.catalog.models
        val fitting = models.filter { m -> s.languages.all(m::knows) }
        val shown = if (all) models else fitting
        items(shown, key = { it.id }) { m ->
            val unknown = s.languages.filterNot(m::knows)
            ModelCard(m.name, (m.aboutText()?.let { tr(it) } ?: m.about) + if (unknown.isEmpty()) "" else " " + tr(R.string.not_for, unknown.map { localName(it) }.joinToString(", ")), listOf(m.download), s.model == m.download.file, installed, downloads, app, license = m.license) {
                app.settings.update { it.copy(model = m.download.file) }
            }
        }
        val own = installed.filter { f -> f.endsWith(".gguf") && models.none { it.download.file == f } }
        items(own, key = { it }) { f ->
            ModelCard(f.removeSuffix(".gguf"), tr(R.string.added_by_you), listOf(Download(f, "", app.models.size(f), "", false)), s.model == f, installed, downloads, app) { app.settings.update { it.copy(model = f) } }
        }
        item {
            Card {
                if (fitting.size < models.size) LinkRow(if (all) tr(R.string.models_mine) else tr(R.string.models_other)) { all = !all }
                LinkRow(tr(R.string.add_model), importing ?: tr(R.string.add_model_text)) { if (importing?.endsWith("…") != true) pick.launch(arrayOf("*/*")) }
            }
        }
        item {
            Text(tr(R.string.larger_models), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (picking) LanguagePicker(app, s) { picking = false }
}

/** [forget] is called before the chosen model is deleted. */
@Composable
internal fun ModelCard(
    name: String, about: String, files: List<Download>, selected: Boolean, installed: Set<String>, downloads: Map<String, DownloadState>, app: App,
    license: String? = null, forget: () -> Unit = { app.settings.update { it.copy(model = null) } }, onSelect: () -> Unit,
) {
    val missing = files.filter { it.file !in installed }
    val running = missing.mapNotNull { downloads[it.file] as? DownloadState.Running }
    val failed = missing.firstNotNullOfOrNull { (downloads[it.file] as? DownloadState.Failed)?.reason }
    val size = megabytes(files.sumOf { it.size })
    Card {
        ActionRow(name, about, onClick = { onSelect(); if (running.isEmpty()) missing.forEach(app.models::download) }) { RadioButton(selected, null) }
        ActionRow(
            title = "", detail = when {
                failed != null -> failed.explain(LocalContext.current)
                running.isNotEmpty() -> tr(R.string.downloading, (running.sumOf { it.done } * 100 / running.sumOf { it.total }).toInt(), megabytes(missing.sumOf { it.size }))
                missing.isEmpty() -> tr(R.string.on_phone, size)
                else -> tr(R.string.download_size, megabytes(missing.sumOf { it.size }))
            } + (license?.takeIf { missing.isNotEmpty() && running.isEmpty() && failed == null }?.let { if (it == "other") " · " + tr(R.string.own_license) else " · $it" } ?: ""),
        ) {
            when {
                running.isNotEmpty() -> TextButton({ missing.forEach(app.models::cancel) }) { Text(tr(R.string.stop)) }
                missing.isNotEmpty() -> TextButton({ missing.forEach(app.models::download) }) { Text(if (failed == null) tr(R.string.download) else tr(R.string.try_again)) }
                license != null || files.singleOrNull()?.url == "" -> SmallIcon(R.drawable.ic_delete, tr(R.string.delete) + " " + name) {
                    if (selected) forget()
                    files.forEach { app.models.delete(it.file) }
                }
            }
        }
        if (running.isNotEmpty()) LinearProgressIndicator({ running.sumOf { it.done }.toFloat() / running.sumOf { it.total } }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp))
    }
}

@Composable
fun LanguagePicker(app: App, s: Settings, onDone: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val reader = LocalConfiguration.current.locales[0]
    val all = remember(reader) { app.catalog.languages.sortedBy { languageName(it, reader) } }
    val found = remember(query, all) { all.filter { languageName(it, reader).contains(query.trim(), true) || nativeLanguageName(it).contains(query.trim(), true) } }
    AlertDialog(
        onDone, { TextButton(onDone) { Text(tr(R.string.done)) } },
        title = { Text(tr(R.string.languages_you_speak)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text(tr(R.string.search)) }, singleLine = true)
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(found, key = { it }) { l ->
                        val on = l in s.languages
                        val toggle = { app.settings.update { c -> val n = if (l in c.languages) c.languages - l else c.languages + l; if (n.isEmpty()) c else c.copy(languages = n) } }
                        ActionRow(localName(l), nativeLanguageName(l).takeIf { it != languageName(l, reader) }, onClick = toggle) { Checkbox(on, null) }
                    }
                }
            }
        },
    )
}
