package app.breezy.test

import org.json.JSONObject

sealed interface Decision {
    data class Act(val command: Command) : Decision
    data class Say(val text: String) : Decision
}

private val claimsDone = Regex(
    "\\b(done|turned|turning|switched|set|opened|opening|started|ended|enabled|disabled|muted|dimmed|raised|lowered)\\b",
    RegexOption.IGNORE_CASE
)

private val ownClaim = Regex("^(done|okay, done)\\b|\\bI(?:'ve| have)? (turned|switched|set|opened|started|ended|enabled|disabled|muted|sent|called)\\b",
    RegexOption.IGNORE_CASE)

private val phoneTopics = Regex(
    "\\b(torch|flashlight|volume|brightness|alarm|timer|dnd|do not disturb|call|wi-?fi|bluetooth)\\b",
    RegexOption.IGNORE_CASE
)

/**
 * Chat text is only trusted when it does not pretend that something was done.
 * Without JSON (strict), it also must not talk about phone controls at all.
 */
private fun chatOnly(text: String, strict: Boolean = false): String {
    // The small model sometimes writes a line break as two characters, or quotes itself
    val t = text.replace("\\n", " ").trim().removeSurrounding("\"").trim().take(220)
    return when {
        t.isEmpty() -> "Okay."
        (claimsDone.containsMatchIn(t) && (phoneTopics.containsMatchIn(t) || ownClaim.containsMatchIn(t))) || (strict && phoneTopics.containsMatchIn(t)) ->
            "I'm not sure how to do that yet."
        else -> t
    }
}

private fun number(json: JSONObject, key: String): Int? =
    (json.opt(key) as? Number)?.toInt() ?: json.optString(key).trim().toIntOrNull()

/**
 * The model only suggests. This is the safety net: known actions only, sane values only,
 * never on a negated sentence, and never a risky action like ending a call.
 */
fun decide(said: String, output: String): Decision {
    val start = output.indexOf('{')
    val end = output.lastIndexOf('}')
    if (start < 0) return Decision.Say(chatOnly(output, strict = true))
    if (end <= start) return Decision.Say("Sorry, I didn't get that.")
    val json = try {
        JSONObject(output.substring(start, end + 1))
    } catch (e: Exception) {
        return Decision.Say("Sorry, I didn't get that.")
    }
    val action = json.optString("action").lowercase().trim()
    if (action.isEmpty() || action == "none") return Decision.Say(chatOnly(json.optString("say")))

    val negated = Regex("\\b(don't|dont|do not|never)\\b", RegexOption.IGNORE_CASE).containsMatchIn(said)
    if (negated) return Decision.Say("Okay, I won't.")

    val command: Command? = when (action) {
        "torch" -> (json.opt("on") as? Boolean)?.let { Command.Torch(it) }
        "dnd" -> (json.opt("on") as? Boolean)?.let { Command.Dnd(it) }
        "volume_step" -> (json.opt("up") as? Boolean)?.let { Command.VolumeStep(it) }
        "volume" -> number(json, "percent")?.takeIf { it in 0..100 }?.let { Command.Volume(it) }
        "brightness" -> number(json, "percent")?.takeIf { it in 0..100 }?.let { Command.Brightness(it) }
        "timer" -> number(json, "seconds")?.takeIf { it in 1..86400 }?.let { Command.Timer(it) }
        "alarm" -> {
            val hour = number(json, "hour")
            val minute = number(json, "minute") ?: 0
            if (hour != null && hour in 0..23 && minute in 0..59) Command.Alarm(hour, minute) else null
        }
        // The name has to be one you actually said
        "call" -> json.optString("name").trim().lowercase()
            .takeIf { it.isNotEmpty() && said.lowercase().contains(it) }?.let { Command.Call(it, direct = false) }
        "message" -> json.optString("name").trim().lowercase()
            .takeIf { it.isNotEmpty() && said.lowercase().contains(it) }
            ?.let { Command.Message(it, json.optString("text").trim()) }
        "open" -> json.optString("app").trim().takeIf { it.length in 1..40 }?.let { Command.Open(it.lowercase()) }
        else -> null // anything else, including ending calls, is refused
    }
    return if (command != null) Decision.Act(command)
    else Decision.Say("I wasn't sure what to do. Can you say that again?")
}
