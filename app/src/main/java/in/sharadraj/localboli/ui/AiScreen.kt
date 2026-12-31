package `in`.sharadraj.localboli.ui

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
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import `in`.sharadraj.localboli.ai.Prompts
import `in`.sharadraj.localboli.ai.Providers
import `in`.sharadraj.localboli.ai.Style
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.ai.Styles
import `in`.sharadraj.localboli.ai.label
import `in`.sharadraj.localboli.explain
import kotlinx.coroutines.launch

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
    var editing by remember { mutableStateOf<Style?>(null) }

    Page(tr(R.string.ai_rewriting), back) {
        item {
            Card {
                ToggleRow(tr(R.string.rewrite_ai), tr(R.string.rewrite_ai_text), ai.enabled) { on -> change { it.copy(enabled = on) } }
            }
        }
        if (!ai.enabled) return@Page

        item { Section(tr(R.string.server)) }
        item {
            Card {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Providers.all.forEach { p -> FilterChip(ai.url == p.url, { change { it.copy(url = p.url, model = if (it.url == p.url) it.model else "") }; models = null; status = null }, { Text(p.name) }) }
                    }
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
                                scope.launch { runCatching { app.ai.models(ai.url) }.fold({ models = it; status = if (it.isEmpty()) context.getString(R.string.no_models) else null }, { status = it.explain(context) }) }
                            }, enabled = ai.url.isNotBlank()) { Text(tr(R.string.choose)) }
                        })
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button({
                            status = context.getString(R.string.asking)
                            scope.launch {
                                status = runCatching { app.ai.complete(ai, Prompts.rewrite(Styles.builtIn.first(), "English", emptyList()), Prompts.dictation("um lets meet at four no wait at five tomorrow")) }.fold({ context.getString(R.string.works, it) }, { it.explain(context) })
                            }
                        }, enabled = ai.ready) { Text(tr(R.string.test)) }
                    }
                    status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }

        item { Section(tr(R.string.style)) }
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
