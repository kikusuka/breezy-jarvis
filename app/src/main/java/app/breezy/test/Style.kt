package app.breezy.test

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.widget.TextView

/** Breezy's look in one place. */
object Style {
    const val BG = 0xFF0B1020.toInt()
    const val SURFACE = 0xFF151C30.toInt()
    const val TEAL = 0xFF6EDCE2.toInt()
    const val BLUE = 0xFF52A9D8.toInt()
    const val TEXT = 0xFFE8F0F8.toInt()
    const val MUTED = 0xFF8A97AD.toInt()
}

fun Context.dp(value: Int) = (value * resources.displayMetrics.density).toInt()

fun Context.rounded(color: Int, radius: Int = 24) = GradientDrawable().apply {
    setColor(color)
    cornerRadius = dp(radius).toFloat()
}

fun Context.label(words: String, size: Float, color: Int = Style.TEXT) = TextView(this).apply {
    text = words
    textSize = size
    setTextColor(color)
}
