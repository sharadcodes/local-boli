package `in`.sharadraj.localboli.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.Way
import `in`.sharadraj.localboli.service.BoliService

/**
 * Two phones side by side act out the two ways to dictate. Only the chosen one moves, so there is one thing to watch,
 * and what speaks for and against it is written below. [first]: part of the first start, before the tour.
 */
@Composable
fun WaysScreen(first: Boolean, cancel: () -> Unit, done: () -> Unit) {
    val (app, s) = rememberApp()
    var way by rememberSaveable { mutableStateOf(s.way) }
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(tr(R.string.ways_title), Modifier.padding(top = 20.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium)
            Text(tr(R.string.ways_text), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth().padding(top = 10.dp).height(IntrinsicSize.Max).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WayCard(buttonPicture, tr(R.string.way_button), tr(R.string.way_button_tag), way == Way.Button, Modifier.weight(1f)) { way = Way.Button }
                WayCard(keyboardPicture, tr(R.string.way_keyboard), tr(R.string.way_keyboard_tag), way == Way.Keyboard, Modifier.weight(1f)) { way = Way.Keyboard }
            }
            AnimatedContent(way, Modifier.padding(top = 8.dp, bottom = 12.dp), transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "reasons") {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (it == Way.Button) {
                        Reason(R.drawable.ic_check, tr(R.string.button_good2))
                        Reason(R.drawable.ic_check, tr(R.string.button_good1))
                        Reason(R.drawable.ic_note, tr(R.string.button_but), good = false)
                    } else {
                        Reason(R.drawable.ic_check, tr(R.string.keyboard_good1))
                        Reason(R.drawable.ic_check, tr(R.string.keyboard_good2))
                        Reason(R.drawable.ic_note, tr(R.string.keyboard_but), good = false)
                    }
                }
            }
        }
        Button({
            app.settings.update { it.copy(way = way) }
            // Who chooses the keyboard does not want the accessibility service, so it does not stay on unnoticed.
            if (way == Way.Keyboard) BoliService.turnOff()
            done()
        }, Modifier.fillMaxWidth().padding(top = 12.dp)) { Text(tr(if (way == Way.Button) R.string.way_use_button else R.string.way_use_keyboard)) }
        if (!first) TextButton(cancel, Modifier.fillMaxWidth()) { Text(tr(R.string.cancel)) }
    }
}

@Composable
private fun WayCard(picture: Picture, name: String, tag: String, chosen: Boolean, modifier: Modifier, choose: () -> Unit) {
    val c = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(26.dp)
    val fill by animateColorAsState(if (chosen) c.secondaryContainer else c.surfaceContainer, label = "fill")
    val edge by animateColorAsState(if (chosen) c.primaryContainer else c.outlineVariant, label = "edge")
    val strength by animateFloatAsState(if (chosen) 1f else 0.6f, label = "strength")
    Box(modifier.fillMaxHeight().clip(shape).background(fill).border(if (chosen) 3.dp else 1.dp, edge, shape).selectable(chosen, role = Role.RadioButton, onClick = choose)) {
        Column(Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, top = 38.dp, bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.alpha(strength)) { Phone(picture, chosen, 0.54f) }
            Text(name, Modifier.padding(top = 14.dp), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center, color = if (chosen) c.onSecondaryContainer else c.onSurface)
            Text(tag, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = if (chosen) c.onSecondaryContainer else c.onSurfaceVariant)
        }
        if (chosen) Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(24.dp).background(c.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_check), null, Modifier.size(14.dp), tint = c.onPrimaryContainer)
        }
    }
}

@Composable
private fun Reason(icon: Int, text: String, good: Boolean = true) {
    val c = MaterialTheme.colorScheme
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(24.dp).background(if (good) c.primaryContainer else c.surfaceContainerHighest, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(14.dp), tint = if (good) c.onPrimaryContainer else c.onSurface)
        }
        Text(text, Modifier.weight(1f).padding(top = 1.dp), style = MaterialTheme.typography.bodyLarge, color = if (good) c.onSurface else c.onSurfaceVariant)
    }
}
