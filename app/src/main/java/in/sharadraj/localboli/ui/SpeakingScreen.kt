package `in`.sharadraj.localboli.ui

import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.Settings
import `in`.sharadraj.localboli.data.Way
import `in`.sharadraj.localboli.service.SwitchTile
import android.app.NotificationManager
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Build
import android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS
import android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION
import android.provider.Settings.EXTRA_APP_PACKAGE
import android.provider.Settings.canDrawOverlays
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Asks Android to add the tile. Before Android 13 only the user can, by editing the Quick Settings. */
fun Context.addTile() {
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
                    ToggleRow(tr(R.string.go_back), tr(R.string.go_back_text), s.keyboardGoesBack) { on -> set { it.copy(keyboardGoesBack = on) } }
                }
                ToggleRow(tr(R.string.live_words), tr(R.string.live_words_text), s.livePreview) { on -> set { it.copy(livePreview = on) } }
                ToggleRow(tr(R.string.vibrate), null, s.haptics) { on -> set { it.copy(haptics = on) } }
                if (s.way == Way.Button) Text(
                    tr(R.string.drag_hint),
                    Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (s.way == Way.Keyboard) {
            item { Section(tr(R.string.switch_section)) }
            item { SwitchCard(s, set) }
        }
        item { Section(tr(R.string.button_style)) }
        item { LookCard(s, set) }
    }
}

/** How to get to the speech keyboard from inside another app. */
@Composable
private fun SwitchCard(s: Settings, set: ((Settings) -> Settings) -> Unit) {
    val context = LocalContext.current
    fun mayNotify() = context.getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    var notify by remember { mutableStateOf(mayNotify()) }
    var float by remember { mutableStateOf(canDrawOverlays(context)) }
    // both permissions are given and taken away in Android's settings
    LaunchedEffect(Unit) { while (true) { notify = mayNotify(); float = canDrawOverlays(context); delay(700) } }
    Card {
        ToggleRow(tr(R.string.switch_notification), tr(R.string.switch_notification_text), s.switchNotification && notify) { on ->
            set { it.copy(switchNotification = on) }
            if (on && !notify) context.startActivity(Intent(ACTION_APP_NOTIFICATION_SETTINGS).putExtra(EXTRA_APP_PACKAGE, context.packageName))
        }
        ToggleRow(tr(R.string.switch_floating), tr(R.string.switch_floating_text), s.switchFloating && float) { on ->
            set { it.copy(switchFloating = on) }
            if (on && !float) context.startActivity(Intent(ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null)))
        }
        if (s.switchFloating && float) Text(
            tr(R.string.drag_hint),
            Modifier.padding(horizontal = 16.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LinkRow(tr(R.string.tile), tr(if (Build.VERSION.SDK_INT >= 33) R.string.tile_add else R.string.tile_by_hand)) { context.addTile() }
    }
}
