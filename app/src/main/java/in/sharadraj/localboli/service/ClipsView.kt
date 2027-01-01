package `in`.sharadraj.localboli.service

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.ScrollView
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.app

/** What was copied lately, to be written with a tap. Asks first whether it should be kept at all. */
@SuppressLint("ViewConstructor")
class ClipsView(context: Context, private val parts: Parts, private val turnOn: () -> Unit, private val write: (String) -> Unit) : LinearLayout(context) {
    private val clips = context.app.clips
    private fun dp(v: Number) = parts.dp(v)

    init {
        orientation = VERTICAL
        setPadding(dp(6), 0, dp(6), dp(4))
        show()
    }

    private fun show() {
        removeAllViews()
        gravity = Gravity.CENTER
        if (!context.app.settings.now.keepClips) {
            addView(parts.text(parts.say(R.string.clips_ask), 15f).apply { gravity = Gravity.CENTER; maxLines = 5; setPadding(dp(14), 0, dp(14), dp(14)) })
            addView(parts.button(parts.say(R.string.clips_keep), strong = true) { turnOn(); show() }, LayoutParams(dp(200), dp(44)))
            return
        }
        val all = clips.all
        if (all.isEmpty()) return addView(parts.text(parts.say(R.string.clips_none), 14f, faint = true).apply { gravity = Gravity.CENTER; setPadding(dp(14), 0, dp(14), 0) })
        val list = LinearLayout(context).apply { orientation = VERTICAL }
        for (c in all) list.addView(LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = parts.round(parts.colours.plate)
            addView(parts.text(c.text.trim(), 15f).apply {
                maxLines = 2
                setPadding(dp(12), dp(8), dp(4), dp(8))
                gravity = Gravity.CENTER_VERTICAL
                minHeight = dp(44)
                setOnClickListener { write(c.text) }
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            addView(parts.icon(R.drawable.ic_pin, parts.say(if (c.pinned) R.string.clips_unpin else R.string.clips_pin), 11) { clips.pin(c); show() }.apply {
                // shown by more than a colour: a pinned one stands upright
                if (c.pinned) setColorFilter(parts.colours.accent) else { alpha = 0.55f; rotation = 45f }
            }, LayoutParams(dp(42), dp(42)))
            addView(parts.icon(R.drawable.ic_delete, parts.say(R.string.delete), 11) { clips.delete(c); show() }.apply { alpha = 0.7f }, LayoutParams(dp(42), dp(42)))
        }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
        if (all.any { !it.pinned }) list.addView(parts.button(parts.say(R.string.clips_clear)) { clips.clear(); show() }.apply { background = null }, LayoutParams(LayoutParams.MATCH_PARENT, dp(40)))
        addView(ScrollView(context).apply { addView(list) }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
    }
}
