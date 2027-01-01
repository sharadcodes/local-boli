package `in`.sharadraj.localboli.ui

import androidx.compose.runtime.Composable
import `in`.sharadraj.localboli.BuildConfig
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.Appearance

/** What concerns the app itself, not the dictation. */
@Composable
fun SettingsScreen(back: () -> Unit) {
    val (app, s) = rememberApp()
    val set = app.settings::update
    Page(tr(R.string.app_settings), back) {
        item {
            Card {
                AppLanguage()
                Labelled(tr(R.string.appearance)) { Choice(Appearance.entries, s.appearance, { when (it) { Appearance.System -> R.string.like_phone; Appearance.Light -> R.string.light; Appearance.Dark -> R.string.dark } }) { a -> set { it.copy(appearance = a) } } }
            }
        }
        item { Section(tr(R.string.privacy)) }
        item { Card { ToggleRow(tr(R.string.keep_history), tr(R.string.keep_history_text), s.keepHistory) { on -> set { it.copy(keepHistory = on) } } } }
        if (BuildConfig.UPDATE_CHECK) {
            item { Section(tr(R.string.updates)) }
            item { UpdatesCard() }
        }
    }
}
