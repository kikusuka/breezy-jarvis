package app.breezy.test

sealed interface Command {
    data class Torch(val on: Boolean) : Command
    data class Volume(val percent: Int) : Command
    data class Dnd(val on: Boolean) : Command
    object Unknown : Command
}

private fun has(text: String, pattern: String) = Regex("\\b($pattern)\\b").containsMatchIn(text)

fun parse(input: String): Command {
    val t = input.lowercase().trim()
    // Never act on a negated sentence
    if (has(t, "don't|dont|do not turn|never")) return Command.Unknown

    val on = has(t, "on|enable|start")
    val off = has(t, "off|disable|stop")
    val state: Boolean? = if (on == off) null else on

    if (has(t, "torch|flashlight|flash light")) {
        return state?.let { Command.Torch(it) } ?: Command.Unknown
    }
    if (has(t, "dnd|do not disturb")) {
        return state?.let { Command.Dnd(it) } ?: Command.Unknown
    }
    if (has(t, "volume")) {
        val n = Regex("\\d+").find(t)?.value?.toIntOrNull()
        if (n != null && n in 0..100) return Command.Volume(n)
        if (has(t, "mute")) return Command.Volume(0)
    }
    return Command.Unknown
}
