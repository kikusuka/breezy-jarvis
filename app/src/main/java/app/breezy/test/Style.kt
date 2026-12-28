package app.breezy.test

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import java.util.Calendar
import android.widget.TextView

/** Breezy's look in one place. It follows the time of day. */
object Style {
    var BG = 0; var SURFACE = 0; var TEAL = 0; var BLUE = 0; var TEXT = 0; var MUTED = 0
    var sky = 0; var card = 0; var pill = 0
    var bright = false
    var phase = ""
    /** Dark writing for the light blue bubbles and the mic, at any hour. */
    const val INK = 0xFF172440.toInt()

    /** "auto", "day", "evening" or "night". */
    fun choice(context: Context) = context.getSharedPreferences("look", 0).getString("sky", "auto") ?: "auto"
    fun choose(context: Context, value: String) =
        context.getSharedPreferences("look", 0).edit().putString("sky", value).apply()

    fun now(context: Context): String {
        // Canary is always black, so nobody mistakes it for the normal app
        if (Canary.on(context)) return "canary"
        val chosen = choice(context)
        if (chosen != "auto") return chosen
        return when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 6..16 -> "day"
            in 17..19 -> "evening"
            else -> "night"
        }
    }

    fun use(context: Context) {
        phase = now(context)
        bright = phase == "day"
        BG = (if (bright) 0xFF8EC3F0 else if (phase == "night") 0xFF0E172B else 0xFF172440).toInt()
        SURFACE = (if (bright) 0xFFFFF8EC else 0xFF233559).toInt()
        TEAL = (if (bright) 0xFF2763A8 else 0xFF8CC8F0).toInt()
        BLUE = 0xFF72A9EA.toInt()
        TEXT = (if (bright) 0xFF172440 else 0xFFF3ECE0).toInt()
        MUTED = (if (bright) 0xFF34496F else 0xFFC3D0EA).toInt()
        sky = if (bright) R.drawable.sky_day else if (phase == "night") R.drawable.sky_night else R.drawable.sky
        card = if (bright) R.drawable.card_day else R.drawable.card
        pill = if (bright) R.drawable.pill_day else R.drawable.pill_dark
        if (phase == "canary") {
            BG = 0xFF050507.toInt()
            SURFACE = 0xFF15161D.toInt()
        }
    }
}

fun Context.font(bold: Boolean = false): Typeface =
    resources.getFont(if (bold) R.font.comic_bold else R.font.comic)

/** A crayon drawing used as a background, without its pixel size pushing the layout around. */
fun Context.crayon(res: Int): Drawable = object : BitmapDrawable(resources, BitmapFactory.decodeResource(resources, res)) {
    override fun getIntrinsicWidth() = -1
    override fun getIntrinsicHeight() = -1
    override fun getMinimumWidth() = 0
    override fun getMinimumHeight() = 0
}

fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

fun Context.rounded(color: Int, radius: Int = 24) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
}

fun Context.label(words: String, size: Float, color: Int = Style.TEXT) = TextView(this).apply {
    text = words
    textSize = size
    typeface = font()
    setTextColor(color)
}
