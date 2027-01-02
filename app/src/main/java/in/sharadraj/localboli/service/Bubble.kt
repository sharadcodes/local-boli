package `in`.sharadraj.localboli.service

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.BUBBLE_OPACITIES
import `in`.sharadraj.localboli.localized
import `in`.sharadraj.localboli.data.SettingsStore
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * The floating button. Idle it is a round microphone at the screen's edge; while listening it opens into
 * [cancel | sound | style | done]. The main button never moves within the window, so a finger that holds it keeps it.
 */
@SuppressLint("ClickableViewAccessibility", "SetTextI18n")
class Bubble(private val context: Context, private val settings: SettingsStore, private val listener: Listener) {
    interface Listener {
        fun onTap()
        fun onHoldStart()
        fun onHoldEnd()
        fun onCancel()
        fun onStyle()
        /** Hindi in the other letters. */
        fun onScript()
        fun onSnooze()
    }

    private val wm = context.getSystemService(WindowManager::class.java)
    private val ui = Handler(Looper.getMainLooper())
    private val density get() = context.resources.displayMetrics.density
    private fun dp(v: Number) = (v.toFloat() * density + 0.5f).toInt()

    private val main = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_INSIDE }
    private val cancel = ImageView(context).apply { setImageResource(R.drawable.ic_close); scaleType = ImageView.ScaleType.CENTER_INSIDE }
    private val wave = WaveView(context)
    private val style = TextView(context).apply { textSize = 13f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER }
    private val script = TextView(context).apply { textSize = 15f; maxLines = 1; gravity = Gravity.CENTER }
    private val pill = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val pillWindow = window(touchable = true)

    private val caption = TextView(context).apply { textSize = 15f; maxLines = 4; ellipsize = TextUtils.TruncateAt.START; setLineSpacing(0f, 1.15f) }
    private val captionWindow = window(touchable = false)

    private val snooze = TextView(context).apply { textSize = 13f; gravity = Gravity.CENTER }
    private val snoozeWindow = window(touchable = false)

    private var look = Look.of(settings.now, context)
    private var phase = Phase.Idle
    private var styleName: String? = null
    private var shown = false
    private var held = false
    private var onRight = true
    private val hideMessage = Runnable { showing = null; setCaption("") }
    private var showing: String? = null
    private var snap: ValueAnimator? = null

    init {
        cancel.setOnClickListener { tick(it); listener.onCancel() }
        style.setOnClickListener { tick(it); listener.onStyle() }
        script.setOnClickListener { tick(it); listener.onScript() }
        main.setOnTouchListener(Gestures())
        // for TalkBack and switch access, which click instead of touching
        main.setOnClickListener { listener.onTap() }
        applySettings()
    }

    private fun window(touchable: Boolean) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply { if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0 }

    private fun screen(): Point =
        if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { Point(it.width(), it.height()) }
        else Point().also { @Suppress("DEPRECATION") wm.defaultDisplay.getRealSize(it) }

    // --- what is shown ---

    fun applySettings() {
        cancel.contentDescription = say(R.string.discard)
        snooze.text = say(R.string.hide_10)
        val s = settings.now
        look = Look.of(s, context)
        val size = dp(s.bubbleSize)
        val corner = size * s.bubbleShape.corner
        val edge = (look.content and 0xFFFFFF) or 0x33000000
        val small = size * 4 / 5
        onRight = s.bubbleX >= 0.5f
        pill.removeAllViews()
        val parts = listOf<Pair<View, LinearLayout.LayoutParams>>(
            cancel to LinearLayout.LayoutParams(small, size),
            wave to LinearLayout.LayoutParams(size * 5 / 4, size),
            script to LinearLayout.LayoutParams(small, small).apply { marginStart = dp(4); marginEnd = dp(4) },
            style to LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, small).apply { marginStart = dp(6); marginEnd = dp(6) },
            main to LinearLayout.LayoutParams(size, size),
        )
        for ((v, p) in if (onRight) parts else parts.reversed()) pill.addView(v, p)
        cancel.setPadding(small / 4, small / 4, small / 4, small / 4)
        style.setPadding(dp(12), 0, dp(12), 0)
        // what the other parts leave on a small screen
        style.maxWidth = min(dp(130), screen().x - dp(2 * EDGE + 20) - 2 * small - size * 9 / 4).coerceAtLeast(dp(56))
        style.background = GradientDrawable().apply { setColor(edge); cornerRadius = small * s.bubbleShape.corner }
        style.setTextColor(look.content)
        script.background = GradientDrawable().apply { setColor(edge); cornerRadius = small * s.bubbleShape.corner }
        script.setTextColor(look.content)
        script.contentDescription = say(R.string.hindi_letters)
        cancel.setColorFilter(look.content)
        wave.setColour(look.content)
        pill.background = GradientDrawable().apply { setColor(look.background); cornerRadius = corner; setStroke(dp(1), edge) }
        caption.setPadding(dp(16), dp(12), dp(16), dp(12))
        caption.maxWidth = min(dp(320), screen().x - dp(32))
        caption.setTextColor(look.captionText)
        caption.background = GradientDrawable().apply { setColor(look.captionBackground); cornerRadius = dp(18).toFloat(); setStroke(dp(1), (look.captionText and 0xFFFFFF) or 0x33000000) }
        snooze.setTextColor(look.captionText)
        snooze.background = GradientDrawable().apply { setColor(look.captionBackground); shape = GradientDrawable.OVAL; setStroke(dp(1), (look.captionText and 0xFFFFFF) or 0x66000000) }
        render()
        place()
        if (snap?.isRunning != true) update()
    }

    private fun place() {
        val s = settings.now
        val screen = screen()
        val size = dp(s.bubbleSize)
        pillWindow.gravity = Gravity.TOP or (if (onRight) Gravity.RIGHT else Gravity.LEFT)
        pillWindow.x = dp(EDGE)
        pillWindow.y = (s.bubbleY * screen.y).toInt().coerceIn(dp(40), max(dp(40), screen.y - size - dp(40)))
        placeCaption()
    }

    /** Above the bubble, or below it near the top of the screen. */
    private fun placeCaption() {
        val screen = screen()
        val above = pillWindow.y > dp(150)
        captionWindow.gravity = (if (above) Gravity.BOTTOM else Gravity.TOP) or (if (onRight) Gravity.RIGHT else Gravity.LEFT)
        captionWindow.x = dp(EDGE)
        captionWindow.y = if (above) screen.y - pillWindow.y + dp(8) else pillWindow.y + dp(settings.now.bubbleSize + 8)
    }

    private fun update() {
        if (pill.isAttachedToWindow) wm.updateViewLayout(pill, pillWindow)
        if (caption.isAttachedToWindow) wm.updateViewLayout(caption, captionWindow)
    }

    private fun attach(v: View, p: WindowManager.LayoutParams) {
        // The window can be gone in the moment the service is switched off.
        if (!v.isAttachedToWindow && v.parent == null) runCatching { wm.addView(v, p) }
    }

    private fun detach(v: View) {
        if (v.parent != null) runCatching { wm.removeViewImmediate(v) }
    }

    fun show() {
        if (shown) return
        shown = true
        attach(pill, pillWindow)
        pill.alpha = 0f
        fade()
    }

    /** The waiting button may be see-through; a working one never is. */
    private fun fade() {
        pill.animate().alpha(if (phase == Phase.Idle) settings.now.bubbleOpacity.coerceIn(BUBBLE_OPACITIES) else 1f).setDuration(120).start()
    }

    fun hide() {
        if (!shown) return
        shown = false
        detach(pill)
        detach(snooze)
    }

    fun remove() {
        ui.removeCallbacksAndMessages(null)
        snap?.cancel()
        hide()
        detach(caption)
    }

    fun setPhase(p: Phase) {
        phase = p
        if (p == Phase.Listening) wave.reset()
        render()
    }

    fun setStyle(name: String?) {
        styleName = name
        render()
    }

    /** [sign]: of the letters Hindi is written in, null where there is nothing to choose. */
    fun setScript(sign: String?) {
        script.text = sign
        render()
    }

    fun setLevel(level: Float) = wave.add(level)

    private fun render() {
        if (shown) fade()
        val listening = phase == Phase.Listening
        val busy = phase == Phase.Recognizing || phase == Phase.Rewriting
        cancel.visibility = if ((listening && !held) || busy) View.VISIBLE else View.GONE
        wave.visibility = if (listening) View.VISIBLE else View.GONE
        style.visibility = if (styleName != null && ((listening && !held) || phase == Phase.Rewriting)) View.VISIBLE else View.GONE
        script.visibility = if (script.text.isNotEmpty() && listening && !held) View.VISIBLE else View.GONE
        style.text = styleName
        style.isClickable = listening
        main.background = GradientDrawable().apply { cornerRadius = dp(settings.now.bubbleSize) * settings.now.bubbleShape.corner; setColor(if (listening) look.button else Color.TRANSPARENT) }
        main.setImageDrawable(
            when {
                busy -> Spinner(density, look.content).also { it.start() }
                listening && !held -> icon(R.drawable.ic_check, look.onButton)
                listening -> icon(look.icon, look.onButton)
                else -> icon(look.icon, look.content)
            },
        )
        val inset = (dp(settings.now.bubbleSize) * if (busy || (listening && !held)) 0.27f else look.inset).toInt()
        main.setPadding(inset, inset, inset, inset)
        main.contentDescription = when (phase) {
            Phase.Idle -> say(R.string.dictate)
            Phase.Listening -> say(R.string.finish)
            Phase.Recognizing -> say(R.string.recognizing)
            Phase.Rewriting -> say(R.string.skip_ai)
        }
    }

    private fun say(id: Int) = context.localized().getString(id)
    private fun icon(id: Int, colour: Int) = context.getDrawable(id)!!.mutate().apply { setTint(colour) }

    /** What has been heard so far. A message on screen is not overwritten by an empty text. */
    fun setCaption(text: String) {
        if (showing != null) {
            if (text.isEmpty()) return
            ui.removeCallbacks(hideMessage)
            showing = null
        }
        if (text.isEmpty()) return detach(caption)
        // the newest words matter
        caption.text = if (text.length > 160) "…" + text.takeLast(160).substringAfter(' ') else text
        placeCaption()
        attach(caption, captionWindow)
        update()
    }

    fun showMessage(text: String) {
        ui.removeCallbacks(hideMessage)
        showing = null
        setCaption(text)
        showing = text
        ui.postDelayed(hideMessage, 2_000L + 40L * text.length)
    }

    fun confirm() = tick(main, if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.CONTEXT_CLICK)

    private fun tick(v: View, kind: Int = HapticFeedbackConstants.KEYBOARD_TAP) {
        if (settings.now.haptics) v.performHapticFeedback(kind)
    }

    // --- touch ---

    /** Tap: start or finish. Hold: speak while holding. Drag: move, or drop on the target to hide. */
    private inner class Gestures : View.OnTouchListener {
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private val hold = Runnable {
            if (phase == Phase.Idle) {
                held = true
                tick(main, HapticFeedbackConstants.LONG_PRESS)
                listener.onHoldStart()
                if (phase == Phase.Idle) held = false
                render()
            }
        }

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    snap?.cancel()
                    downX = e.rawX
                    downY = e.rawY
                    startX = pillWindow.x
                    startY = pillWindow.y
                    dragging = false
                    if (phase == Phase.Idle) ui.postDelayed(hold, HOLD_MS)
                }
                MotionEvent.ACTION_MOVE -> {
                    if (held) return true
                    if (!dragging && phase == Phase.Idle && hypot(e.rawX - downX, e.rawY - downY) > slop) {
                        dragging = true
                        ui.removeCallbacks(hold)
                        showSnooze()
                    }
                    if (dragging) {
                        val dx = (e.rawX - downX).toInt()
                        pillWindow.x = startX + if (onRight) -dx else dx
                        pillWindow.y = startY + (e.rawY - downY).toInt()
                        wm.updateViewLayout(pill, pillWindow)
                        val over = overSnooze(e)
                        snooze.alpha = if (over) 1f else 0.75f
                        snooze.scaleX = if (over) 1f else 0.88f
                        snooze.scaleY = snooze.scaleX
                    }
                }
                MotionEvent.ACTION_UP -> {
                    ui.removeCallbacks(hold)
                    when {
                        held -> endHold()
                        dragging -> drop(e)
                        else -> { tick(v); listener.onTap() }
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    ui.removeCallbacks(hold)
                    if (held) endHold() else if (dragging) drop(e)
                }
            }
            return true
        }

        private fun endHold() {
            held = false
            listener.onHoldEnd()
            render()
        }

        private fun showSnooze() {
            val size = dp(96)
            snoozeWindow.width = size
            snoozeWindow.height = size
            snoozeWindow.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            snoozeWindow.y = dp(56)
            snooze.alpha = 0.75f
            attach(snooze, snoozeWindow)
        }

        private fun overSnooze(e: MotionEvent): Boolean {
            val s = screen()
            return e.actionMasked != MotionEvent.ACTION_CANCEL && hypot(e.rawX - s.x / 2f, e.rawY - (s.y - dp(56 + 48))) < dp(72)
        }

        private fun drop(e: MotionEvent) {
            dragging = false
            detach(snooze)
            if (overSnooze(e)) {
                place()
                update()
                listener.onSnooze()
                return
            }
            val s = screen()
            val size = dp(settings.now.bubbleSize)
            val left = if (onRight) s.x - pillWindow.x - size else pillWindow.x
            val right = left + size / 2 >= s.x / 2
            val y = pillWindow.y
            // glide to the nearer edge, measured from that edge
            onRight = right
            pillWindow.gravity = Gravity.TOP or (if (right) Gravity.RIGHT else Gravity.LEFT)
            val from = if (right) s.x - left - size else left
            snap = ValueAnimator.ofInt(from, dp(EDGE)).apply {
                duration = 180
                interpolator = DecelerateInterpolator()
                addUpdateListener {
                    pillWindow.x = it.animatedValue as Int
                    if (pill.isAttachedToWindow) wm.updateViewLayout(pill, pillWindow)
                }
                start()
            }
            settings.update { it.copy(bubbleX = if (right) 1f else 0f, bubbleY = y / s.y.toFloat()) }
        }
    }

    private companion object {
        const val EDGE = 6
        const val HOLD_MS = 320L
    }
}
