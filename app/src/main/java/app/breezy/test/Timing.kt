package app.breezy.test

/** How long each part took last time, so we fix the slow one instead of guessing. */
object Timing {
    @Volatile var ears = 0L
    @Volatile var brain = 0L
    @Volatile var voice = 0L

    private fun s(ms: Long) = if (ms == 0L) "-" else "%.1fs".format(ms / 1000.0)
    fun summary() = "Hearing ${s(ears)}, thinking ${s(brain)}, voice ${s(voice)}"
}
