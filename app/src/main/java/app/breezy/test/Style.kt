package app.breezy.test

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.widget.TextView

/** Breezy's look in one place. */
object Style {
    const val BG = 0xFF172440.toInt()
    const val SURFACE = 0xFF233559.toInt()
    const val TEAL = 0xFF8CC8F0.toInt()
    const val BLUE = 0xFF72A9EA.toInt()
    const val TEXT = 0xFFF3ECE0.toInt()
    const val MUTED = 0xFF9FB0CF.toInt()
}

private var faces: Pair<Typeface, Typeface>? = null
fun Context.font(bold: Boolean = false): Typeface {
    val f = faces ?: Pair(
        Typeface.createFromAsset(assets, "font/ComicRelief-Regular.ttf"),
        Typeface.createFromAsset(assets, "font/ComicRelief-Bold.ttf")
    ).also { faces = it }
    return if (bold) f.second else f.first
}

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
