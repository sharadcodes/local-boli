package `in`.sharadraj.localboli.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.BUBBLE_OPACITIES
import `in`.sharadraj.localboli.data.BUBBLE_SIZES
import `in`.sharadraj.localboli.data.BubbleFill
import `in`.sharadraj.localboli.data.BubbleIcon
import `in`.sharadraj.localboli.data.BubbleShape
import `in`.sharadraj.localboli.data.MARIGOLD
import `in`.sharadraj.localboli.data.PHONE_COLOUR
import `in`.sharadraj.localboli.data.Settings
import `in`.sharadraj.localboli.data.KEYBOARD_HEIGHTS
import `in`.sharadraj.localboli.data.KeyTheme
import `in`.sharadraj.localboli.service.KeyColours
import `in`.sharadraj.localboli.service.Look
import `in`.sharadraj.localboli.service.label
import kotlin.math.roundToInt

private val colours = buildList {
    add(MARIGOLD to "Marigold")
    add(0xFFFF6B57.toInt() to "Coral")
    add(0xFFFF6FA8.toInt() to "Rose")
    add(0xFFA68BFF.toInt() to "Violet")
    add(0xFF5AA5FF.toInt() to "Blue")
    add(0xFF22C7B8.toInt() to "Teal")
    add(0xFF5BCB72.toInt() to "Green")
    add(0xFFF4F5F7.toInt() to "White")
    if (Build.VERSION.SDK_INT >= 31) add(PHONE_COLOUR to "Match my phone")
}

/** Everything about how the floating button looks, with a preview at its real size. */
@Composable
fun LookCard(s: Settings, set: ((Settings) -> Settings) -> Unit) = Card {
    val size = tr(R.string.size)
    val solid = tr(R.string.solidness)
    Box(Modifier.fillMaxWidth().height((BUBBLE_SIZES.last + 16).dp), contentAlignment = Alignment.Center) { Preview(s) }
    Labelled(tr(R.string.size), "${s.bubbleSize}") {
        Slider(
            s.bubbleSize.toFloat(), { v -> set { it.copy(bubbleSize = v.roundToInt()) } }, Modifier.semantics { contentDescription = size },
            valueRange = BUBBLE_SIZES.first.toFloat()..BUBBLE_SIZES.last.toFloat(),
        )
    }
    Labelled(tr(R.string.solidness), "${(s.bubbleOpacity * 100).roundToInt()}%") {
        Slider(s.bubbleOpacity, { v -> set { it.copy(bubbleOpacity = v) } }, Modifier.semantics { contentDescription = solid }, valueRange = BUBBLE_OPACITIES)
    }
    Labelled(tr(R.string.colour)) { Swatches(s) { c -> set { it.copy(bubbleColour = c) } } }
    Labelled(tr(R.string.background)) { Choice(BubbleFill.entries, s.bubbleFill, { when (it) { BubbleFill.Dark -> R.string.dark; BubbleFill.Light -> R.string.light; BubbleFill.Colour -> R.string.colour } }) { f -> set { it.copy(bubbleFill = f) } } }
    Labelled(tr(R.string.shape)) { Choice(BubbleShape.entries, s.bubbleShape, { when (it) { BubbleShape.Circle -> R.string.circle; BubbleShape.Soft -> R.string.soft; BubbleShape.Square -> R.string.square } }) { b -> set { it.copy(bubbleShape = b) } } }
    Labelled(tr(R.string.icon)) { Choice(BubbleIcon.entries, s.bubbleIcon, { when (it) { BubbleIcon.Logo -> R.string.logo; BubbleIcon.Mic -> R.string.mic; BubbleIcon.Wave -> R.string.wave } }) { i -> set { it.copy(bubbleIcon = i) } } }
    TextButton({
        val d = Settings()
        set {
            it.copy(
                bubbleSize = d.bubbleSize, bubbleOpacity = d.bubbleOpacity, bubbleColour = d.bubbleColour, bubbleFill = d.bubbleFill,
                bubbleShape = d.bubbleShape, bubbleIcon = d.bubbleIcon,
            )
        }
    }, Modifier.padding(horizontal = 4.dp)) { Text(tr(R.string.reset_look)) }
}

/** The keyboard's theme and height. The same can be changed on the keyboard itself. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyboardLookCard(s: Settings, set: ((Settings) -> Settings) -> Unit) = Card {
    val context = LocalContext.current
    val height = tr(R.string.height)
    Labelled(tr(R.string.theme)) {
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            KeyColours.themes.forEach { t ->
                val chosen = s.keyboardTheme == t
                Column(
                    Modifier.selectable(chosen, role = Role.RadioButton) { set { it.copy(keyboardTheme = t) } },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    TinyKeyboard(KeyColours.of(s, context, t), chosen)
                    Text(tr(t.label()), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
    // the other themes bring a colour of their own
    if (s.keyboardTheme == KeyTheme.Boli || s.keyboardTheme == KeyTheme.Black) Labelled(tr(R.string.colour)) { Swatches(s) { c -> set { it.copy(bubbleColour = c) } } }
    Labelled(height, "${s.keyboardHeight}%") {
        Slider(
            s.keyboardHeight.toFloat(), { v -> set { it.copy(keyboardHeight = (v / 5).roundToInt() * 5) } }, Modifier.semantics { contentDescription = height },
            valueRange = KEYBOARD_HEIGHTS.first.toFloat()..KEYBOARD_HEIGHTS.last.toFloat(),
        )
    }
}

@Composable
private fun TinyKeyboard(c: KeyColours, chosen: Boolean) {
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier.border(if (chosen) 2.dp else 1.dp, if (chosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, shape)
            .background(Color(c.ground), shape).padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        @Composable fun key(width: Int, colour: Int) = Box(Modifier.size(width.dp, 12.dp).background(Color(colour), RoundedCornerShape(3.dp)))
        repeat(2) { Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(5) { key(10, c.plate) } } }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { key(10, c.side); key(38, c.plate); key(10, c.accent) }
    }
}

@Composable
private fun Preview(s: Settings) {
    val look = Look.of(s, LocalContext.current)
    val shape = RoundedCornerShape((s.bubbleShape.corner * 100).roundToInt())
    Box(
        Modifier.alpha(s.bubbleOpacity).size(s.bubbleSize.dp).background(Color(look.background), shape).border(1.dp, Color(look.content).copy(alpha = 0.2f), shape),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(look.icon), tr(R.string.preview), Modifier.size((s.bubbleSize * (1 - 2 * look.inset)).dp), tint = Color(look.content)) }
}

@Composable
fun Labelled(title: String, value: String = "", content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        content()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Choice(all: List<T>, chosen: T, label: (T) -> Int, choose: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { all.forEach { FilterChip(it == chosen, { choose(it) }, { Text(tr(label(it))) }) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Swatches(s: Settings, choose: (Int) -> Unit) {
    val context = LocalContext.current
    FlowRow(Modifier.padding(top = 4.dp)) {
        colours.forEach { (c, name) ->
            val chosen = s.bubbleColour == c
            val shown = Color(Look.of(s.copy(bubbleColour = c, bubbleFill = BubbleFill.Dark), context).content)
            Box(Modifier.size(48.dp).selectable(chosen, role = Role.RadioButton) { choose(c) }.semantics { contentDescription = name }, contentAlignment = Alignment.Center) {
                if (chosen) Box(Modifier.size(42.dp).border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape))
                Box(Modifier.size(32.dp).background(shown, CircleShape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape), contentAlignment = Alignment.Center) {
                    if (c == PHONE_COLOUR) Text("A", color = Color(0xFF14171C), style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
