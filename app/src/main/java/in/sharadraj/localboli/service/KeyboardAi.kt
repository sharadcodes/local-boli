package `in`.sharadraj.localboli.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.ai.Prompts
import `in`.sharadraj.localboli.ai.Question
import `in`.sharadraj.localboli.ai.label
import `in`.sharadraj.localboli.app
import `in`.sharadraj.localboli.explain
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** What the user has written: the [selected] part, or else everything around the cursor. */
data class Written(val before: String, val after: String, val selected: String) {
    val text get() = selected.ifBlank { before + after }
}

/**
 * The AI on the keyboard. With a text in the field, it asks what to do with that; without one, what to write. Either way
 * the answer is shown first, and only then taken or left.
 */
@SuppressLint("ViewConstructor")
class KeyboardAi(context: Context, private val parts: Parts, private val host: Host) : LinearLayout(context) {
    interface Host {
        fun written(): Written
        /** Puts [text] in the place of [old], or at the cursor when that is null. */
        fun take(text: String, old: Written?)
        /** Lets the user speak; the words come to [onHeard]. */
        fun listen(onHeard: (String) -> Unit)
        fun setUpAi()
    }

    /** What the keyboard around this page does for it. */
    interface Frame {
        fun title(title: String, info: String, back: () -> Unit)
        /** Lets the user type or say something on the keyboard itself, and then goes on with a new page. */
        fun ask(title: String, hint: String, act: String, start: String, done: (KeyboardAi, String) -> Unit)
        fun close()
    }

    lateinit var frame: Frame
    private fun dp(v: Number) = parts.dp(v)
    private val ai = context.app.ai
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    /** The text it offers to change, while it does. */
    private var shown: Written? = null
    private val place get() = ai.server?.let { parts.say(R.string.ai_goes_to, it) } ?: parts.say(R.string.ai_stays)

    init {
        orientation = VERTICAL
        setPadding(dp(8), 0, dp(8), dp(5))
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        scope.cancel()
    }

    /** Something else is written or selected now. */
    fun textChanged() { if (shown != null && shown != host.written()) begin() }

    fun begin(): Unit = if (!ai.ready) setUp() else if (host.written().text.isBlank()) askForNew() else choose()

    // --- what it can show ---

    private fun setUp() {
        clear()
        frame.title(parts.say(R.string.ai_rewriting), "", frame::close)
        gravity = Gravity.CENTER
        addView(parts.text(parts.say(R.string.ai_setup_title), 17f).apply { gravity = Gravity.CENTER })
        addView(parts.text(parts.say(R.string.ai_setup_text), 14f, faint = true).apply { gravity = Gravity.CENTER; maxLines = 5; setPadding(dp(10), dp(6), dp(10), dp(14)) })
        addView(parts.button(parts.say(R.string.ai_setup), strong = true, host::setUpAi), LayoutParams(dp(200), dp(44)))
    }

    private fun askForNew(start: String = ""): Unit =
        frame.ask(parts.say(R.string.ai_ask_new), parts.say(R.string.ai_ask_new_hint), parts.say(R.string.ai_write), start) { page, wish ->
            page.work(null, { page.askForNew(wish) }) { again, show -> ai.ask(Prompts.write(wish), again, show) }
        }

    private fun askForChange(old: Written, start: String = ""): Unit =
        frame.ask(parts.say(R.string.ai_ask_change), parts.say(R.string.ai_ask_change_hint), parts.say(R.string.ai_do_change), start) { page, wish ->
            page.work(old, { page.askForChange(old, wish) }) { again, show -> ai.edit(old.text, wish, again, show) }
        }

    private fun choose() {
        clear()
        val old = host.written()
        shown = old
        frame.title(parts.say(R.string.ai_ask_what), place, frame::close)
        val flat = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (!flat) addView(quote(old.text, if (old.selected.isBlank()) R.string.ai_your_text else R.string.ai_selected), wide().apply { bottomMargin = dp(6) })

        fun tile(label: String, question: () -> Question) = parts.button(label) { work(old, ::choose) { again, show -> ai.ask(question(), again, show) } }.apply { textSize = 13f }
        val tiles = listOf(tile(parts.say(R.string.ai_fix)) { Prompts.improve(old.text, Prompts.FIX) }) +
            // cleaning up is for what was spoken
            context.app.settings.now.ai.styles.filter { it.id != "clean" }.map { s -> tile(s.label(context)) { Prompts.improve(old.text, s) } }
        val columns = if (flat) 5 else 3
        val grid = LinearLayout(context).apply { orientation = VERTICAL }
        tiles.chunked(columns).forEach { grid.addView(parts.row(it, columns), wide(42).apply { bottomMargin = dp(6) }) }
        addView(ScrollView(context).apply { addView(grid) }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(parts.row(listOf(
            parts.button(parts.say(R.string.ai_new)) { askForNew() },
            parts.button(parts.say(R.string.ai_else), strong = true) { askForChange(old) },
        )), wide(42))
    }

    /** Asks the AI with [call] and offers the answer in the place of [old]. */
    private fun work(old: Written?, back: () -> Unit, again: Boolean = false, call: suspend (again: Boolean, show: (String) -> Unit) -> String) {
        clear()
        fun leave() { job?.cancel(); back() }
        frame.title(parts.say(R.string.ai_writing), place, ::leave)
        // what it was stays in sight, so that the two can be compared
        if (old != null) addView(quote(old.text, R.string.ai_before), wide().apply { bottomMargin = dp(6) })
        val answer = parts.text("", 16f).apply { maxLines = Int.MAX_VALUE; ellipsize = null }
        val scroll = ScrollView(context).apply { addView(answer); setPadding(dp(4), 0, dp(4), 0) }
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        val buttons = LinearLayout(context)
        addView(buttons, wide(44).apply { topMargin = dp(6) })
        var done = false
        fun offer(vararg b: View) { buttons.removeAllViews(); buttons.addView(parts.row(b.toList()), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)) }
        offer(parts.button(parts.say(R.string.cancel), act = ::leave))
        job = scope.launch {
            try {
                val text = call(again) { soFar -> scope.launch { if (!done) { answer.text = soFar; scroll.fullScroll(View.FOCUS_DOWN) } } }
                done = true
                answer.text = text
                frame.title(parts.say(R.string.ai_done), "", ::leave)
                offer(
                    parts.button(parts.say(R.string.ai_again)) { work(old, back, true, call) },
                    parts.button(parts.say(if (old == null) R.string.ai_insert else R.string.ai_replace), strong = true) { frame.close(); host.take(text, old) },
                )
                scroll.post { scroll.scrollTo(0, 0) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                done = true
                frame.title(parts.say(R.string.ai_failed), "", ::leave)
                answer.text = e.explain(context)
                offer(parts.button(parts.say(R.string.ai_again), strong = true) { work(old, back, again, call) })
            }
        }
    }

    // --- parts ---

    private fun clear() {
        job?.cancel()
        shown = null
        gravity = Gravity.NO_GRAVITY
        removeAllViews()
    }

    private fun quote(text: String, label: Int) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        background = parts.round(parts.colours.side)
        setPadding(dp(12), dp(6), dp(12), dp(6))
        addView(parts.text(parts.say(label), 12f, faint = true).apply { maxLines = 1 }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) })
        addView(parts.text(text.trim().replace(Regex("\\s+"), " "), 14f).apply { maxLines = 2 }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
    }

    private fun wide(height: Int = 0) = LayoutParams(LayoutParams.MATCH_PARENT, if (height == 0) LayoutParams.WRAP_CONTENT else dp(height))
}
