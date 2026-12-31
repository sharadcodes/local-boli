package `in`.sharadraj.localboli.ui

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import `in`.sharadraj.localboli.APP_LANGUAGES
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.appLanguage
import `in`.sharadraj.localboli.engine.likelyLanguages
import `in`.sharadraj.localboli.engine.megabytes
import `in`.sharadraj.localboli.engine.nativeLanguageName

/** The first screen: everything is chosen already, from the phone's own languages, and can be corrected in one tap. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WelcomeScreen(next: () -> Unit) {
    val (app, s) = rememberApp()
    var picking by rememberSaveable { mutableStateOf(false) }
    // Languages stay in place when they are switched off, so that a wrong tap is easy to undo.
    var offered by rememberSaveable { mutableStateOf(ArrayList(s.languages + likelyLanguages(app.catalog.languages, app.phoneLocales()).filter { it !in s.languages })) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 12.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Logo(Modifier.padding(top = 20.dp).size(96.dp))
            Text(tr(R.string.welcome), Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
            Text(tr(R.string.welcome_text), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Section(tr(R.string.i_speak))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (offered + s.languages.filter { it !in offered }).forEach { l ->
                    val on = l in s.languages
                    FilterChip(on, { app.settings.update { c -> val n = if (l in c.languages) c.languages - l else c.languages + l; if (n.isEmpty()) c else c.copy(languages = n) } }, { Text(nativeLanguageName(l)) })
                }
                TextButton({ picking = true }) { Text(tr(R.string.more)) }
            }
            Text(tr(if (s.languages.size == 1) R.string.one_language else R.string.many_languages), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Section(tr(R.string.app_language))
            AppLanguageChips()
        }
        // The download runs while the tour is on screen.
        val installed by app.models.installed.collectAsState()
        val missing = missingDownloads(app, s, installed)
        Button({ missing.forEach(app.models::download); next() }, Modifier.fillMaxWidth().padding(top = 12.dp)) {
            Text(if (missing.isEmpty()) tr(R.string.next) else tr(R.string.download_size, megabytes(missing.sumOf { it.size })))
        }
        if (missing.isNotEmpty()) TextButton(next, Modifier.fillMaxWidth()) { Text(tr(R.string.later)) }
    }
    if (picking) LanguagePicker(app, s) {
        offered = ArrayList((offered + app.settings.now.languages).distinct())
        picking = false
    }
}

@Composable
fun AppLanguage() = Labelled(tr(R.string.app_language)) { AppLanguageChips() }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AppLanguageChips() {
    val context = LocalContext.current
    var now by remember { mutableStateOf(context.appLanguage) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        APP_LANGUAGES.forEach { l ->
            FilterChip(now == l, {
                context.appLanguage = l
                now = l
                // Android 13 and later restart the screen by themselves.
                if (android.os.Build.VERSION.SDK_INT < 33) (context as? Activity)?.recreate()
            }, { Text(if (l.isEmpty()) tr(R.string.like_phone) else nativeLanguageName(l)) })
        }
    }
}
