package `in`.sharadraj.localboli.ui

import androidx.compose.runtime.remember
import `in`.sharadraj.localboli.data.Way
import `in`.sharadraj.localboli.data.BubbleFill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.scale
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.animation.Crossfade
import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.service.Look
import `in`.sharadraj.localboli.service.scriptSign
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** One moment of a guide picture. */
internal data class Frame(
    val field: String = "",
    val mode: Mode = Mode.Waiting,
    /** 0 is the left edge, 1 the right. */
    val x: Float = 1f,
    val style: String? = null,
    val pressed: Boolean = false,
    val target: Boolean = false,
    val note: String? = null,
    /** The keyboard listens, and shows that instead of its keys. */
    val panel: Boolean = false,
    val button: Boolean = true,
    /** The finger is on the microphone of the keyboard. */
    val switching: Boolean = false,
    /** The finger is on the AI button of the keyboard. */
    val asking: Boolean = false,
    /** The letters Hindi is written in, as their button shows them. */
    val script: String? = null,
    /** The finger is on that button. */
    val changing: Boolean = false,
)

internal enum class Mode { Waiting, Listening, Held, Working }

/** [picture] gets the time from 0 to 1, over and over. */
private class GuidePage(val title: Int, val text: Int, val picture: Picture)

internal typealias Picture = (time: Float, say: (Int) -> String) -> Frame

/** The first words of [text] while the time runs from [from] to [to]. */
private fun spoken(text: String, t: Float, from: Float, to: Float): String {
    val words = text.split(' ')
    return words.take((words.size * ((t - from) / (to - from)).coerceIn(0f, 1f)).roundToInt()).joinToString(" ")
}

internal val buttonPicture: Picture = { t, say ->
    val text = say(R.string.demo_way)
    when {
        t < 0.16f -> Frame(pressed = t > 0.1f)
        t < 0.66f -> Frame(mode = Mode.Listening, note = spoken(text, t, 0.2f, 0.55f), pressed = t > 0.61f)
        t < 0.74f -> Frame(mode = Mode.Working)
        else -> Frame(field = text)
    }
}

internal val keyboardPicture: Picture = { t, say ->
    val text = say(R.string.demo_way)
    val words = text.split(' ')
    // typed up to here, and spoken from here
    val (typed, rest) = words.take(words.size / 2).joinToString(" ") to words.drop(words.size / 2).joinToString(" ")
    when {
        t < 0.3f -> Frame(button = false, field = spoken(typed, t, 0.02f, 0.2f), switching = t > 0.24f)
        t < 0.68f -> Frame(button = false, field = typed, panel = true, mode = Mode.Listening, note = spoken(rest, t, 0.34f, 0.58f), pressed = t > 0.63f)
        t < 0.76f -> Frame(button = false, field = typed, panel = true, mode = Mode.Working)
        else -> Frame(button = false, field = text)
    }
}

/** The same moments for someone who uses the keyboard. */
private fun onKeyboard(picture: Picture): Picture = { t, say -> picture(t, say).let { it.copy(button = false, panel = it.mode != Mode.Waiting) } }

private fun pagesFor(way: Way, hindi: Boolean): List<GuidePage> {
    val pages = if (hindi) pages.flatMap { if (it.title == R.string.guide5) listOf(it, letters) else listOf(it) } else pages
    return if (way == Way.Button) pages else listOf(GuidePage(R.string.guide1_keyboard, R.string.guide1_keyboard_text, keyboardPicture)) +
        pages.filter { it.title != R.string.guide1 && it.title != R.string.guide3 }.map { GuidePage(it.title, it.text, onKeyboard(it.picture)) }.let { it.take(2) + asking + it.drop(2) }
}

/** For those who speak Hindi. */
private val letters = GuidePage(R.string.guide8, R.string.guide8_text) { t, _ ->
    val own = "कल की meeting में मिलते हैं"
    val latin = "Kal ki meeting mein milte hain"
    when {
        t < 0.08f -> Frame()
        t < 0.38f -> Frame(mode = Mode.Listening, script = scriptSign(false), note = spoken(own, t, 0.1f, 0.26f), changing = t > 0.31f)
        t < 0.66f -> Frame(mode = Mode.Listening, script = scriptSign(true), note = latin, pressed = t > 0.6f)
        t < 0.72f -> Frame(mode = Mode.Working)
        else -> Frame(field = latin)
    }
}

private val asking = GuidePage(R.string.guide7, R.string.guide7_text) { t, say ->
    val wish = say(R.string.demo_wish)
    when {
        t < 0.38f -> Frame(button = false, field = spoken(wish, t, 0.02f, 0.24f), asking = t > 0.3f)
        t < 0.52f -> Frame(button = false, field = wish, panel = true, mode = Mode.Working)
        else -> Frame(button = false, field = say(R.string.demo_wish_done))
    }
}

private val pages = listOf(
    GuidePage(R.string.guide1, R.string.guide1_text, buttonPicture),
    GuidePage(R.string.guide2, R.string.guide2_text) { t, say ->
        val text = say(R.string.demo_yes)
        when {
            t < 0.15f -> Frame()
            t < 0.6f -> Frame(mode = Mode.Held, pressed = true, note = spoken(text, t, 0.22f, 0.5f))
            t < 0.68f -> Frame(mode = Mode.Working)
            else -> Frame(field = text)
        }
    },
    GuidePage(R.string.guide3, R.string.guide3_text) { t, _ ->
        val go = ((t - 0.15f) / 0.25f).coerceIn(0f, 1f)
        val back = ((t - 0.6f) / 0.25f).coerceIn(0f, 1f)
        val x = 1f - go * go * (3 - 2 * go) + back * back * (3 - 2 * back)
        val moving = (go > 0f && go < 1f) || (back > 0f && back < 1f)
        Frame(x = x, pressed = moving, target = moving)
    },
    GuidePage(R.string.guide4, R.string.guide4_text) { t, say ->
        val style = say(R.string.style_formal)
        val rough = say(R.string.demo_rough)
        when {
            t < 0.1f -> Frame()
            t < 0.52f -> Frame(mode = Mode.Listening, style = style, note = spoken(rough, t, 0.12f, 0.45f))
            t < 0.64f -> Frame(mode = Mode.Working, style = style, note = rough)
            else -> Frame(field = say(R.string.demo_polished))
        }
    },
    GuidePage(R.string.guide5, R.string.guide5_text) { t, _ ->
        val lines = listOf("मैं रास्ते में हूँ।", "I'm on my way.", "Estoy en camino.")
        val i = (t * 3).toInt().coerceAtMost(2)
        val u = t * 3 - i
        if (u < 0.5f) Frame(mode = Mode.Listening, note = spoken(lines[i], u, 0.05f, 0.4f)) else Frame(field = lines[i])
    },
    GuidePage(R.string.guide6, R.string.guide6_text) { t, say ->
        when {
            t < 0.12f -> Frame()
            t < 0.42f -> Frame(mode = Mode.Listening, note = spoken(say(R.string.demo_address), t, 0.16f, 0.34f))
            t < 0.5f -> Frame(mode = Mode.Working)
            else -> Frame(field = say(R.string.demo_address_full))
        }
    },
)

/** A tour of pictures that are drawn live, with the button exactly as the user has set it up. */
@Composable
fun GuideScreen(done: () -> Unit) {
    val s = rememberApp().second
    val hindi = "hi" in s.languages
    val pages = remember(s.way, hindi) { pagesFor(s.way, hindi) }
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == pages.lastIndex
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Logo(Modifier.size(34.dp))
            Spacer(Modifier.weight(1f))
            TextButton(done) { Text(if (last) tr(R.string.close) else tr(R.string.skip)) }
        }
        HorizontalPager(pager, Modifier.weight(1f)) { i ->
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Phone(pages[i].picture, pager.currentPage == i)
                Text(tr(pages[i].title), Modifier.padding(top = 24.dp).semantics { heading() }, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                Text(tr(pages[i].text), Modifier.padding(top = 10.dp, bottom = 12.dp), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Bars(pages.size, pager.currentPage)
            Spacer(Modifier.weight(1f))
            Button({ if (last) done() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) { Text(if (last) tr(R.string.start_speaking) else tr(R.string.next)) }
        }
    }
}

/** Page marks as sound bars: the current one is the loudest. */
@Composable
private fun Bars(count: Int, current: Int) {
    val label = tr(R.string.page_of, current + 1, count)
    Row(Modifier.height(28.dp).semantics { contentDescription = label }, horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
        repeat(count) { i ->
            val height = when (abs(i - current)) { 0 -> 26; 1 -> 15; else -> 8 }
            Box(Modifier.size(6.dp, height.dp).background(if (i == current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.outlineVariant, CircleShape))
        }
    }
}

/** A phone that acts out [picture]. It is laid out at its full size and then drawn at [scale]. */
@Composable
internal fun Phone(picture: Picture, running: Boolean, scale: Float = 1f) {
    // Someone who has turned animations off gets the moment that explains the most.
    val t = if (running && ValueAnimator.areAnimatorsEnabled()) {
        val time by rememberInfiniteTransition(label = "guide").animateFloat(0f, 1f, infiniteRepeatable(tween(7000, easing = LinearEasing)), label = "time")
        time
    } else 0.45f
    val context = LocalContext.current
    val f = picture(t, context::getString)
    val c = MaterialTheme.colorScheme
    val body = RoundedCornerShape(30.dp)
    Box(Modifier.size(250.dp * scale, 340.dp * scale).requiredSize(250.dp, 340.dp).scale(scale).clip(body).background(c.surfaceContainer).border(3.dp, c.onSurface, body).clearAndSetSemantics { }) {
        Column(Modifier.fillMaxSize().padding(14.dp)) {
            Line(110, 26, c.surfaceContainerHighest)
            Spacer(Modifier.height(8.dp))
            Line(150, 38, c.surfaceContainerHighest)
            Spacer(Modifier.weight(1f))
            Box(Modifier.fillMaxWidth().heightIn(min = 44.dp).border(1.5.dp, c.outline, RoundedCornerShape(16.dp)).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(f.field.ifEmpty { tr(R.string.demo_message) }, color = if (f.field.isEmpty()) c.outline else c.onSurface, fontSize = 14.sp, lineHeight = 19.sp)
            }
            Spacer(Modifier.height(10.dp))
            Crossfade(f.panel, label = "keyboard") { if (it) Panel(f, t) else Keyboard(!f.button, f.switching, f.asking) }
        }
        if (f.target) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp).size(58.dp).background(Color(0xE614171C), CircleShape), contentAlignment = Alignment.Center) {
            Text(tr(R.string.hide_10), color = Color.White, fontSize = 10.sp, lineHeight = 12.sp, textAlign = TextAlign.Center)
        }
        if (f.button) Button(f, t, Modifier.align(BiasAlignment(f.x * 2 - 1, 1f)).padding(bottom = 184.dp))
    }
}

@Composable
private fun Line(width: Int, height: Int, color: Color) = Box(Modifier.size(width.dp, height.dp).background(color, RoundedCornerShape(12.dp)))

@Composable
private fun Keyboard(ours: Boolean, pressed: Boolean, asking: Boolean) {
    val key = MaterialTheme.colorScheme.surfaceContainerHighest
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (ours) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_ai), null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface)
            if (asking) Finger()
        }; Spacer(Modifier.weight(1f)); Box(contentAlignment = Alignment.Center) {
            val s = rememberApp().second
            val (fill, sign) = Look.of(s, LocalContext.current).strong(s.bubbleFill == BubbleFill.Colour)
            Box(Modifier.size(36.dp, 24.dp).background(Color(fill), CircleShape), contentAlignment = Alignment.Center) { Icon(painterResource(R.drawable.ic_mic), null, Modifier.size(15.dp), tint = Color(sign)) }
            if (pressed) Finger()
        } }
        for (n in listOf(10, 9, 7)) Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { repeat(n) { Box(Modifier.size(17.dp, 21.dp).background(key, RoundedCornerShape(5.dp))) } }
        Box(Modifier.size(110.dp, 19.dp).background(key, RoundedCornerShape(6.dp)))
    }
}

@Composable
private fun Finger() = Box(Modifier.offset(6.dp, 8.dp).requiredSize(30.dp).background(Color(0x66808080), CircleShape).border(1.5.dp, Color.White, CircleShape))

/** The keyboard while it listens, as tall as with its keys so that nothing jumps. */
@Composable
private fun Panel(f: Frame, t: Float) {
    val s = rememberApp().second
    val look = Look.of(s, LocalContext.current)
    val (fill, sign) = look.strong(s.bubbleFill == BubbleFill.Colour).let { Color(it.first) to Color(it.second) }
    val ink = MaterialTheme.colorScheme.onSurface
    Column(Modifier.fillMaxWidth().height(126.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(16.dp)), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
            Text(f.note.orEmpty(), color = ink, fontSize = 12.sp, lineHeight = 15.sp, maxLines = 2, textAlign = TextAlign.Center)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(f.style.orEmpty(), Modifier.weight(1f), color = ink, fontSize = 12.sp, maxLines = 1, textAlign = TextAlign.Center)
            Box(Modifier.size(56.dp).background(fill, RoundedCornerShape((s.bubbleShape.corner * 100).roundToInt())), contentAlignment = Alignment.Center) {
                if (f.mode == Mode.Working) Working(sign, t)
                else Icon(painterResource(if (f.mode == Mode.Listening) R.drawable.ic_check else look.icon), null, Modifier.size(if (f.mode == Mode.Listening) 24.dp else (56 * (1 - 2 * look.inset)).dp), tint = sign)
                if (f.pressed) Finger()
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { if (f.mode == Mode.Listening || f.mode == Mode.Held) Sound(ink, t) }
        }
        if (f.script != null) Letters(f, ink, Modifier.align(Alignment.Start).padding(start = 14.dp))
    }
}

@Composable
private fun Letters(f: Frame, color: Color, modifier: Modifier) = Box(modifier.size(30.dp, 20.dp).background(color.copy(alpha = 0.2f), CircleShape), contentAlignment = Alignment.Center) {
    Text(f.script.orEmpty(), color = color, fontSize = 11.sp, lineHeight = 13.sp)
    if (f.changing) Finger()
}

@Composable
private fun Sound(color: Color, t: Float, modifier: Modifier = Modifier) = Canvas(modifier.size(42.dp, 26.dp)) {
    repeat(7) { i ->
        val h = size.height / 2 * (0.2f + 0.75f * abs(sin(t * 60 + i * 1.7f) * sin(t * 23 + i)))
        val x = size.width * (i + 0.5f) / 7
        drawLine(color, Offset(x, size.height / 2 - h), Offset(x, size.height / 2 + h), 3.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
private fun Working(color: Color, t: Float) = Canvas(Modifier.size(20.dp)) { drawArc(color, t * 5000 % 360, 100f, false, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)) }

@Composable
private fun Button(f: Frame, t: Float, modifier: Modifier) {
    val s = rememberApp().second
    val look = Look.of(s, LocalContext.current)
    val shape = RoundedCornerShape((s.bubbleShape.corner * 100).roundToInt())
    val content = Color(look.content)
    Column(modifier.padding(6.dp), horizontalAlignment = Alignment.End) {
        if (!f.note.isNullOrEmpty()) Text(
            f.note, Modifier.padding(bottom = 6.dp).background(Color(look.captionBackground), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp),
            color = Color(look.captionText), fontSize = 13.sp, lineHeight = 17.sp,
        )
        Row(Modifier.background(Color(look.background), RoundedCornerShape((44 * s.bubbleShape.corner).dp)), verticalAlignment = Alignment.CenterVertically) {
            if (f.mode == Mode.Listening) Icon(painterResource(R.drawable.ic_close), null, Modifier.padding(start = 12.dp).size(16.dp), tint = content)
            if (f.mode == Mode.Listening || f.mode == Mode.Held) Sound(content, t, Modifier.padding(horizontal = 10.dp))
            if (f.script != null) Letters(f, content, Modifier.padding(end = 8.dp))
            if (f.style != null) Text(f.style, Modifier.padding(start = if (f.mode == Mode.Listening) 0.dp else 12.dp, end = 6.dp), color = content, fontSize = 12.sp)
            val on = f.mode == Mode.Listening || f.mode == Mode.Held
            Box(Modifier.size(44.dp).background(if (on) Color(look.button) else Color.Transparent, shape), contentAlignment = Alignment.Center) {
                if (f.mode == Mode.Working) Working(content, t)
                else Icon(painterResource(if (f.mode == Mode.Listening) R.drawable.ic_check else look.icon), null, Modifier.size(if (f.mode == Mode.Listening) 20.dp else (44 * (1 - 2 * look.inset)).dp), tint = if (on) Color(look.onButton) else content)
                // the finger
                if (f.pressed) Finger()
            }
        }
        if (f.mode == Mode.Waiting) Spacer(Modifier.width(1.dp))
    }
}
