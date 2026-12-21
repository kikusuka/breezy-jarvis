package app.breezy.test

sealed interface Command {
    data class Torch(val on: Boolean) : Command
    data class Volume(val percent: Int) : Command
    data class VolumeStep(val up: Boolean) : Command
    data class Dnd(val on: Boolean) : Command
    data class Brightness(val percent: Int) : Command
    data class Alarm(val hour: Int, val minute: Int) : Command
    data class Timer(val seconds: Int) : Command
    data class Open(val app: String) : Command
    data class Ask(val question: String) : Command
    object EndCall : Command
    object Unknown : Command
}

private fun has(text: String, pattern: String) = Regex("\\b($pattern)\\b").containsMatchIn(text)

private fun percentIn(text: String) =
    Regex("\\d+").find(text)?.value?.toIntOrNull()?.takeIf { it in 0..100 }

// The speech service often mishears the name, so accept the spellings seen in testing
private val wake = Regex("^(?:(?:hey|hi|hello|ok|okay) (?:breezy|breezie|breeze|bc|b c|abc|busy|rishi)|breezy|abc)\\b[, ]*")
private val polite = Regex("^(?:(?:can|could|would|will) you |please )+")

fun parse(input: String): Command {
    val heard = input.lowercase().replace('’', '\'')
        .replace("a.m.", "am").replace("p.m.", "pm").trim().trimEnd('.', '!', '?')
    val t = heard.replaceFirst(wake, "").replaceFirst(polite, "").replace(Regex("(?: (?:for me|please|right now|now))+$"), "")
    if (t.isEmpty() && heard.isNotEmpty()) return Command.Ask("Yes, I'm listening.")
    // Never act on a negated sentence
    if (has(t, "don't|dont|do not turn|never|do not (cut|end|hang|open|set)")) return Command.Unknown

    if (has(t, "(cut|end|disconnect) (the |this )?call|hang up")) return Command.EndCall

    if (has(t, "timer|time for|time of")) {
        val seconds = Regex("(\\d+)\\s*(hour|minute|min|second|sec)").findAll(t).sumOf {
            val unit = it.groupValues[2]
            val size = if (unit == "hour") 3600 else if (unit.startsWith("min")) 60 else 1
            (it.groupValues[1].toIntOrNull() ?: 0).coerceAtMost(100000) * size
        }
        return if (seconds in 1..86400) Command.Timer(seconds)
        else Command.Ask("How long? Say something like: timer 5 minutes.")
    }
    if (has(t, "alarm|wake me")) {
        val m = Regex("\\b(\\d{1,2})(?:[:. ](\\d{2}))?\\s*(am|pm)?\\b").find(t)
            ?: return Command.Ask("What time? Say something like: alarm 7:30 am.")
        var hour = m.groupValues[1].toInt()
        val minute = m.groupValues[2].toIntOrNull() ?: 0
        val half = m.groupValues[3]
        if (minute > 59 || hour > 23 || (half != "" && hour !in 1..12)) return Command.Unknown
        if (half == "" && hour in 1..12) return Command.Ask("AM or PM? Say the alarm again with it.")
        if (half != "") hour = hour % 12 + if (half == "pm") 12 else 0
        return Command.Alarm(hour, minute)
    }

    val on = has(t, "on|enable|start")
    val off = has(t, "off|disable|stop|turn of")
    val state: Boolean? = if (on == off) null else on

    if (has(t, "torch|flashlight|flash light")) {
        // The speech service often hears "on the torch" as "open the torch"
        if (state == null && has(t, "open")) return Command.Torch(true)
        return state?.let { Command.Torch(it) }
            ?: Command.Ask("Torch on or off? Say it with on or off.")
    }
    if (has(t, "too dark")) return Command.Torch(true)
    if (has(t, "dnd|dna mode|do not disturb")) {
        return state?.let { Command.Dnd(it) } ?: Command.Unknown
    }
    if (has(t, "brightness")) {
        return percentIn(t)?.let { Command.Brightness(it) }
            ?: Command.Ask("How bright? Say something like: brightness 50.")
    }
    if (has(t, "too loud")) return Command.VolumeStep(false)
    if (has(t, "too quiet|too low|can't hear")) return Command.VolumeStep(true)
    if (has(t, "mute")) return Command.Volume(0)
    if (has(t, "volume|voice|sound")) {
        if (has(t, "full|max|maximum")) return Command.Volume(100)
        if (has(t, "half")) return Command.Volume(50)
        percentIn(t)?.let { return Command.Volume(it) }
        if (has(t, "up|increase|raise")) return Command.VolumeStep(true)
        if (has(t, "down|decrease|lower|reduce")) return Command.VolumeStep(false)
    }
    Regex("^(?:please )?(?:open|launch) (?:the )?(.+?)(?: app)?$").find(t)?.let {
        return Command.Open(it.groupValues[1])
    }
    return Command.Unknown
}
