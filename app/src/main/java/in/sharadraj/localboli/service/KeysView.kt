package `in`.sharadraj.localboli.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import kotlin.math.abs

/** [plate]: behind a letter; [side]: behind the other keys; [accent]: behind enter. */
class KeyColours(val ground: Int, val ink: Int, val plate: Int, val side: Int, val pressed: Int, val accent: Int, val onAccent: Int)

/** One key. Screen readers see it as a button; everyone else's touches go through [KeysView]. */
@SuppressLint("ViewConstructor")
class KeyView(context: Context, val key: Key, private val colours: KeyColours, private val face: Typeface) : View(context) {
    var label = key.text
        set(value) { field = value; invalidate() }
    /** What holding the key writes, in its corner. */
    var hint = ""
    var icon: Drawable? = null
        set(value) { field = value?.mutate()?.also { it.setTint(if (key.act == Act.Enter) colours.onAccent else colours.ink) }; invalidate() }
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = face }

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        invalidate()
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onDraw(canvas: Canvas) {
        val (w, h) = width.toFloat() to height.toFloat()
        paint.color = when {
            isPressed -> colours.pressed
            key.act == Act.Enter -> colours.accent
            key.act == Act.Text || key.act == Act.Space -> colours.plate
            else -> colours.side
        }
        canvas.drawRoundRect(GAP_X * density, GAP_Y * density, w - GAP_X * density, h - GAP_Y * density, 9 * density, 9 * density, paint)
        paint.color = if (key.act == Act.Enter) colours.onAccent else colours.ink
        icon?.let {
            val r = (11 * density).toInt()
            it.setBounds(width / 2 - r, height / 2 - r, width / 2 + r, height / 2 + r)
            return it.draw(canvas)
        }
        paint.textSize = (if (key.act == Act.Text) 22 else 14) * density
        // big system letters or a long name must not leave the key
        val room = w - 8 * density
        paint.measureText(label).let { if (it > room) paint.textSize *= room / it }
        canvas.drawText(label, w / 2, h / 2 - (paint.ascent() + paint.descent()) / 2, paint)
        if (hint.isNotEmpty()) {
            paint.textSize = 10 * density
            paint.alpha = 150
            canvas.drawText(hint, w - 10 * density, 15 * density, paint)
            paint.alpha = 255
        }
    }

    private companion object { const val GAP_X = 2.5f; const val GAP_Y = 4f }
}

/**
 * Rows of keys, and the fingers on them. Fingers may overlap when typing fast: a key is written when its finger lifts,
 * or as soon as the next finger comes down. A touch between two keys belongs to the nearer one.
 */
@SuppressLint("ViewConstructor")
class KeysView(context: Context, private val listener: Listener) : LinearLayout(context) {
    interface Listener {
        fun onKey(key: Key, view: KeyView)
        /** The finger has come down on [view], or null: it is over. */
        fun onPress(view: KeyView?)
        /** Held long enough for more: true if there is something to choose from. */
        fun onHold(view: KeyView): Boolean
        /** The finger moves over what [onHold] has offered. [x] is within this view. */
        fun onChoose(x: Float)
        fun onChosen(write: Boolean)
        /** The cursor moves by this many places. */
        fun onSlide(steps: Int)
    }

    private class Finger(var view: KeyView, val x: Float) { var choosing = false; var slid = false; var from = x; var done = false }

    private val handler = Handler(Looper.getMainLooper())
    private val density = resources.displayMetrics.density
    private val fingers = HashMap<Int, Finger>()
    val views = ArrayList<KeyView>()

    private val repeat = object : Runnable {
        override fun run() {
            val f = fingers.values.find { it.view.key.act == Act.Delete } ?: return
            listener.onKey(f.view.key, f.view)
            handler.postDelayed(this, 50)
        }
    }
    private val hold = Runnable {
        val f = fingers.values.singleOrNull { !it.done } ?: return@Runnable
        if (f.slid || !listener.onHold(f.view)) return@Runnable
        if (f.view.key.act == Act.Text) f.choosing = true else release(f, write = false)
    }

    init { orientation = VERTICAL }

    fun show(rows: List<List<KeyView>>, rowHeight: Int) {
        stop()
        removeAllViews()
        views.clear()
        val widest = rows.maxOf { r -> r.sumOf { it.key.width.toDouble() } }.toFloat()
        for (row in rows) {
            addView(LinearLayout(context).apply {
                weightSum = widest
                gravity = Gravity.CENTER_HORIZONTAL
                for (v in row) {
                    views += v
                    v.setOnClickListener { listener.onKey(v.key, v) } // from a screen reader
                    addView(v, LayoutParams(0, LayoutParams.MATCH_PARENT, v.key.width))
                }
            }, LayoutParams(LayoutParams.MATCH_PARENT, rowHeight))
        }
    }

    private fun at(x: Float, y: Float): KeyView? {
        if (childCount == 0) return null
        val row = getChildAt((y / (height / childCount.toFloat())).toInt().coerceIn(0, childCount - 1)) as LinearLayout
        return (0 until row.childCount).map { row.getChildAt(it) as KeyView }.minByOrNull { abs(it.left + it.width / 2f - x) - it.width / 2f }
    }

    override fun onInterceptTouchEvent(e: MotionEvent) = true

    @SuppressLint("ClickableViewAccessibility") // the keys themselves can be clicked
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                for (f in fingers.values) release(f, write = true)
                down(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (p in 0 until e.pointerCount) fingers[e.getPointerId(p)]?.let { move(it, e.getX(p), e.getY(p)) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> fingers.remove(e.getPointerId(i))?.let { release(it, write = true) }
            MotionEvent.ACTION_CANCEL -> stop()
        }
        return true
    }

    private fun down(id: Int, x: Float, y: Float) {
        val v = at(x, y) ?: return
        fingers[id] = Finger(v, x)
        v.isPressed = true
        listener.onPress(v)
        handler.removeCallbacks(hold)
        when (v.key.act) {
            Act.Delete -> { listener.onKey(v.key, v); handler.postDelayed(repeat, 400) }
            else -> handler.postDelayed(hold, HOLD_MS)
        }
    }

    private fun move(f: Finger, x: Float, y: Float) {
        if (f.done) return
        when {
            f.choosing -> listener.onChoose(x)
            f.view.key.act == Act.Space -> {
                if (!f.slid && abs(x - f.x) < 20 * density) return
                if (!f.slid) { f.slid = true; f.from = x; handler.removeCallbacks(hold) }
                val steps = ((x - f.from) / (11 * density)).toInt()
                if (steps != 0) { f.from += steps * 11 * density; listener.onSlide(steps) }
            }
            // A finger that rolls on to the next letter means that one.
            f.view.key.act == Act.Text -> {
                val v = at(x, y) ?: return
                val out = x < f.view.left - 6 * density || x > f.view.right + 6 * density || v.parent !== f.view.parent
                if (v === f.view || v.key.act != Act.Text || !out) return
                f.view.isPressed = false
                f.view = v
                v.isPressed = true
                listener.onPress(v)
                handler.removeCallbacks(hold)
                handler.postDelayed(hold, HOLD_MS)
            }
        }
    }

    private fun release(f: Finger, write: Boolean) {
        if (f.done) return
        f.done = true
        handler.removeCallbacks(hold)
        f.view.isPressed = false
        listener.onPress(null)
        when {
            f.choosing -> listener.onChosen(write)
            f.view.key.act == Act.Delete -> handler.removeCallbacks(repeat)
            write && !f.slid -> listener.onKey(f.view.key, f.view)
        }
    }

    fun stop() {
        for (f in fingers.values) release(f, write = false)
        fingers.clear()
        handler.removeCallbacksAndMessages(null)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stop()
    }

    private companion object { const val HOLD_MS = 320L }
}
