package app.breezy.test

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.sin

/** The Breezy robot, with a different movement for each thing it is doing. */
class FaceView(context: Context) : View(context) {
    enum class Mood { OFF, IDLE, LISTENING, THINKING, SPEAKING }

    var mood = Mood.IDLE
        set(value) { field = value; invalidate() }

    /** How loud the voice is right now, 0 to 1. Used while listening. */
    var level = 0f

    /** Draws the turning instrument rings around the face, for the home screen. */
    var hud = false

    private val logo = BitmapFactory.decodeResource(resources, R.drawable.logo_fg)
    private val art = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val box = RectF()
    private var smooth = 0f
    // Only used as a frame clock; movement is worked out from the time
    private val clock = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { invalidate() }
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible) clock.start() else clock.cancel()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        glow.shader = RadialGradient(w / 2f, h / 2f, maxOf(1f, minOf(w, h) / 2f),
            intArrayOf(0x8852A9D8.toInt(), 0x3352A9D8, 0x0052A9D8), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    }

    private fun wave(t: Long, period: Int) = sin((t % period) / period.toFloat() * 2 * PI).toFloat()

    override fun onDraw(canvas: Canvas) {
        val t = SystemClock.uptimeMillis()
        val x = width / 2f
        val y = height / 2f
        val size = minOf(width, height).toFloat()
        smooth += (level - smooth) * 0.25f

        val strength = when (mood) {
            Mood.OFF -> 0.25f
            Mood.IDLE -> 0.55f + 0.15f * wave(t, 4000)
            Mood.LISTENING -> 0.7f + 0.3f * smooth
            Mood.THINKING -> 0.7f
            Mood.SPEAKING -> 0.75f + 0.25f * wave(t, 700)
        }
        glow.alpha = (255 * strength).toInt()
        canvas.drawCircle(x, y, size / 2f, glow)

        if (hud) {
            val speed = if (mood == Mood.THINKING) 4f else 1f
            val turn = (t % 36000) / 100f * speed
            line.color = Style.TEAL
            for ((i, r) in floatArrayOf(0.43f, 0.47f, 0.495f).withIndex()) {
                box.set(x - size * r, y - size * r, x + size * r, y + size * r)
                line.strokeWidth = size * floatArrayOf(0.004f, 0.012f, 0.003f)[i]
                line.alpha = (intArrayOf(110, 170, 70)[i] * (0.6f + 0.4f * smooth)).toInt()
                val dir = if (i == 1) -1 else 1
                for (part in 0 until 3) canvas.drawArc(box, turn * dir + part * 120f, floatArrayOf(96f, 40f, 112f)[i], false, line)
            }
            line.strokeWidth = size * 0.003f
            line.alpha = 90
            for (k in 0 until 60) {
                val angle = k / 60f * 2 * PI + smooth
                val inner = size * if (k % 5 == 0) 0.375f else 0.39f
                val cx = kotlin.math.cos(angle).toFloat()
                val cy = sin(angle).toFloat()
                canvas.drawLine(x + cx * inner, y + cy * inner, x + cx * size * 0.405f, y + cy * size * 0.405f, line)
            }
        }
        if (mood == Mood.THINKING) {
            line.color = Style.TEAL
            line.strokeWidth = size * 0.02f
            val r = size * 0.46f
            box.set(x - r, y - r, x + r, y + r)
            val turn = (t % 1400) / 1400f * 360f
            canvas.drawArc(box, turn, 80f, false, line)
            canvas.drawArc(box, turn + 180f, 80f, false, line)
        }
        if (mood == Mood.SPEAKING || mood == Mood.LISTENING) {
            val step = (t % 1500) / 1500f
            line.color = Style.BLUE
            line.strokeWidth = size * 0.01f
            line.alpha = (160 * (1 - step)).toInt()
            canvas.drawCircle(x, y, size * (0.34f + 0.15f * step), line)
        }

        val grow = when (mood) {
            Mood.LISTENING -> 1f + 0.1f * smooth
            Mood.SPEAKING -> 1f + 0.025f * wave(t, 700)
            else -> 1f + 0.015f * wave(t, 4000)
        }
        // The logo file has space around it, so it is drawn larger than the circle it fills
        val half = size * (if (hud) 0.82f else 1.2f) * grow / 2f
        val lift = if (mood == Mood.OFF) 0f else size * 0.012f * wave(t, 3000)
        box.set(x - half, y - half + lift, x + half, y + half + lift)
        art.alpha = if (mood == Mood.OFF) 110 else 255
        canvas.drawBitmap(logo, null, box, art)
    }
}
