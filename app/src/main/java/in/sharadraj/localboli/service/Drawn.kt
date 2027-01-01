package `in`.sharadraj.localboli.service

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Animatable
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** The last moments of sound as bars. */
class WaveView(context: Context) : View(context) {
    private val levels = FloatArray(BARS)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }

    fun setColour(c: Int) { paint.color = c; invalidate() }

    fun reset() { levels.fill(0f); invalidate() }

    fun add(level: Float) {
        levels.copyInto(levels, 0, 1)
        // speech is around 0.01 to 0.2; the root makes quiet voices visible
        levels[BARS - 1] = sqrt(level * 5f).coerceIn(0f, 1f)
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val step = width / (BARS + 1f)
        paint.strokeWidth = step * 0.5f
        for (i in 0 until BARS) {
            val h = max(paint.strokeWidth * 0.1f, levels[i] * height * 0.24f)
            c.drawLine(step * (i + 1), height / 2f - h, step * (i + 1), height / 2f + h, paint)
        }
    }

    private companion object { const val BARS = 9 }
}

class Spinner(density: Float, colour: Int) : Drawable(), Animatable {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = colour; style = Paint.Style.STROKE; strokeWidth = 2.5f * density; strokeCap = Paint.Cap.ROUND }
    private var running = false
    override fun draw(c: Canvas) {
        val r = min(bounds.width(), bounds.height()) / 2f - paint.strokeWidth
        val a = (SystemClock.uptimeMillis() % 900) * 0.4f
        c.drawArc(bounds.exactCenterX() - r, bounds.exactCenterY() - r, bounds.exactCenterX() + r, bounds.exactCenterY() + r, a, 100f, false, paint)
        if (running) invalidateSelf()
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(f: ColorFilter?) { paint.colorFilter = f }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun start() { running = true }
    override fun stop() { running = false }
    override fun isRunning() = running
}
