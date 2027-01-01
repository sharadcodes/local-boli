package `in`.sharadraj.localboli.ui

import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.Settings
import `in`.sharadraj.localboli.data.Strength
import `in`.sharadraj.localboli.data.Way
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The button or the keyboard: which one, how it behaves, and what it looks like. */
@Composable
fun SpeakingScreen(ways: () -> Unit, back: () -> Unit) {
    val (app, s) = rememberApp()
    val set = app.settings::update
    val button = s.way == Way.Button
    Page(tr(if (button) R.string.way_button else R.string.way_keyboard), back) {
        item { Card { LinkRow(tr(if (button) R.string.way_button else R.string.keyboard_name), tr(R.string.ways_change), ways) } }
        if (button) {
            item {
                Card {
                    ToggleRow(tr(R.string.show_button), null, s.bubble) { on -> set { it.copy(bubble = on) } }
                    ToggleRow(tr(R.string.only_typing), tr(R.string.only_typing_text), s.bubbleOnlyWhenTyping) { on -> set { it.copy(bubbleOnlyWhenTyping = on) } }
                    ToggleRow(tr(R.string.vibrate), null, s.haptics) { on -> set { it.copy(haptics = on) } }
                    LiveWords(s, set)
                    Text(
                        tr(R.string.drag_hint),
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item { Section(tr(R.string.button_style)) }
            item { LookCard(s, set) }
        } else keyboard(s, set) { app.clips.deleteAll() }
    }
}

@Composable
private fun LiveWords(s: Settings, set: ((Settings) -> Settings) -> Unit) =
    ToggleRow(tr(R.string.live_words), tr(R.string.live_words_text), s.livePreview) { on -> set { it.copy(livePreview = on) } }

private fun LazyListScope.keyboard(s: Settings, set: ((Settings) -> Settings) -> Unit, forgetClips: () -> Unit) {
    fun part(title: Int, content: @Composable () -> Unit) {
        item { Section(tr(title)) }
        item { Card { content() } }
    }
    part(R.string.part_typing) {
        ToggleRow(tr(R.string.auto_correct), tr(R.string.auto_correct_text), s.autoCorrect) { on -> set { it.copy(autoCorrect = on) } }
        ToggleRow(tr(R.string.suggestions), tr(R.string.suggestions_text), s.suggestions) { on -> set { it.copy(suggestions = on) } }
        ToggleRow(tr(R.string.glide), tr(R.string.glide_text), s.glide) { on -> set { it.copy(glide = on) } }
        ToggleRow(tr(R.string.hinglish), tr(R.string.hinglish_text), s.writesHinglish) { on -> set { it.copy(hinglish = on) } }
    }
    part(R.string.part_keys) {
        ToggleRow(tr(R.string.number_row), null, s.numberRow) { on -> set { it.copy(numberRow = on) } }
        ToggleRow(tr(R.string.hold_signs), tr(R.string.hold_signs_text), s.holdSigns) { on -> set { it.copy(holdSigns = on) } }
        ToggleRow(tr(R.string.key_borders), null, s.keyBorders) { on -> set { it.copy(keyBorders = on) } }
    }
    item { Section(tr(R.string.key_look)) }
    item { KeyboardLookCard(s, set) }
    part(R.string.part_feel) {
        Labelled(tr(R.string.vibrate)) { Choice(STRENGTHS, s.keyVibration.takeIf { s.haptics }, ::strength) { v -> set { it.copy(haptics = v != null, keyVibration = v ?: it.keyVibration) } } }
        Labelled(tr(R.string.key_sound)) { Choice(STRENGTHS, s.keySound, ::strength) { v -> set { it.copy(keySound = v) } } }
    }
    part(R.string.clipboard) {
        ToggleRow(tr(R.string.clips_toggle), tr(R.string.clips_text), s.keepClips) { on ->
            set { it.copy(keepClips = on) }
            if (!on) forgetClips()
        }
    }
    part(R.string.part_speaking) { LiveWords(s, set) }
}

private val STRENGTHS = listOf(null) + Strength.entries

private fun strength(s: Strength?) = when (s) {
    null -> R.string.off
    Strength.Soft -> R.string.strength_soft
    Strength.Medium -> R.string.strength_medium
    Strength.Strong -> R.string.strength_strong
}
