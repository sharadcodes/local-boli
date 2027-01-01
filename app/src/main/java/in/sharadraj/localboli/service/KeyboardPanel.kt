package `in`.sharadraj.localboli.service

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.Appearance
import `in`.sharadraj.localboli.data.BubbleFill
import `in`.sharadraj.localboli.data.SettingsStore
import `in`.sharadraj.localboli.localized

/**
 * What the speech keyboard shows: the words or the sound on top, one big microphone with the user's own look, and below
 * it the way back to the other keyboard, the style, delete and enter.
 */
@SuppressLint("ClickableViewAccessibility", "ViewConstructor")
class KeyboardPanel(context: Context, private val settings: SettingsStore, private val listener: Listener) : LinearLayout(context) {
    interface Listener {
        fun onTap()
        fun onHoldStart()
        fun onHoldEnd()
        fun onCancel()
        fun onStyle()
        fun onBackspace()
        fun onEnter()
        fun onOtherKeyboard()
    }

    private val ui = Handler(Looper.getMainLooper())
    private val density = resources.displayMetrics.density
    private fun dp(v: Number) = (v.toFloat() * density + 0.5f).toInt()

    private val caption = TextView(context).apply { textSize = 16f; maxLines = 3; gravity = Gravity.CENTER; setLineSpacing(0f, 1.15f) }
    private val cancel = key(R.drawable.ic_close)
    private val main = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val wave = WaveView(context)
    private val other = key(R.drawable.ic_keyboard)
    private val style = TextView(context).apply { textSize = 14f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER; maxWidth = dp(150); setPadding(dp(16), 0, dp(16), 0) }
    private val backspace = key(R.drawable.ic_backspace)
    private val enter = key(R.drawable.ic_enter)

    private var look = Look.of(settings.now, context)
    private var phase = Phase.Idle
    private var held = false
    private var text = ""
    private var message: String? = null
    private val hideMessage = Runnable { message = null; render() }

    init {
        orientation = VERTICAL
        setPadding(dp(8), dp(8), dp(8), dp(8))
        addView(caption, LayoutParams(LayoutParams.MATCH_PARENT, dp(72)))
        addView(row(side(cancel, KEY), main to LayoutParams(dp(MAIN), dp(MAIN)), side(wave, 96)), LayoutParams(LayoutParams.MATCH_PARENT, dp(MAIN + 16)))
        val gap = View(context) to LayoutParams(dp(KEY), 1) // keeps the style in the middle
        val middle = LinearLayout(context).apply { gravity = Gravity.CENTER; addView(style, LayoutParams(LayoutParams.WRAP_CONTENT, dp(40))) }
        addView(row(small(other), gap, middle to LayoutParams(0, dp(KEY), 1f), small(backspace), small(enter)), LayoutParams(LayoutParams.MATCH_PARENT, dp(KEY)))

        cancel.setOnClickListener { tick(it); listener.onCancel() }
        style.setOnClickListener { tick(it); listener.onStyle() }
        other.setOnClickListener { tick(it); listener.onOtherKeyboard() }
        enter.setOnClickListener { tick(it); listener.onEnter() }
        backspace.setOnTouchListener(Repeat())
        backspace.setOnClickListener { listener.onBackspace() }
        main.setOnTouchListener(TapOrHold())
        main.setOnClickListener { listener.onTap() }
        setOnApplyWindowInsetsListener { _, insets ->
            // the system's own row below keyboards
            @Suppress("DEPRECATION")
            val below = if (Build.VERSION.SDK_INT >= 30) insets.getInsets(WindowInsets.Type.systemBars()).bottom else insets.systemWindowInsetBottom
            setPadding(dp(8), dp(8), dp(8), dp(8) + below)
            insets
        }
        applySettings()
    }

    private fun key(icon: Int) = ImageView(context).apply { setImageResource(icon); scaleType = ImageView.ScaleType.FIT_CENTER; setPadding(dp(12), dp(12), dp(12), dp(12)) }
    private fun small(v: View) = v to LayoutParams(dp(KEY), dp(KEY))
    private fun side(v: View, width: Int) = LinearLayout(context).apply { gravity = Gravity.CENTER; addView(v, LayoutParams(dp(width), dp(KEY))) } to LayoutParams(0, LayoutParams.MATCH_PARENT, 1f)
    private fun row(vararg parts: Pair<View, LayoutParams>) = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        for ((v, p) in parts) addView(v, p)
    }

    fun applySettings() {
        val s = settings.now
        look = Look.of(s, context)
        val dark = when (s.appearance) {
            Appearance.System -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            Appearance.Light -> false
            Appearance.Dark -> true
        }
        val ink = if (dark) PAPER else INK
        setBackgroundColor(if (dark) INK else PAPER)
        caption.setTextColor(ink)
        wave.setColour(ink)
        style.setTextColor(ink)
        style.background = GradientDrawable().apply { setColor((ink and 0xFFFFFF) or 0x1F000000); cornerRadius = dp(20).toFloat() }
        for (k in listOf(cancel, other, backspace, enter)) k.setColorFilter(ink)
        cancel.contentDescription = say(R.string.discard)
        other.contentDescription = say(R.string.other_keyboard)
        backspace.contentDescription = say(R.string.delete)
        enter.contentDescription = say(R.string.enter_key)
        render()
    }

    fun setPhase(p: Phase) {
        phase = p
        if (p == Phase.Listening) {
            wave.reset()
            clearMessage()
        }
        render()
    }

    fun setStyle(name: String?) {
        style.text = name
        style.visibility = if (name == null) INVISIBLE else VISIBLE
    }

    fun setLevel(level: Float) = wave.add(level)

    /** What has been heard so far. */
    fun setCaption(heard: String) {
        // the newest words matter
        text = if (heard.length > 110) "…" + heard.takeLast(110).substringAfter(' ') else heard
        render()
    }

    fun showMessage(m: String) {
        clearMessage()
        message = m
        render()
        ui.postDelayed(hideMessage, 2_000L + 40L * m.length)
    }

    private fun clearMessage() {
        ui.removeCallbacks(hideMessage)
        message = null
    }

    fun confirm() = tick(main, if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)

    private fun render() {
        val listening = phase == Phase.Listening
        val busy = phase == Phase.Recognizing || phase == Phase.Rewriting
        caption.text = message ?: text.ifEmpty { say(when (phase) { Phase.Idle -> R.string.keyboard_hint; Phase.Listening -> R.string.listening; else -> R.string.recognizing }) }
        caption.alpha = if (message == null && text.isEmpty()) 0.7f else 1f
        cancel.visibility = if ((listening && !held) || busy) VISIBLE else INVISIBLE
        wave.visibility = if (listening) VISIBLE else INVISIBLE
        // Always in the user's colour: on this panel, a dark button could not be told from the background.
        val coloured = settings.now.bubbleFill == BubbleFill.Colour
        val fill = if (coloured) look.background else look.button
        val sign = if (coloured) look.content else look.onButton
        main.background = GradientDrawable().apply {
            cornerRadius = dp(MAIN) * settings.now.bubbleShape.corner
            setColor(fill)
            setStroke(dp(1), (sign and 0xFFFFFF) or 0x33000000)
        }
        main.setImageDrawable(
            when {
                busy -> Spinner(density, sign).also { it.start() }
                listening && !held -> icon(R.drawable.ic_check, sign)
                else -> icon(look.icon, sign)
            },
        )
        val inset = (dp(MAIN) * if (busy || (listening && !held)) 0.3f else look.inset).toInt()
        main.setPadding(inset, inset, inset, inset)
        main.contentDescription = say(when (phase) { Phase.Idle -> R.string.dictate; Phase.Listening -> R.string.finish; Phase.Recognizing -> R.string.recognizing; Phase.Rewriting -> R.string.skip_ai })
    }

    private fun say(id: Int) = context.localized().getString(id)
    private fun icon(id: Int, colour: Int) = context.getDrawable(id)!!.mutate().apply { setTint(colour) }

    private fun tick(v: View, kind: Int = HapticFeedbackConstants.KEYBOARD_TAP) {
        if (settings.now.haptics) v.performHapticFeedback(kind)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        ui.removeCallbacksAndMessages(null)
        held = false
        message = null
        render()
    }

    /** Tap: start or finish. Hold: speak while holding. */
    private inner class TapOrHold : OnTouchListener {
        private val hold = Runnable {
            if (phase != Phase.Idle) return@Runnable
            held = true
            tick(main, HapticFeedbackConstants.LONG_PRESS)
            listener.onHoldStart()
            if (phase == Phase.Idle) held = false
            render()
        }

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (phase == Phase.Idle) ui.postDelayed(hold, HOLD_MS)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    ui.removeCallbacks(hold)
                    if (held) {
                        held = false
                        listener.onHoldEnd()
                        render()
                    } else if (e.actionMasked == MotionEvent.ACTION_UP && e.x in 0f..v.width.toFloat() && e.y in 0f..v.height.toFloat()) {
                        tick(v)
                        listener.onTap()
                    }
                }
            }
            return true
        }
    }

    /** Deletes once, and goes on while it is held. */
    private inner class Repeat : OnTouchListener {
        private val again = object : Runnable {
            override fun run() {
                listener.onBackspace()
                ui.postDelayed(this, 50)
            }
        }

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { tick(v); listener.onBackspace(); ui.postDelayed(again, 400) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> ui.removeCallbacks(again)
            }
            return true
        }
    }

    private companion object {
        const val MAIN = 84
        const val KEY = 48
        const val HOLD_MS = 320L
        const val INK = 0xFF14171C.toInt()
        const val PAPER = 0xFFFAF6EE.toInt()
    }
}
