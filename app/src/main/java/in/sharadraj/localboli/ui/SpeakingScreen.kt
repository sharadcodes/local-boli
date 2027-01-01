package `in`.sharadraj.localboli.ui

import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.Way
import `in`.sharadraj.localboli.service.SwitchTile
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

/** Asks Android to add the tile. Before Android 13 only the user can, by editing the Quick Settings. */
private fun Context.addTile() {
    if (Build.VERSION.SDK_INT < 33) return
    getSystemService(StatusBarManager::class.java).requestAddTileService(
        ComponentName(this, SwitchTile::class.java), getString(R.string.choose_keyboard), Icon.createWithResource(this, R.drawable.ic_logo), mainExecutor,
    ) { }
}

/** The button or the keyboard: which one, how it behaves, and what it looks like. */
@Composable
fun SpeakingScreen(ways: () -> Unit, back: () -> Unit) {
    val (app, s) = rememberApp()
    val set = app.settings::update
    val context = LocalContext.current
    Page(tr(R.string.ways), back) {
        item {
            Card {
                LinkRow(tr(if (s.way == Way.Button) R.string.way_button else R.string.keyboard_name), tr(R.string.ways_change), ways)
                if (s.way == Way.Button) {
                    ToggleRow(tr(R.string.show_button), null, s.bubble) { on -> set { it.copy(bubble = on) } }
                    ToggleRow(tr(R.string.only_typing), tr(R.string.only_typing_text), s.bubbleOnlyWhenTyping) { on -> set { it.copy(bubbleOnlyWhenTyping = on) } }
                } else {
                    ToggleRow(tr(R.string.suggestions), tr(R.string.suggestions_text), s.suggestions) { on -> set { it.copy(suggestions = on) } }
                    ToggleRow(tr(R.string.number_row), null, s.numberRow) { on -> set { it.copy(numberRow = on) } }
                    LinkRow(tr(R.string.tile), tr(if (Build.VERSION.SDK_INT >= 33) R.string.tile_add else R.string.tile_by_hand)) { context.addTile() }
                }
                ToggleRow(tr(R.string.live_words), tr(R.string.live_words_text), s.livePreview) { on -> set { it.copy(livePreview = on) } }
                ToggleRow(tr(R.string.vibrate), null, s.haptics) { on -> set { it.copy(haptics = on) } }
                if (s.way == Way.Button) Text(
                    tr(R.string.drag_hint),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        item { Section(tr(R.string.button_style)) }
        item { LookCard(s, set) }
    }
}
