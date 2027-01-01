package `in`.sharadraj.localboli.ui

import android.app.ActivityManager
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import `in`.sharadraj.localboli.ai.AiConfig
import `in`.sharadraj.localboli.ai.LocalModels
import `in`.sharadraj.localboli.ai.Prompts
import `in`.sharadraj.localboli.ai.Providers
import `in`.sharadraj.localboli.ai.Style
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.ai.Styles
import `in`.sharadraj.localboli.ai.Where
import `in`.sharadraj.localboli.ai.aiLibrary
import `in`.sharadraj.localboli.ai.label
import `in`.sharadraj.localboli.data.Way
import `in`.sharadraj.localboli.explain
import kotlinx.coroutines.launch
import kotlin.math.ceil

@Composable
fun AiScreen(back: () -> Unit) {
    val (app, s) = rememberApp()
    val ai = s.ai
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val change = { f: (AiConfig) -> AiConfig -> app.settings.update { it.copy(ai = f(it.ai)) } }
    var key by remember { mutableStateOf(app.secret.get()) }
    var status by remember { mutableStateOf<String?>(null) }
    var models by remember { mutableStateOf<List<String>?>(null) }
    var tested by remember { mutableStateOf<String?>(null) }
    val installed by app.models.installed.collectAsState()
    val downloads by app.models.downloads.collectAsState()
    val able = remember { aiLibrary() != null }
    val memory = remember { ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.totalMem.let { ceil(it / 1073741824.0).toInt() } }
    var editing by remember { mutableStateOf<Style?>(null) }

    Page(tr(R.string.ai_rewriting), back) {
        item {
            Card {
                ToggleRow(tr(R.string.rewrite_ai), tr(R.string.rewrite_ai_text), ai.enabled) { on ->
                    // until there is a service, the phone is the simpler start
                    change { it.copy(enabled = on, where = if (it.url.isBlank() && able) Where.Phone else it.where) }
                }
            }
        }
        if (!ai.enabled) return@Page

        item { Section(tr(R.string.ai_where)) }
        item {
            Card {
                ActionRow(tr(R.string.ai_phone), tr(R.string.ai_phone_text), onClick = { change { it.copy(where = Where.Phone) }; status = null }) { RadioButton(ai.where == Where.Phone, null) }
                ActionRow(tr(R.string.ai_online), tr(R.string.ai_online_text), onClick = { change { it.copy(where = Where.Online) }; status = null }) { RadioButton(ai.where == Where.Online, null) }
            }
        }
        if (ai.where == Where.Phone) {
            item { Section(tr(R.string.ai_model)) }
            if (!able) item { Card { Hint(tr(R.string.ai_phone_old), Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) } }
            else {
                items(LocalModels.all, key = { it.id }) { m ->
                    val about = tr(m.about) + if (memory < m.memory) " " + tr(R.string.ai_memory, memory, m.memory) else ""
                    ModelCard(m.name, about, listOf(m.download), ai.localModel == m.id, installed, downloads, app, "Apache-2.0", forget = { app.ai.local.release(); change { it.copy(localModel = "") } }) {
                        // rewriting every sentence takes seconds on a phone, so that is left to those who ask for it
                        change { it.copy(localModel = m.id, style = if (it.localModel.isEmpty()) null else it.style) }
                    }
                }
                item { Hint(tr(R.string.ai_model_text), Modifier.padding(horizontal = 4.dp)) }
            }
        } else item { Section(tr(R.string.server)) }
        if (ai.where == Where.Online) item {
            Card {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Hint(tr(R.string.ai_service_text))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Providers.all.forEach { p -> FilterChip(ai.url == p.url, { change { it.copy(url = p.url, model = if (it.url == p.url) it.model else "") }; models = null; status = null }, { Text(p.name) }) }
                    }
                    Providers.all.find { it.url == ai.url }?.keys?.let { page -> TextButton({ context.open(page) }) { Text(tr(R.string.ai_get_key)) } }
                    OutlinedTextField(ai.url, { v -> change { it.copy(url = v) } }, Modifier.fillMaxWidth(), label = { Text(tr(R.string.address)) }, singleLine = true, textStyle = Mono, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    OutlinedTextField(
                        key, { key = it.trim(); app.secret.set(key) }, Modifier.fillMaxWidth(), label = { Text(tr(R.string.api_key)) }, singleLine = true,
                        supportingText = { Text(tr(R.string.api_key_text)) },
                        visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    OutlinedTextField(ai.model, { v -> change { it.copy(model = v) } }, Modifier.fillMaxWidth(), label = { Text(tr(R.string.model)) }, singleLine = true, textStyle = Mono,
                        trailingIcon = {
                            TextButton({
                                status = context.getString(R.string.loading_models)
                                scope.launch { runCatching { app.ai.client.models(ai.url) }.fold({ models = it; status = if (it.isEmpty()) context.getString(R.string.no_models) else null }, { status = it.explain(context) }) }
                            }, enabled = ai.url.isNotBlank()) { Text(tr(R.string.choose)) }
                        })
                    status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }

        if (ai.ready(installed)) item {
            Card {
                ActionRow(tr(R.string.ai_try), tested ?: tr(R.string.ai_try_text, EXAMPLE), onClick = {
                    tested = context.getString(R.string.asking)
                    scope.launch { tested = runCatching { app.ai.ask(Prompts.improve(EXAMPLE, Prompts.FIX)) { tested = it } }.fold({ context.getString(R.string.works, it) }, { it.explain(context) }) }
                }) { Text(tr(R.string.test), color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelLarge) }
            }
        }

        if (s.way == Way.Keyboard) {
            item { Section(tr(R.string.ai_keyboard)) }
            item { Card { Hint(tr(R.string.ai_keyboard_text), Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) } }
        }
        item { Section(tr(R.string.ai_dictation)) }
        item { Hint(tr(R.string.ai_dictation_text), Modifier.padding(horizontal = 4.dp)) }
        item {
            Card {
                ActionRow(tr(R.string.as_spoken), tr(R.string.no_ai), onClick = { change { it.copy(style = null) } }) { RadioButton(ai.styles.none { it.id == ai.style }, null) }
                ai.styles.forEach { st ->
                    ActionRow(st.label(context), st.prompt.let { if (it.length > 90) it.take(88).substringBeforeLast(' ') + "…" else it }, onClick = { change { it.copy(style = st.id) } }) {
                        TextButton({ editing = st }) { Text(tr(R.string.edit)) }
                        RadioButton(st.id == ai.style, null)
                    }
                }
                LinkRow(tr(R.string.new_style), tr(R.string.new_style_text)) { editing = Style("custom-${System.currentTimeMillis()}", "", "") }
            }
        }
        item {
            Card {
                ToggleRow(tr(R.string.per_app), tr(R.string.per_app_text), ai.perApp) { on -> change { it.copy(perApp = on) } }
                if (ai.perApp && ai.apps.isNotEmpty()) LinkRow(tr(R.string.forget_styles, ai.apps.size)) { change { it.copy(apps = emptyMap()) } }
                ToggleRow(tr(R.string.edit_selection), tr(R.string.edit_selection_text), ai.editSelection) { on -> change { it.copy(editSelection = on) } }
            }
        }
    }

    models?.let { list ->
        if (list.isNotEmpty()) AlertDialog({ models = null }, { TextButton({ models = null }) { Text(tr(R.string.close)) } }, title = { Text(tr(R.string.model)) }, text = {
            LazyColumn(Modifier.heightIn(max = 460.dp)) { items(list) { m -> ActionRow(m, onClick = { change { it.copy(model = m) }; models = null }) {} } }
        })
    }
    editing?.let { st -> StyleDialog(st, ai, { editing = null }, change) }
}

private const val EXAMPLE = "i cant come today, my son are sick"

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) = Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun StyleDialog(st: Style, ai: AiConfig, close: () -> Unit, change: ((AiConfig) -> AiConfig) -> Unit) {
    var name by remember { mutableStateOf(st.name) }
    var prompt by remember { mutableStateOf(st.prompt) }
    val exists = ai.styles.any { it.id == st.id }
    val original = Styles.builtIn.firstOrNull { it.id == st.id }
    AlertDialog(
        close,
        confirmButton = {
            TextButton({
                val new = st.copy(name = name.trim(), prompt = prompt.trim())
                change { c -> c.copy(styles = if (exists) c.styles.map { if (it.id == st.id) new else it } else c.styles + new) }
                close()
            }, enabled = name.isNotBlank() && prompt.isNotBlank()) { Text(tr(R.string.save)) }
        },
        dismissButton = {
            Row {
                if (exists) TextButton({ change { c -> c.copy(styles = c.styles.filter { it.id != st.id }, style = c.style.takeIf { it != st.id }) }; close() }) { Text(tr(R.string.delete)) }
                if (original != null && original.prompt != prompt) TextButton({ name = original.name; prompt = original.prompt }) { Text(tr(R.string.reset)) }
                TextButton(close) { Text(tr(R.string.cancel)) }
            }
        },
        title = { Text(if (exists) tr(R.string.edit_style) else tr(R.string.new_style)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(tr(R.string.name)) }, singleLine = true)
                OutlinedTextField(prompt, { prompt = it }, label = { Text(tr(R.string.what_should_ai)) }, minLines = 4, maxLines = 10, supportingText = { Text(tr(R.string.language_hint)) })
            }
        },
    )
}
