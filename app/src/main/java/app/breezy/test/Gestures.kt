package app.breezy.test

import kotlin.math.abs

/** Swipes on the home screen. Distances are in dp, time in milliseconds. */
object Gestures {
    enum class Swipe { UP, DOWN, LEFT, RIGHT }

    fun read(dx: Float, dy: Float, ms: Long): Swipe? {
        if (ms > 600) return null
        val across = abs(dx)
        val along = abs(dy)
        return when {
            across > 90 && across > along * 2 -> if (dx < 0) Swipe.LEFT else Swipe.RIGHT
            along > 70 && along > across * 2 -> if (dy < 0) Swipe.UP else Swipe.DOWN
            else -> null
        }
    }
}
