package `in`.sharadraj.localboli.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.ai.Prompts
import `in`.sharadraj.localboli.ai.Question
import `in`.sharadraj.localboli.ai.label
import `in`.sharadraj.localboli.app
import `in`.sharadraj.localboli.explain
import `in`.sharadraj.localboli.localized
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

/** The AI on the keyboard: choose what to do, watch it write, and only then take the text or leave it. */
@SuppressLint("ViewConstructor")
class KeyboardAi(context: Context, private val colours: KeyColours, private val face: Typeface, private val host: Host) : LinearLayout(context) {
    interface Host {
        fun written(): Written
        /** Puts [text] in the place of [old], or at the cursor when that is null. */
        fun take(text: String, old: Written?)
        /** Lets the user speak; the words come to [onHeard]. */
        fun listen(onHeard: (String) -> Unit)
        fun setUpAi()
        fun closeAi()
    }

    private val density = resources.displayMetrics.density
    private fun dp(v: Number) = (v.toFloat() * density + 0.5f).toInt()
    private val words = context.localized()
    private val ai = context.app.ai
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    /** The text it offers to change, while it does. */
    private var shown: Written? = null

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(9), 0, dp(9), dp(4))
        if (ai.ready) choose() else setUp()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        scope.cancel()
    }

    /** Something else is written or selected now. */
    fun textChanged() { if (shown != null && shown != host.written()) choose() }

    // --- the three things it can show ---

    private fun setUp() {
        removeAllViews()
        addView(write(words.getString(R.string.ai_setup_title), 17f).apply { gravity = Gravity.CENTER }, wide())
        addView(write(words.getString(R.string.ai_setup_text), 14f, quiet = true).apply { gravity = Gravity.CENTER; setPadding(dp(10), dp(6), dp(10), dp(14)) }, wide())
        addView(row(button(R.string.cancel) { host.closeAi() }, button(R.string.ai_setup, strong = true) { host.setUpAi() }), wide(44))
    }

    private fun choose() {
        removeAllViews()
        val old = host.written()
        shown = old
        val some = old.text.isNotBlank()
        val list = LinearLayout(context).apply { orientation = VERTICAL }

        val head = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(write(words.getString(if (old.selected.isBlank()) R.string.ai_change else R.string.ai_change_selected), 14f), LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        head.addView(write(ai.server?.let { words.getString(R.string.ai_goes_to, it) } ?: words.getString(R.string.ai_stays), 12f, quiet = true).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE }, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        list.addView(head, wide().apply { bottomMargin = dp(6) })

        if (some) {
            val chips = LinearLayout(context)
            fun chip(label: String, question: Question) = chips.addView(plate(label) { work(old) { again, show -> ai.ask(question, again, show) } }, LayoutParams(LayoutParams.WRAP_CONTENT, dp(40)).apply { marginEnd = dp(7) })
            chip(words.getString(R.string.ai_fix), Prompts.improve(old.text, Prompts.FIX))
            // cleaning up is for what was spoken
            for (s in context.app.settings.now.ai.styles) if (s.id != "clean") chip(s.label(context), Prompts.improve(old.text, s))
            list.addView(HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; addView(chips) }, wide())
        } else list.addView(write(words.getString(R.string.ai_empty), 13f, quiet = true), wide())

        list.addView(write(words.getString(R.string.ai_new), 14f), wide().apply { topMargin = dp(12) })
        list.addView(write(words.getString(R.string.ai_new_text), 12f, quiet = true), wide().apply { bottomMargin = dp(6) })
        val say = button(if (old.selected.isBlank()) R.string.ai_say else R.string.ai_say_change, strong = true) {
            host.listen { heard ->
                if (old.selected.isBlank()) work(null) { again, show -> ai.ask(Prompts.write(heard), again, show) } else work(old) { again, show -> ai.edit(old.selected, heard, again, show) }
            }
        }
        list.addView(if (some) row(button(R.string.ai_from_text) { work(old) { again, show -> ai.ask(Prompts.write(old.text), again, show) } }, say) else row(say), wide(44))

        // lying down, there is room for half of it
        addView(ScrollView(context).apply { isVerticalScrollBarEnabled = false; addView(list) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    /** Asks the AI with [call] and offers the answer in the place of [old]. */
    private fun work(old: Written?, again: Boolean = false, call: suspend (again: Boolean, show: (String) -> Unit) -> String) {
        shown = null
        job?.cancel()
        removeAllViews()
        val title = write(words.getString(R.string.ai_writing), 13f, quiet = true)
        val answer = write("", 16f).apply { maxLines = Int.MAX_VALUE; ellipsize = null }
        val scroll = ScrollView(context).apply { addView(answer) }
        addView(title, wide())
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(4); bottomMargin = dp(6) })
        val buttons = LinearLayout(context)
        addView(buttons, wide(44))
        fun offer(vararg b: View) { buttons.removeAllViews(); b.forEachIndexed { i, v -> buttons.addView(v, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { if (i > 0) marginStart = dp(7) }) } }
        offer(button(R.string.cancel) { job?.cancel(); choose() })
        job = scope.launch {
            try {
                val text = call(again) { soFar -> scope.launch { if (buttons.childCount == 1) { answer.text = soFar; scroll.fullScroll(View.FOCUS_DOWN) } } }
                title.text = words.getString(R.string.ai_done)
                answer.text = text
                offer(
                    button(R.string.cancel) { choose() },
                    button(R.string.ai_again) { work(old, true, call) },
                    button(if (old == null) R.string.ai_insert else R.string.ai_replace, strong = true) { host.closeAi(); host.take(text, old) },
                )
                scroll.post { scroll.scrollTo(0, 0) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                title.text = ""
                answer.text = e.explain(context)
                offer(button(R.string.cancel) { choose() }, button(R.string.ai_again, strong = true) { work(old, again, call) })
            }
        }
    }

    // --- parts ---

    private fun write(text: String, size: Float, quiet: Boolean = false) = TextView(context).apply {
        this.text = text
        textSize = size
        typeface = face
        setTextColor(if (quiet) (colours.ink and 0xFFFFFF) or 0xB0000000.toInt() else colours.ink)
        maxLines = 3
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun plate(label: String, strong: Boolean = false, act: () -> Unit) = write(label, 14f).apply {
        gravity = Gravity.CENTER
        maxLines = 2
        setPadding(dp(13), 0, dp(13), 0)
        background = GradientDrawable().apply { setColor(if (strong) colours.accent else colours.plate); cornerRadius = dp(10).toFloat() }
        if (strong) setTextColor(colours.onAccent)
        accessibilityDelegate = object : AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(v: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(v, info)
                info.className = android.widget.Button::class.java.name
            }
        }
        setOnClickListener { act() }
    }

    private fun button(label: Int, strong: Boolean = false, act: () -> Unit) = plate(words.getString(label), strong, act)
    private fun wide(height: Int = 0) = LayoutParams(LayoutParams.MATCH_PARENT, if (height == 0) LayoutParams.WRAP_CONTENT else dp(height))
    private fun row(vararg parts: View) = LinearLayout(context).apply { parts.forEachIndexed { i, v -> addView(v, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { if (i > 0) marginStart = dp(7) }) } }
}
