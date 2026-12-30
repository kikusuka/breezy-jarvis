package app.breezy.test

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.sin

/** The Breezy wisp in crayon, with a different movement for each thing it is doing. */
class FaceView(context: Context) : View(context) {
    enum class Mood { OFF, IDLE, LISTENING, THINKING, SPEAKING }

    var mood = Mood.IDLE
        set(value) { field = value; invalidate() }

    /** How loud the voice is right now, 0 to 1. Used while listening. */
    var level = 0f

    /** Puts a cloud under the wisp, for the home screen. */
    var onCloud = false

    private val wisp = BitmapFactory.decodeResource(resources, R.drawable.wisp)
    private val cloud = BitmapFactory.decodeResource(resources, R.drawable.cloud)
    private val art = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Style.TEAL
        typeface = context.font(true)
    }
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = PorterDuffColorFilter(0x662763A8, PorterDuff.Mode.SRC_IN)
    }
    private val box = RectF()
    private var smooth = 0f
    // Only used as a frame clock; movement is worked out from the time
    private val clock = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000
        repeatCount = ValueAnimator.INFINITE
        // At rest, 30 pictures a second is plenty and leaves the phone cooler
        var drawn = 0L
        addUpdateListener {
            val now = SystemClock.uptimeMillis()
            if ((mood != Mood.IDLE && mood != Mood.OFF) || now - drawn >= 32) { drawn = now; invalidate() }
        }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) clock.start() else clock.cancel()
    }

    private fun wave(t: Long, period: Int) = sin((t % period) / period.toFloat() * 2 * PI).toFloat()

    override fun onDraw(canvas: Canvas) {
        val t = SystemClock.uptimeMillis()
        val x = width / 2f
        val size = minOf(width, height).toFloat()
        smooth += (level - smooth) * 0.25f

        val half = size * (if (onCloud) 0.40f else 0.47f)
        var y = height * (if (onCloud) 0.42f else 0.5f) + size * 0.025f * wave(t, 3200)
        var wide = 1f
        var tall = 1f
        var tilt = 0f
        when (mood) {
            Mood.OFF -> { y = height * (if (onCloud) 0.52f else 0.52f); tilt = -8f }
            Mood.IDLE -> tall = 1f + 0.015f * wave(t, 4000)
            Mood.LISTENING -> { wide = 1f + 0.1f * smooth; tall = wide; tilt = 6f }
            Mood.THINKING -> tilt = 7f * wave(t, 1800)
            Mood.SPEAKING -> { tall = 1f + 0.05f * wave(t, 500); wide = 2f - tall }
        }
        canvas.save()
        canvas.rotate(tilt, x, y)
        box.set(x - half * wide, y - half * tall, x + half * wide, y + half * tall)
        art.alpha = if (mood == Mood.OFF) 150 else 255
        // A soft shadow keeps the pale wisp visible on the bright sky
        if (Style.bright) {
            box.offset(0f, size * 0.018f)
            canvas.drawBitmap(wisp, null, box, shade)
            box.offset(0f, -size * 0.018f)
        }
        canvas.drawBitmap(wisp, null, box, art)
        canvas.restore()

        if (onCloud) {
            val w = size * 0.58f
            val cx = x + size * 0.02f * wave(t, 5000)
            box.set(cx - w / 2f, height - w * 0.606f, cx + w / 2f, height.toFloat())
            art.alpha = 255
            canvas.drawBitmap(cloud, null, box, art)
        }
        if (mood == Mood.THINKING) {
            for (i in 0 until 3) {
                val rise = maxOf(0f, wave(t + 900 - i * 150, 900))
                canvas.drawCircle(x + half * 0.75f + i * size * 0.07f, height * 0.18f - rise * size * 0.04f, size * 0.022f, dot)
            }
        }
        if (mood == Mood.OFF) {
            dot.textSize = size * 0.11f
            canvas.drawText("z", x + half * 0.7f, y - half * 0.6f, dot)
            dot.textSize = size * 0.08f
            canvas.drawText("z", x + half * 0.95f, y - half * 0.85f, dot)
        }
    }
}
