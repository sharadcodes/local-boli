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
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import `in`.sharadraj.localboli.text.Glide
import kotlin.math.abs
import kotlin.math.hypot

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
        val bare = !colours.borders && !isPressed && key.act != Act.Enter && key.act != Act.Space
        if (!bare) canvas.drawRoundRect(GAP_X * density, GAP_Y * density, w - GAP_X * density, h - GAP_Y * density, 9 * density, 9 * density, paint)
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
class KeysView(context: Context, private val feel: Feel, private val listener: Listener) : LinearLayout(context) {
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
        /** A finger on the delete key holds on, or lets go again. */
        fun onErase(on: Boolean)
        fun onEraseWord()
        /** It slides to the left instead, over this many words. */
        fun onMark(words: Int)
        /** What was marked goes, or stays. */
        fun onMarked(delete: Boolean)
        /** A finger has drawn this, in keys: one is 1 wide and 1 high. */
        fun onGlide(line: List<Glide.Point>)
    }

    private class Finger(var view: KeyView, val x: Float) { var choosing = false; var slid = false; var from = x; var done = false; var held = false; var gliding = false; var since = 0L; var marked = 0; val line = ArrayList<Glide.Point>() }
    private class Dot(val x: Float, val y: Float, val time: Long)

    private val handler = Handler(Looper.getMainLooper())
    private val density = resources.displayMetrics.density
    private val fingers = HashMap<Int, Finger>()
    val views = ArrayList<KeyView>()
    /** Whether sliding over the letters writes words. */
    var glides = false
    private var columns = 1f
    private val trail = ArrayDeque<Dot>()
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; style = Paint.Style.STROKE }

    private val repeat = object : Runnable {
        override fun run() {
            val f = fingers.values.find { it.view.key.act == Act.Delete } ?: return
            if (!f.held) { f.held = true; f.since = SystemClock.uptimeMillis(); listener.onErase(true) }
            // whoever holds on for long wants much gone
            val words = SystemClock.uptimeMillis() - f.since > WORDS_AFTER
            if (words) listener.onEraseWord() else listener.onKey(f.view.key, f.view)
            handler.postDelayed(this, if (words) 140 else 50)
        }
    }
    private val hold = Runnable {
        val f = fingers.values.singleOrNull { !it.done } ?: return@Runnable
        // On the space bar, the cursor can still be moved; only letting go means the list of keyboards.
        if (f.view.key.act == Act.Space) { f.held = true; feel.tick(f.view, long = true); return@Runnable }
        if (f.slid || f.gliding || !listener.onHold(f.view)) return@Runnable
        f.choosing = true
    }

    init { orientation = VERTICAL }

    fun show(rows: List<List<KeyView>>, accent: Int) {
        trailPaint.color = accent
        stop()
        removeAllViews()
        views.clear()
        val widest = rows.maxOf { r -> r.sumOf { it.key.width.toDouble() } }.toFloat()
        columns = widest
        for (row in rows) {
            addView(LinearLayout(context).apply {
                weightSum = widest
                gravity = Gravity.CENTER_HORIZONTAL
                for (v in row) {
                    views += v
                    v.setOnClickListener { listener.onKey(v.key, v) } // from a screen reader
                    addView(v, LayoutParams(0, LayoutParams.MATCH_PARENT, v.key.width))
                }
            }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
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
            MotionEvent.ACTION_MOVE -> for (p in 0 until e.pointerCount) fingers[e.getPointerId(p)]?.let { f ->
                if (glides) for (h in 0 until e.historySize) draw(f, e.getHistoricalX(p, h), e.getHistoricalY(p, h))
                move(f, e.getX(p), e.getY(p))
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> fingers.remove(e.getPointerId(i))?.let { release(it, write = true) }
            MotionEvent.ACTION_CANCEL -> stop()
        }
        return true
    }

    private fun down(id: Int, x: Float, y: Float) {
        val v = at(x, y) ?: return
        val f = Finger(v, x)
        fingers[id] = f
        draw(f, x, y)
        v.isPressed = true
        listener.onPress(v)
        handler.removeCallbacks(hold)
        when (v.key.act) {
            Act.Delete -> handler.postDelayed(repeat, 400)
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
            f.view.key.act == Act.Delete -> {
                if (f.held || !f.slid && f.x - x < 22 * density) return
                f.slid = true
                handler.removeCallbacks(repeat)
                val words = ((f.x - x) / (24 * density)).toInt().coerceAtLeast(0)
                if (words != f.marked) { f.marked = words; listener.onMark(words) }
            }
            f.gliding -> draw(f, x, y)
            // A finger that rolls on to the next letter means that one, unless it goes on from there.
            f.view.key.act == Act.Text -> {
                draw(f, x, y)
                if (glides && length(f.line) > GLIDE_FROM && at(x, y) !== at(f.line[0].x * width / columns, f.line[0].y * height / childCount)) {
                    f.gliding = true
                    f.view.isPressed = false
                    handler.removeCallbacks(hold)
                    return listener.onPress(null)
                }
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

    /** Remembers where a finger on the letters has been, and shows it once it glides. */
    private fun draw(f: Finger, x: Float, y: Float) {
        if (!glides || f.done || f.choosing || f.view.key.act != Act.Text) return
        f.line += Glide.Point(x * columns / width, y * childCount / height)
        if (!f.gliding) return
        trail += Dot(x, y, SystemClock.uptimeMillis())
        invalidate()
    }

    private fun length(l: List<Glide.Point>) = (1 until l.size).sumOf { hypot(l[it].x - l[it - 1].x, l[it].y - l[it - 1].y).toDouble() }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val now = SystemClock.uptimeMillis()
        while (trail.isNotEmpty() && now - trail.first().time > TRAIL_MS) trail.removeFirst()
        if (trail.isEmpty()) return
        for (i in 1 until trail.size) {
            val (a, b) = trail[i - 1] to trail[i]
            val fresh = 1 - (now - b.time) / TRAIL_MS.toFloat()
            trailPaint.strokeWidth = (2 + 6 * fresh) * density
            trailPaint.alpha = (200 * fresh).toInt()
            canvas.drawLine(a.x, a.y, b.x, b.y, trailPaint)
        }
        postInvalidateOnAnimation()
    }

    private fun release(f: Finger, write: Boolean) {
        if (f.done) return
        f.done = true
        handler.removeCallbacks(hold)
        f.view.isPressed = false
        listener.onPress(null)
        when {
            f.choosing -> listener.onChosen(write)
            f.view.key.act == Act.Delete -> {
                handler.removeCallbacks(repeat)
                if (f.slid) listener.onMarked(write) else if (f.held) listener.onErase(false) else if (write) listener.onKey(f.view.key, f.view)
            }
            f.gliding -> { trail.clear(); invalidate(); if (write) listener.onGlide(f.line) }
            f.held && !f.slid -> if (write) listener.onHold(f.view)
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

    private companion object {
        const val HOLD_MS = 320L
        /** From here on, whole words are deleted. */
        const val WORDS_AFTER = 1300L
        const val TRAIL_MS = 350L
        /** In keys. Less is a finger that has slipped. */
        const val GLIDE_FROM = 0.85
    }
}
