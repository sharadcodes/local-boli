package `in`.sharadraj.localboli.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import `in`.sharadraj.localboli.BuildConfig
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.Updates
import java.text.NumberFormat

object Links {
    const val SPONSOR = "https://github.com/sponsors/sharadcodes"
    const val INSTAGRAM = "https://www.instagram.com/sharadcodes/"
    const val SITE = "https://sharadraj.in"
    const val SOURCE = "https://github.com/sharadcodes/local-boli"
}

fun Context.open(url: String) {
    runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

@Composable
fun AboutScreen(back: () -> Unit) {
    val context = LocalContext.current
    Page(tr(R.string.about), back) {
        item {
            Card {
                Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Logo(Modifier.size(112.dp))
                    Text("बोली", style = MaterialTheme.typography.displaySmall)
                    Text(tr(R.string.boli_sound), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        tr(R.string.boli_meaning),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
        }
        item { Section(tr(R.string.who_makes)) }
        item {
            Card {
                Text(
                    tr(R.string.sharad),
                    Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge,
                )
                LinkRow(tr(R.string.follow), "Instagram") { context.open(Links.INSTAGRAM) }
                LinkRow(tr(R.string.what_else), "sharadraj.in") { context.open(Links.SITE) }
            }
        }
        item { Section(tr(R.string.keep_free)) }
        item {
            Card(color = MaterialTheme.colorScheme.secondaryContainer) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(tr(R.string.keep_free_text), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    Button({ context.open(Links.SPONSOR) }) { Text(tr(R.string.support_github)) }
                }
            }
        }
        item { Card { LinkRow(tr(R.string.star), tr(R.string.star_text)) { context.open(Links.SOURCE) } } }
        if (BuildConfig.UPDATE_CHECK) {
            item { Section(tr(R.string.updates)) }
            item { UpdatesCard() }
        }
        item { Text("Local Boli ${BuildConfig.VERSION_NAME}", Modifier.padding(4.dp), style = MaterialTheme.typography.bodySmall, fontFamily = MonoFamily, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun UpdatesCard() {
    val (app, s) = rememberApp()
    val newer by app.updates.newer.collectAsState()
    val check by app.updates.check.collectAsState()
    Card {
        ToggleRow(tr(R.string.update_check), tr(R.string.update_check_text), s.updateCheck) { on -> app.settings.update { it.copy(updateCheck = on) } }
        val version = newer
        if (version != null && check != Updates.Check.Running) LinkRow(tr(R.string.update_title, version), tr(R.string.update_get)) { app.open(Updates.RELEASES) }
        else LinkRow(
            tr(R.string.check_now),
            when (check) {
                Updates.Check.Idle -> null
                Updates.Check.Running -> tr(R.string.checking)
                Updates.Check.UpToDate -> tr(R.string.up_to_date)
                Updates.Check.Failed -> tr(R.string.check_failed)
            },
        ) { app.updates.checkNow() }
    }
}

/** Who makes the app, on the home screen. Opens the whole story. */
@Composable
fun AuthorCard(about: () -> Unit) {
    val context = LocalContext.current
    Card {
        Row(
            Modifier.fillMaxWidth().clickable(onClick = about).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.size(52.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Text("श", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSecondaryContainer)
            }
            Column(Modifier.weight(1f)) {
                Text(tr(R.string.author), style = MaterialTheme.typography.titleLarge)
                Text(tr(R.string.author_text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        FlowRow(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({ context.open(Links.INSTAGRAM) }) { Text(tr(R.string.follow_me)) }
            TextButton({ context.open(Links.SITE) }) { Text("sharadraj.in") }
            TextButton({ context.open(Links.SPONSOR) }) { Text(tr(R.string.support)) }
        }
    }
}

/** Shown once, after the app has proved useful. Either answer puts it away for good. */
@Composable
fun ThanksCard(words: Int, minutesSaved: Int, answered: () -> Unit) {
    val context = LocalContext.current
    Card(color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr(R.string.thanks_title, NumberFormat.getIntegerInstance().format(words)), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(
                tr(R.string.thanks_text, minutesSaved),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ answered(); context.open(Links.SPONSOR) }) { Text(tr(R.string.support)) }
                TextButton(answered) { Text(tr(R.string.no_thanks)) }
            }
        }
    }
}
