package `in`.sharadraj.localboli.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.Appearance

@Composable
fun BubbleScreen(back: () -> Unit) {
    val (app, s) = rememberApp()
    val set = app.settings::update
    Page(tr(R.string.button_look), back) {
        item { Section(tr(R.string.app)) }
        item { Card { AppLanguage(); Labelled(tr(R.string.appearance)) { Choice(Appearance.entries, s.appearance, { when (it) { Appearance.System -> R.string.like_phone; Appearance.Light -> R.string.light; Appearance.Dark -> R.string.dark } }) { a -> set { it.copy(appearance = a) } } } } }
        item { Section(tr(R.string.button)) }
        item {
            Card {
                ToggleRow(tr(R.string.show_button), null, s.bubble) { on -> set { it.copy(bubble = on) } }
                ToggleRow(tr(R.string.only_typing), tr(R.string.only_typing_text), s.bubbleOnlyWhenTyping) { on -> set { it.copy(bubbleOnlyWhenTyping = on) } }
                ToggleRow(tr(R.string.vibrate), null, s.haptics) { on -> set { it.copy(haptics = on) } }
                Text(
                    tr(R.string.drag_hint),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { Section(tr(R.string.button_style)) }
        item { LookCard(s, set) }
        item { Section(tr(R.string.text)) }
        item {
            Card {
                ToggleRow(tr(R.string.live_words), tr(R.string.live_words_text), s.livePreview) { on -> set { it.copy(livePreview = on) } }
                ToggleRow(tr(R.string.remove_fillers), null, s.removeFillers) { on -> set { it.copy(removeFillers = on) } }
                ToggleRow(tr(R.string.line_breaks), tr(R.string.line_breaks_text), s.spokenLineBreaks) { on -> set { it.copy(spokenLineBreaks = on) } }
                ToggleRow(tr(R.string.paragraphs), tr(R.string.paragraphs_text), s.paragraphs) { on -> set { it.copy(paragraphs = on) } }
            }
        }
        item { Section(tr(R.string.privacy)) }
        item {
            Card {
                ToggleRow(tr(R.string.keep_history), tr(R.string.keep_history_text), s.keepHistory) { on -> set { it.copy(keepHistory = on) } }
            }
        }
    }
}
