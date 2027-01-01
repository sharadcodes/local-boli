package `in`.sharadraj.localboli.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.DictionaryWord
import `in`.sharadraj.localboli.data.Snippet

/** A pair being edited. [index] is -1 for a new one. */
private data class Edit(val snippet: Boolean, val index: Int, val first: String = "", val second: String = "")

@Composable
fun WordsScreen(back: () -> Unit) {
    val (app, s) = rememberApp()
    var edit by remember { mutableStateOf<Edit?>(null) }

    Page(tr(R.string.dictionary_snippets), back) {
        item { Section(tr(R.string.dictionary)) }
        item {
            Card {
                s.dictionary.forEachIndexed { i, w -> LinkRow(w.word, w.heardAs.takeIf { it.isNotBlank() }?.let { tr(R.string.instead_of, it) }) { edit = Edit(false, i, w.word, w.heardAs) } }
                LinkRow(tr(R.string.add_word), tr(R.string.add_word_text)) { edit = Edit(false, -1) }
            }
        }
        item { Section(tr(R.string.snippets)) }
        item {
            Card {
                s.snippets.forEachIndexed { i, n -> LinkRow("“${n.trigger}”", n.text.replace('\n', ' ').take(80)) { edit = Edit(true, i, n.trigger, n.text) } }
                LinkRow(tr(R.string.add_snippet), tr(R.string.add_snippet_text)) { edit = Edit(true, -1) }
            }
        }
        item { Section(tr(R.string.clean_up)) }
        item {
            Card {
                val set = app.settings::update
                ToggleRow(tr(R.string.remove_fillers), null, s.removeFillers) { on -> set { it.copy(removeFillers = on) } }
                ToggleRow(tr(R.string.line_breaks), tr(R.string.line_breaks_text), s.spokenLineBreaks) { on -> set { it.copy(spokenLineBreaks = on) } }
                ToggleRow(tr(R.string.paragraphs), tr(R.string.paragraphs_text), s.paragraphs) { on -> set { it.copy(paragraphs = on) } }
            }
        }
    }

    edit?.let { e ->
        fun <T> List<T>.with(v: T?) = when {
            e.index < 0 -> if (v == null) this else this + v
            v == null -> filterIndexed { i, _ -> i != e.index }
            else -> mapIndexed { i, old -> if (i == e.index) v else old }
        }
        PairDialog(e, { edit = null }) { first, second ->
            app.settings.update { c ->
                if (e.snippet) c.copy(snippets = c.snippets.with(first?.let { Snippet(it, second) }))
                else c.copy(dictionary = c.dictionary.with(first?.let { DictionaryWord(it, second) }))
            }
            edit = null
        }
    }
}

@Composable
private fun PairDialog(e: Edit, close: () -> Unit, save: (String?, String) -> Unit) {
    var first by remember { mutableStateOf(e.first) }
    var second by remember { mutableStateOf(e.second) }
    AlertDialog(
        close,
        confirmButton = { TextButton({ save(first.trim(), second.trim()) }, enabled = first.isNotBlank() && (!e.snippet || second.isNotBlank())) { Text(tr(R.string.save)) } },
        dismissButton = {
            Row {
                if (e.index >= 0) TextButton({ save(null, "") }) { Text(tr(R.string.delete)) }
                TextButton(close) { Text(tr(R.string.cancel)) }
            }
        },
        title = { Text(if (e.snippet) tr(R.string.snippet) else tr(R.string.word)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(first, { first = it }, label = { Text(if (e.snippet) tr(R.string.when_i_say) else tr(R.string.word_or_name)) }, singleLine = true)
                if (e.snippet) OutlinedTextField(second, { second = it }, label = { Text(tr(R.string.write)) }, minLines = 3, maxLines = 8)
                else OutlinedTextField(second, { second = it }, label = { Text(tr(R.string.heard_as)) }, supportingText = { Text(tr(R.string.commas)) })
            }
        },
    )
}
