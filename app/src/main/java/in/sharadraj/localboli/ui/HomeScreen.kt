package `in`.sharadraj.localboli.ui

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS
import android.text.format.DateUtils
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.Updates
import `in`.sharadraj.localboli.data.Entry
import `in`.sharadraj.localboli.data.Settings
import `in`.sharadraj.localboli.data.Way
import `in`.sharadraj.localboli.engine.DownloadState
import `in`.sharadraj.localboli.ai.Where
import `in`.sharadraj.localboli.engine.megabytes
import `in`.sharadraj.localboli.explain
import `in`.sharadraj.localboli.service.BoliService
import `in`.sharadraj.localboli.service.hasKeyboard
import `in`.sharadraj.localboli.service.usesKeyboard
import kotlinx.coroutines.delay

private fun Context.canRecord() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

@Composable
fun HomeScreen(go: (Screen) -> Unit) {
    val (app, s) = rememberApp()
    val context = LocalContext.current
    var microphone by remember { mutableStateOf(context.canRecord()) }
    var keyboard by remember { mutableStateOf(context.hasKeyboard()) }
    var chosen by remember { mutableStateOf(context.usesKeyboard()) }
    val service by BoliService.isConnected.collectAsState()
    val installed by app.models.installed.collectAsState()
    val downloads by app.models.downloads.collectAsState()
    val history by app.history.entries.collectAsState()
    val snoozed by app.snoozedUntil.collectAsState()
    val newer by app.updates.newer.collectAsState()
    val missing = missingDownloads(app, s, installed)
    val wayOn = if (s.way == Way.Button) service else keyboard
    val ready = microphone && wayOn && missing.isEmpty()

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { microphone = context.canRecord() }
    // both can also change in Android's settings
    LaunchedEffect(Unit) { while (true) { microphone = context.canRecord(); keyboard = context.hasKeyboard(); chosen = context.usesKeyboard(); delay(700) } }

    Page("Local Boli", null) {
        if (!microphone) item {
            Step(tr(R.string.allow_mic), tr(R.string.allow_mic_text), tr(R.string.allow)) {
                if (Build.VERSION.SDK_INT >= 33) ask.launch(arrayOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.POST_NOTIFICATIONS)) else ask.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
            }
        }
        else if (!wayOn) {
            item { if (s.way == Way.Button) ServiceStep(context) else KeyboardStep(context) }
            item { TextButton({ go(Screen.Ways) }, Modifier.fillMaxWidth()) { Text(tr(R.string.other_way)) } }
        }
        if (missing.isNotEmpty()) item {
            val running = missing.mapNotNull { downloads[it.file] as? DownloadState.Running }
            Step(
                tr(R.string.download_model),
                (missing.firstNotNullOfOrNull { (downloads[it.file] as? DownloadState.Failed)?.reason })?.explain(context) ?: tr(R.string.download_model_text),
                if (running.isEmpty()) tr(R.string.download_size, megabytes(missing.sumOf { it.size })) else tr(R.string.downloaded_percent, (running.sumOf { it.done } * 100 / running.sumOf { it.total }).toInt()),
                enabled = running.isEmpty(),
            ) { missing.forEach(app.models::download) }
        }
        if (snoozed > SystemClock.elapsedRealtime()) item {
            Step(tr(R.string.hidden), tr(R.string.hidden_text), tr(R.string.show_now)) { app.snoozedUntil.value = 0 }
        }
        if (ready) newer?.let { version ->
            item { Step(tr(R.string.update_title, version), tr(R.string.update_text), tr(R.string.update_get)) { context.open(Updates.RELEASES) } }
        }
        if (ready && s.way == Way.Keyboard && !chosen) item {
            Step(tr(R.string.keyboard_select), tr(R.string.keyboard_select_text), tr(R.string.choose_keyboard)) { context.getSystemService(InputMethodManager::class.java).showInputMethodPicker() }
        }
        if (ready && (s.way == Way.Button || chosen)) item { TryIt(s.way == Way.Button) }
        if (!s.thanked) usage(history).let { (words, saved) ->
            if (words >= THANKS_AFTER_WORDS && saved > 0) item { ThanksCard(words, saved) { app.settings.update { it.copy(thanked = true) } } }
        }
        item { Section(tr(R.string.part_writing)) }
        item {
            Card {
                LinkRow(tr(if (s.way == Way.Keyboard) R.string.way_keyboard else R.string.way_button), if (s.way == Way.Keyboard) tr(R.string.way_keyboard_text) else if (s.bubble) tr(R.string.way_button_text) else tr(R.string.off)) { go(Screen.Speaking) }
                LinkRow(tr(R.string.ai_rewriting), if (s.ai.ready(installed)) tr(if (s.ai.where == Where.Phone) R.string.ai_phone else R.string.ai_online) else tr(if (s.ai.enabled) R.string.ai_unfinished else R.string.ai_off_text)) { go(Screen.Ai) }
                LinkRow(tr(R.string.languages_models), s.languages.map { localName(it) }.joinToString(", ") + " · " + modelName(app, s)) { go(Screen.Speech) }
                LinkRow(tr(R.string.dictionary_snippets), tr(R.string.dictionary_counts, s.dictionary.size, s.snippets.size)) { go(Screen.Words) }
            }
        }
        item { Section(tr(R.string.part_app)) }
        item {
            Card {
                LinkRow(tr(R.string.app_settings), tr(R.string.app_settings_text)) { go(Screen.Settings) }
                LinkRow(tr(R.string.how_it_works), tr(R.string.how_it_works_text)) { go(Screen.Guide) }
            }
        }
        item { AuthorCard { go(Screen.About) } }
        if (history.isNotEmpty()) {
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Section(tr(R.string.history) + (speed(history)?.let { " · " + tr(R.string.words_minute, it) } ?: ""))
                    TextButton({ app.history.clear() }) { Text(tr(R.string.clear_all)) }
                }
            }
            items(history, key = { it.time }) { e -> HistoryCard(e, { copy(context, e.text) }, { app.history.delete(e) }) }
        }
    }
}

/** Words a minute, when there is enough to tell. */
private fun speed(h: List<Entry>): Int? {
    val timed = h.filter { it.seconds > 1 }
    val minutes = timed.sumOf { it.seconds.toDouble() } / 60
    if (minutes < 0.5) return null
    val words = timed.sumOf(::words)
    return (words / minutes).toInt()
}

private const val THANKS_AFTER_WORDS = 1000
/** A common speed for typing on a phone. */
private const val TYPING_WORDS_PER_MINUTE = 36.0

private fun words(e: Entry) = e.text.trim().split(Regex("\\s+")).size

/** Words in the history, and the minutes speaking them was quicker than typing them. */
private fun usage(h: List<Entry>): Pair<Int, Int> {
    val words = h.sumOf(::words)
    return words to (words / TYPING_WORDS_PER_MINUTE - h.sumOf { it.seconds.toDouble() } / 60).toInt()
}

private fun copy(context: Context, text: String) =
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Local Boli", text))

@Composable
private fun Step(title: String, detail: String, action: String, enabled: Boolean = true, extra: @Composable () -> Unit = {}, onClick: () -> Unit) {
    Card(color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick, enabled = enabled) { Text(action) }
                extra()
            }
        }
    }
}

@Composable
private fun ServiceStep(context: Context) {
    val restricted = Build.VERSION.SDK_INT >= 33
    Step(
        tr(R.string.turn_on),
        tr(R.string.turn_on_text) + if (restricted) "\n\n" + tr(R.string.turn_on_restricted) else "",
        tr(R.string.open_accessibility),
        extra = {
            if (restricted) TextButton({ context.startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))) }) { Text(tr(R.string.app_info)) }
        },
    ) { context.startActivity(Intent(ACTION_ACCESSIBILITY_SETTINGS)) }
}

@Composable
private fun KeyboardStep(context: Context) =
    Step(tr(R.string.turn_on_keyboard), tr(R.string.turn_on_keyboard_text), tr(R.string.open_keyboards)) { context.startActivity(Intent(ACTION_INPUT_METHOD_SETTINGS)) }

/** [button]: the floating button is on; otherwise our keyboard is what there is to try. */
@Composable
private fun TryIt(button: Boolean) {
    var text by rememberSaveable { mutableStateOf("") }
    Card {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr(R.string.try_it), style = MaterialTheme.typography.titleMedium)
            Text(tr(if (button) R.string.try_it_text else R.string.try_keyboard_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), placeholder = { Text(tr(R.string.words_here)) }, minLines = 2, shape = RoundedCornerShape(14.dp), keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences))
        }
    }
}

@Composable
private fun HistoryCard(e: Entry, onCopy: () -> Unit, onDelete: () -> Unit) {
    var raw by rememberSaveable(e.time) { mutableStateOf(false) }
    Card {
        Column(Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp)) {
            Text(if (raw) e.raw ?: e.text else e.text, Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyLarge)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(DateUtils.getRelativeTimeSpanString(e.time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (e.raw != null) TextButton({ raw = !raw }) { Text(if (raw) tr(R.string.show_result) else tr(R.string.as_spoken)) }
                SmallIcon(R.drawable.ic_copy, tr(R.string.copy), onCopy)
                SmallIcon(R.drawable.ic_delete, tr(R.string.delete), onDelete)
            }
        }
    }
}
