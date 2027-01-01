package `in`.sharadraj.localboli.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import `in`.sharadraj.localboli.R
import `in`.sharadraj.localboli.data.BUBBLE_OPACITIES
import `in`.sharadraj.localboli.data.SettingsStore
import `in`.sharadraj.localboli.localized
import kotlin.math.hypot
import kotlin.math.max

/**
 * A floating button that opens the list of keyboards. Unlike [Bubble] it cannot know whether someone is typing, so it
 * is always there, and can be dragged onto the circle at the bottom to hide it for a while.
 */
@SuppressLint("ClickableViewAccessibility")
class SwitchButton(private val context: Context, private val settings: SettingsStore, private val onTap: () -> Unit, private val onSnooze: () -> Unit) {
    private val wm = context.getSystemService(WindowManager::class.java)
    private fun dp(v: Number) = (v.toFloat() * context.resources.displayMetrics.density + 0.5f).toInt()

    private val view = ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
    private val place = window(touchable = true).apply { gravity = Gravity.TOP or Gravity.LEFT }
    private val snooze = TextView(context).apply { textSize = 13f; gravity = Gravity.CENTER }
    private val snoozePlace = window(touchable = false)

    init {
        view.setOnTouchListener(Drag())
        view.setOnClickListener { onTap() }
        applySettings()
    }

    private fun window(touchable: Boolean) = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    ).apply { if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0 }

    private fun screen(): Point =
        if (Build.VERSION.SDK_INT >= 30) wm.maximumWindowMetrics.bounds.let { Point(it.width(), it.height()) }
        else Point().also { @Suppress("DEPRECATION") wm.defaultDisplay.getRealSize(it) }

    fun applySettings() {
        val s = settings.now
        val look = Look.of(s, context)
        val texts = context.localized()
        val size = dp(s.bubbleSize)
        view.setImageResource(R.drawable.ic_keyboard)
        view.setColorFilter(look.content)
        view.setPadding(size / 4, size / 4, size / 4, size / 4)
        view.background = GradientDrawable().apply { setColor(look.background); cornerRadius = size * s.bubbleShape.corner; setStroke(dp(1), (look.content and 0xFFFFFF) or 0x33000000) }
        view.alpha = s.bubbleOpacity.coerceIn(BUBBLE_OPACITIES)
        view.contentDescription = texts.getString(R.string.choose_keyboard)
        snooze.text = texts.getString(R.string.hide_10)
        snooze.setTextColor(look.captionText)
        snooze.background = GradientDrawable().apply { setColor(look.captionBackground); shape = GradientDrawable.OVAL; setStroke(dp(1), (look.captionText and 0xFFFFFF) or 0x66000000) }
        val screen = screen()
        place.width = size
        place.height = size
        place.x = if (s.bubbleX >= 0.5f) screen.x - size - dp(EDGE) else dp(EDGE)
        place.y = (s.bubbleY * screen.y).toInt().coerceIn(dp(40), max(dp(40), screen.y - size - dp(40)))
        move()
    }

    private fun move() {
        if (view.isAttachedToWindow) wm.updateViewLayout(view, place)
    }

    // The permission can be taken away at any moment.
    fun show() {
        if (view.parent == null) runCatching { wm.addView(view, place) }
    }

    fun hide() {
        for (v in listOf(view, snooze)) if (v.parent != null) runCatching { wm.removeViewImmediate(v) }
    }

    private inner class Drag : View.OnTouchListener {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var dragging = false

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX
                    downY = e.rawY
                    startX = place.x
                    startY = place.y
                    dragging = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!dragging && hypot(e.rawX - downX, e.rawY - downY) > slop) {
                        dragging = true
                        showSnooze()
                    }
                    if (dragging) {
                        place.x = startX + (e.rawX - downX).toInt()
                        place.y = startY + (e.rawY - downY).toInt()
                        move()
                        snooze.alpha = if (overSnooze(e)) 1f else 0.75f
                    }
                }
                MotionEvent.ACTION_UP -> if (dragging) drop(e) else {
                    if (settings.now.haptics) v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    onTap()
                }
                MotionEvent.ACTION_CANCEL -> if (dragging) drop(e)
            }
            return true
        }

        private fun showSnooze() {
            snoozePlace.width = dp(96)
            snoozePlace.height = dp(96)
            snoozePlace.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            snoozePlace.y = dp(56)
            if (snooze.parent == null) runCatching { wm.addView(snooze, snoozePlace) }
        }

        private fun overSnooze(e: MotionEvent): Boolean {
            val s = screen()
            return e.actionMasked != MotionEvent.ACTION_CANCEL && hypot(e.rawX - s.x / 2f, e.rawY - (s.y - dp(56 + 48))) < dp(72)
        }

        private fun drop(e: MotionEvent) {
            dragging = false
            if (snooze.parent != null) runCatching { wm.removeViewImmediate(snooze) }
            if (overSnooze(e)) {
                applySettings() // back to its place, for when it returns
                return onSnooze()
            }
            val s = screen()
            // applySettings follows, and puts it at the nearer edge
            settings.update { it.copy(bubbleX = if (place.x + place.width / 2 >= s.x / 2) 1f else 0f, bubbleY = place.y / s.y.toFloat()) }
        }
    }

    private companion object { const val EDGE = 6 }
}
