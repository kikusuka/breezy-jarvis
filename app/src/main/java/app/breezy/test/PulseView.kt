package app.breezy.test

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

/** A circle that pulses while Breezy is waiting for its name. */
class PulseView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF4FD1C5.toInt() }
    private var phase = 0f
    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1800
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { phase = it.animatedValue as Float; invalidate() }
    }
    var active = false
        set(value) {
            field = value
            if (value) animator.start() else animator.cancel()
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        val x = width / 2f
        val y = height / 2f
        val r = minOf(width, height) / 2f
        if (active) {
            paint.alpha = (110 * (1 - phase)).toInt()
            canvas.drawCircle(x, y, r * (0.4f + 0.6f * phase), paint)
        }
        paint.alpha = if (active) 255 else 70
        canvas.drawCircle(x, y, r * 0.4f, paint)
    }
}
