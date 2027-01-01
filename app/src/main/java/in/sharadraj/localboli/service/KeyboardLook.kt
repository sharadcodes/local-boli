package `in`.sharadraj.localboli.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.KEYBOARD_HEIGHTS
import `in`.sharadraj.localboli.data.KeyTheme
import `in`.sharadraj.localboli.data.SettingsStore
import `in`.sharadraj.localboli.localized

fun KeyTheme.label() = when (this) {
    KeyTheme.Boli -> R.string.theme_boli
    KeyTheme.Phone -> R.string.theme_phone
    KeyTheme.Black -> R.string.theme_black
    KeyTheme.Ocean -> R.string.theme_ocean
    KeyTheme.Forest -> R.string.theme_forest
    KeyTheme.Rose -> R.string.theme_rose
    KeyTheme.Violet -> R.string.theme_violet
}

/** The theme and height of the keyboard, to be changed on the keyboard itself. */
@SuppressLint("ViewConstructor")
class KeyboardLook(context: Context, settings: SettingsStore, colours: KeyColours, face: Typeface, resize: () -> Unit, recolour: () -> Unit) : LinearLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(v: Number) = (v.toFloat() * density + 0.5f).toInt()
    private val text = context.localized()

    init {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        fun write(label: String, colour: Int) = TextView(context).apply { this.text = label; textSize = 14f; typeface = face; setTextColor(colour); gravity = Gravity.CENTER; maxLines = 1 }
        fun plate(fill: Int, line: Int = 0) = GradientDrawable().apply { setColor(fill); cornerRadius = dp(10).toFloat(); if (line != 0) setStroke(dp(2), line) }

        val themes = LinearLayout(context)
        for (t in KeyColours.themes) {
            val c = KeyColours.of(settings.now, context, t)
            val chosen = t == settings.now.keyboardTheme
            themes.addView(write(text.getString(t.label()), c.ink).apply {
                background = plate(c.plate, if (chosen) colours.accent else c.side)
                setPadding(dp(14), 0, dp(14), 0)
                compoundDrawablePadding = dp(8)
                setCompoundDrawablesRelative(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c.accent); setSize(dp(14), dp(14)); setBounds(0, 0, dp(14), dp(14)) }, null, null, null)
                isSelected = chosen
                setOnClickListener { settings.update { it.copy(keyboardTheme = t) }; recolour() }
            }, LayoutParams(LayoutParams.WRAP_CONTENT, dp(40)).apply { marginEnd = dp(8) })
        }
        addView(HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            setPadding(dp(10), 0, dp(10), 0)
            clipToPadding = false
            addView(themes)
            // the chosen one may be far to the right
            post { themes.getChildAt(KeyColours.themes.indexOf(settings.now.keyboardTheme))?.let { scrollTo((it.left - dp(60)).coerceAtLeast(0), 0) } }
        }, LayoutParams(LayoutParams.MATCH_PARENT, dp(44)))

        val value = write("${settings.now.keyboardHeight}%", colours.ink)
        val bar = SeekBar(context).apply {
            max = (KEYBOARD_HEIGHTS.last - KEYBOARD_HEIGHTS.first) / STEP
            progress = (settings.now.keyboardHeight - KEYBOARD_HEIGHTS.first) / STEP
            progressTintList = ColorStateList.valueOf(colours.accent)
            thumbTintList = progressTintList
            progressBackgroundTintList = ColorStateList.valueOf(colours.ink)
            contentDescription = text.getString(R.string.height)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(bar: SeekBar, p: Int, byUser: Boolean) {
                    settings.update { it.copy(keyboardHeight = KEYBOARD_HEIGHTS.first + p * STEP) }
                    value.text = "${settings.now.keyboardHeight}%"
                    resize()
                }
                override fun onStartTrackingTouch(bar: SeekBar) = Unit
                override fun onStopTrackingTouch(bar: SeekBar) = Unit
            })
        }
        fun row(vararg parts: Pair<View, LayoutParams>) = LinearLayout(context).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), 0, dp(12), 0)
            for ((v, p) in parts) addView(v, p)
        }
        addView(row(
            write(text.getString(R.string.height), colours.ink) to LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT),
            bar to LayoutParams(0, LayoutParams.MATCH_PARENT, 1f),
            value to LayoutParams(dp(48), LayoutParams.MATCH_PARENT),
        ), LayoutParams(LayoutParams.MATCH_PARENT, dp(50)))
        val borders = settings.now.keyBorders
        addView(row(
            write(text.getString(R.string.key_borders), if (borders) colours.onAccent else colours.ink).apply {
                background = plate(if (borders) colours.accent else colours.side)
                isSelected = borders
                setOnClickListener { settings.update { it.copy(keyBorders = !borders) }; recolour() }
            } to LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { marginEnd = dp(8) },
            write(text.getString(R.string.reset), colours.ink).apply {
                background = plate(colours.side)
                setOnClickListener { bar.progress = (100 - KEYBOARD_HEIGHTS.first) / STEP; settings.update { it.copy(keyboardTheme = KeyTheme.Boli, keyBorders = true) }; recolour() }
            } to LayoutParams(0, LayoutParams.MATCH_PARENT, 1f),
        ), LayoutParams(LayoutParams.MATCH_PARENT, dp(44)))
    }

    private companion object { const val STEP = 5 }
}
