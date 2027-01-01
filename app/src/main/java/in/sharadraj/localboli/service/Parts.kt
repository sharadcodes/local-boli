package `in`.sharadraj.localboli.service

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import `in`.sharadraj.localboli.localized

/** What the keyboard's pages are made of, so that all of them look alike. */
class Parts(private val context: Context, val colours: KeyColours, private val face: Typeface) {
    private val density = context.resources.displayMetrics.density
    private val words = context.localized()
    fun dp(v: Number) = (v.toFloat() * density + 0.5f).toInt()
    fun say(id: Int, vararg args: Any): String = words.getString(id, *args)
    private val quiet = (colours.ink and 0xFFFFFF) or 0xB0000000.toInt()

    fun round(fill: Int, radius: Int = 10) = GradientDrawable().apply { setColor(fill); cornerRadius = dp(radius).toFloat() }

    fun text(text: String, size: Float, faint: Boolean = false) = TextView(context).apply {
        this.text = text
        textSize = size
        typeface = face
        setTextColor(if (faint) quiet else colours.ink)
        // the font leaves room for the signs of many scripts, which would push the letters up
        includeFontPadding = false
        maxLines = 3
        ellipsize = TextUtils.TruncateAt.END
    }

    fun button(label: String, strong: Boolean = false, act: () -> Unit) = text(label, 14f).apply {
        gravity = Gravity.CENTER
        maxLines = 2
        setPadding(dp(8), 0, dp(8), 0)
        background = round(if (strong) colours.accent else colours.plate)
        if (strong) setTextColor(colours.onAccent)
        pressable(act)
    }

    fun icon(id: Int, label: String, pad: Int = 10, act: () -> Unit) = ImageView(context).apply {
        setImageResource(id)
        setColorFilter(colours.ink)
        scaleType = ImageView.ScaleType.FIT_CENTER
        setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
        contentDescription = label
        pressable(act)
    }

    /** A square of the menu: a sign and what it is for. [on]: null when it is nothing to switch. */
    fun tile(sign: Any, label: String, on: Boolean? = null, act: () -> Unit) = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        val ink = if (on == true) colours.onAccent else colours.ink
        background = round(if (on == true) colours.accent else colours.plate, 12)
        setPadding(dp(2), dp(4), dp(2), dp(4))
        addView(if (sign is Int) ImageView(context).apply { setImageResource(sign); setColorFilter(ink); scaleType = ImageView.ScaleType.FIT_CENTER } else text(sign as String, 15f).apply { setTextColor(ink); gravity = Gravity.CENTER; maxLines = 1 }, LayoutParams(LayoutParams.MATCH_PARENT, dp(24)))
        addView(text(label, 11.5f).apply { setTextColor(ink); gravity = Gravity.CENTER; maxLines = 2 }, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = dp(3) })
        contentDescription = label
        pressable(act)
        if (on != null) tellState(this, on)
    }

    private fun tellState(v: View, on: Boolean) {
        v.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = android.widget.Switch::class.java.name
                info.isCheckable = true
                @Suppress("DEPRECATION")
                info.isChecked = on
            }
        }
    }

    private fun View.pressable(act: () -> Unit) {
        setOnClickListener { act() }
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Button::class.java.name
            }
        }
    }

    /** Side by side, equally wide. */
    fun row(parts: List<View>, slots: Int = parts.size) = LinearLayout(context).apply {
        for (i in 0 until slots) addView(parts.getOrNull(i) ?: View(context), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { if (i > 0) marginStart = dp(6) })
    }
}
