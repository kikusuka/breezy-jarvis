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
    data class App(val steps: List<Step>) : Command
    data class Play(val query: String, val app: String) : Command
    object PhoneHealth : Command
    object FindPhone : Command
    object Briefing : Command
    object PaymentMode : Command
    data class Navigate(val place: String) : Command
    data class Search(val query: String) : Command
    data class Share(val text: String) : Command
    object FoundPhone : Command
    data class Remember(val text: String) : Command
    /** An empty query means everything. */
    data class Recall(val query: String) : Command
    data class Forget(val query: String) : Command
    /** direct is false when the model suggested it, so you still press call yourself. */
    data class Call(val name: String, val direct: Boolean = true) : Command
    data class Message(val name: String, val text: String) : Command
    /** weekday: 1 Sunday to 7 Saturday. daysAhead is used when no weekday was named. */
    data class Event(val title: String, val weekday: Int?, val daysAhead: Int, val hour: Int?, val minute: Int) : Command
    /** Something for the paired laptop, in your own words. */
    data class Laptop(val text: String) : Command
    /** Android lets no app shut another or wipe its cache, so these take you as far as allowed. */
    object Leave : Command
    data class ClearCache(val app: String) : Command
    object Unknown : Command
}

private fun has(text: String, pattern: String) = Regex("\\b($pattern)\\b").containsMatchIn(text)

private fun percentIn(text: String) =
    Regex("\\d+").find(text)?.value?.toIntOrNull()?.takeIf { it in 0..100 }

// The speech service often mishears the name, so accept the spellings seen in testing
private val wake = Regex("^(?:(?:hey|hi|hello|ok|okay) (?:breezy|breezie|breeze|bc|b c|abc|busy|rishi)|breezy|abc)\\b[,.!? ]*")
// "Hey, could you..." without her name
private val hey = Regex("^(?:hey|hi|ok|okay)[, ]+(?=(?:can|could|would|will) you |please |open )")
private val polite = Regex("^(?:(?:can|could|would|will) you |please )+")

private val lostPhone = Regex(
    "(?:(?:i(?:'ve| have)? )?(?:just )?(?:lost|misplaced)|i (?:can't|cant|cannot) find|where(?:'s| is| did i (?:put|keep|leave))|find|ring)" +
        " (?:my )?(?:mobile|phone|cell ?phone)(?: (?:or|and) (?:mobile|phone))?")
private val briefing = Regex(
    "good morning(?: breezy)?|brief me|(?:my )?(?:morning|daily) (?:briefing|brief)|what(?:'s| is) (?:on )?my day(?: today)?|what(?:'s| is) on today")
private val paying = Regex("payment mode|(?:i )?(?:want|need) to pay|turn off app control")
private val foundPhone = Regex("(?:i )?found (?:it|you|my (?:phone|mobile))|stop ringing")

private const val laptopWord = "(?:laptop|pc|computer)"

private fun forLaptop(asked: String): String? {
    Regex("^(.+?) (?:on|in) (?:my |the )?$laptopWord$").find(asked)?.let { return it.groupValues[1] }
    Regex("^(?:on (?:my |the )?$laptopWord[,:]? |$laptopWord[,:] )(.+)$").find(asked)?.let { return it.groupValues[1] }
    if (Regex("^how(?:'s| is) my $laptopWord(?: doing)?$").matches(asked)) return "how is my laptop"
    if (Regex("^(?:fix|diagnose|speed up) my $laptopWord$|^why is my $laptopWord (?:so )?slow$|^my $laptopWord is (?:so )?slow$").matches(asked)) return "fix my laptop"
    Regex("^(shut ?down|restart|lock) (?:my |the )?$laptopWord$").find(asked)?.let {
        return if (it.groupValues[1].startsWith("shut")) "shut down" else it.groupValues[1]
    }
    if (Regex("^turn off (?:my |the )?$laptopWord$").matches(asked)) return "shut down"
    return null
}

fun parse(input: String): Command {
    val asked = input.lowercase().replace('’', '\'').trim().trimEnd('.', '!', '?')
        .replaceFirst(wake, "").replaceFirst(hey, "").replaceFirst(polite, "").trim()
    if (lostPhone.matches(asked)) return Command.FindPhone
    if (briefing.matches(asked)) return Command.Briefing
    if (paying.matches(asked)) return Command.PaymentMode
    if (foundPhone.matches(asked)) return Command.FoundPhone
    forLaptop(asked)?.let { return Command.Laptop(it) }
    Regex("^(?:clear|delete|wipe|empty)(?: the| my)?(?: (.+?))? cache(?: of (.+))?$").find(asked)?.let {
        return Command.ClearCache(it.groupValues[1].ifEmpty { it.groupValues[2] })
    }
    if (Regex("^(?:close|exit|quit) (?!.*(?:call|alarm|timer)).+$|^go (?:to (?:the )?)?home(?: screen)?$").matches(asked)) return Command.Leave
    if (healthQuestion.containsMatchIn(input)) return Command.PhoneHealth
    parseMemory(input)?.let { return it }
    val heard = input.lowercase().replace('’', '\'')
        .replace("a.m.", "am").replace("p.m.", "pm").trim().trimEnd('.', '!', '?')
    val t = heard.replaceFirst(wake, "").replaceFirst(hey, "").replaceFirst(polite, "").replace(Regex("(?: (?:for me|please|right now|now))+$"), "")
    if (t.isEmpty() && heard.isNotEmpty()) return Command.Ask("Yes, I'm listening.")
    Regex("^(?:(?:open|launch) (youtube music|youtube|spotify) (?:and )?)?play (.+?)(?: (?:on|in) (youtube music|youtube|spotify))?$")
        .find(t)?.let {
            val app = it.groupValues[3].ifEmpty { it.groupValues[1] }.ifEmpty { "youtube" }
            return Command.Play(it.groupValues[2], app)
        }
    parseSteps(t, input)?.let { return Command.App(it) }
    Regex("^(?:navigate|directions|take me|drive me)(?: to)? (.+)$").find(t)?.let { return Command.Navigate(it.groupValues[1]) }
    Regex("^(?:google|search (?:the web |online |google )?for|web search) (.+)$").find(t)?.let {
        return Command.Search(it.groupValues[1])
    }
    Regex("^(?:send (?:a )?)?whatsapp(?: message)?(?: saying| that says)? (.+)$").find(t)?.let {
        return Command.Share(it.groupValues[1])
    }
    // Checked before the negation guard, so a message may contain "don't"
    Regex("^(?:send (?:a )?(?:message|text) to|message|text) (?:my )?(\\S+)(?: (?:that |saying )?(.+))?$").find(t)?.let {
        return Command.Message(it.groupValues[1], it.groupValues[2])
    }
    // Never act on a negated sentence
    if (has(t, "don't|dont|do not turn|never|mat (karo|kar|chalao|kholo|bajao)|do not (cut|end|hang|open|set)")) return Command.Unknown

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

    Regex("^(?:call|ring|dial|phone) (?:up )?(?:my )?(.+)$").find(t)?.let { return Command.Call(it.groupValues[1]) }
    parseEvent(t)?.let { return it }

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
        if (has(t, "up|increase|raise|high|higher|louder")) return Command.VolumeStep(true)
        if (has(t, "down|decrease|lower|reduce|low|quieter|softer")) return Command.VolumeStep(false)
    }
    Regex("^(?:please )?(?:open|launch) (?:the )?(.+?)(?: app)?$").find(t)?.let {
        return Command.Open(it.groupValues[1])
    }
    return Command.Unknown
}

/** One thing to do inside an app. */
sealed interface Step {
    data class Open(val app: String) : Step
    data class Tap(val label: String) : Step
    data class Type(val text: String) : Step
    data class Scroll(val down: Boolean) : Step
    object Back : Step
    data class Play(val query: String, val app: String) : Step
    object FirstVideo : Step
    object Home : Step
}

private const val VERBS = "tap|click|press|type|scroll|search|go back|go home"

private fun oneStep(t: String): List<Step>? {
    Regex("^(?:tap|click|press)(?: on)? (?:the )?(.+?)(?: button| icon| tab)?$").find(t)?.let {
        return listOf(Step.Tap(it.groupValues[1]))
    }
    Regex("^type (?:in )?(.+)$").find(t)?.let { return listOf(Step.Type(it.groupValues[1])) }
    Regex("^scroll(?: (down|up))?$").find(t)?.let { return listOf(Step.Scroll(it.groupValues[1] != "up")) }
    if (t == "go back") return listOf(Step.Back)
    if (t == "go home" || t == "go to the home screen") return listOf(Step.Home)
    return null
}

/** "tap search", "type hello", or a chain such as "open youtube and search for lo-fi". */
private fun parseSteps(t: String, original: String): List<Step>? {
    val parts = t.split(Regex("\\s*(?:,\\s*)?\\b(?:and then|then|and)\\s+(?=(?:$VERBS)\\b)"))
    val open = Regex("^(?:open|launch) (?:the )?(.+?)(?: app)?$").find(parts[0])
    val steps = mutableListOf<Step>()
    if (open != null) {
        if (parts.size == 1) return null // plain "open x" works as before
        steps.add(Step.Open(open.groupValues[1]))
    }
    for (part in parts.drop(if (open != null) 1 else 0)) {
        val search = Regex("^search (?:for )?(.+)$").find(part)
        if (search != null && steps.isNotEmpty()) {
            steps.add(Step.Tap("search"))
            steps.add(Step.Type(search.groupValues[1]))
        } else steps.addAll(oneStep(part) ?: return null)
    }
    // Type what was really said, with its capitals
    return steps.map { step ->
        if (step !is Step.Type) step else {
            val at = original.lowercase().indexOf(step.text)
            if (at < 0 || original.lowercase().length != original.length) step
            else Step.Type(original.substring(at, at + step.text.length))
        }
    }
}

private val days = listOf("sunday", "monday", "tuesday", "wednesday", "thursday", "friday", "saturday")

private fun parseEvent(t: String): Command? {
    val verb = Regex("^(?:add|schedule|create|put|book|remind me(?: to| about)?) (?:an? )?").find(t) ?: return null
    var rest = t.substring(verb.range.last + 1)
    val dayPattern = "\\b(?:on |next |this )?(today|tomorrow|${days.joinToString("|")})\\b"
    val day = Regex(dayPattern).find(rest)?.groupValues?.get(1)
    val time = Regex("\\bat (\\d{1,2})(?:[:. ](\\d{2}))?\\s*(am|pm)?\\b").find(rest)
    val calendarWords = has(t, "calendar|meeting|appointment|event|remind me")
    if (day == null && time == null && !calendarWords) return null

    var hour = time?.groupValues?.get(1)?.toInt()
    val minute = time?.groupValues?.get(2)?.toIntOrNull() ?: 0
    val half = time?.groupValues?.get(3).orEmpty()
    if (hour != null) {
        if (hour > 23 || minute > 59) return Command.Ask("What time is that?")
        // You check it before saving, so guess the likelier half of the day
        hour = when {
            half == "pm" -> hour % 12 + 12
            half == "am" -> hour % 12
            hour in 1..7 -> hour + 12
            else -> hour
        }
    }
    time?.let { rest = rest.replace(it.value, "") }
    rest = rest.replace(Regex(dayPattern), "")
        .replace(Regex("\\b(?:to|in|on) (?:my |the )?calendar\\b"), "")
        .replace(Regex("\\s+"), " ").trim()
    return Command.Event(
        rest.ifEmpty { "Reminder" }, day?.let { days.indexOf(it) + 1 }?.takeIf { it > 0 },
        if (day == "tomorrow") 1 else 0, hour, minute
    )
}

/** Which of the offered numbers was meant. Returns its index, or null. */
fun pickOption(input: String, labels: List<String>, numbers: List<String>): Int? {
    val t = input.lowercase()
    val choice = when {
        has(t, "third|3rd|3") -> 2
        has(t, "second|2nd|2|two") -> 1
        has(t, "first|1st|1|one") -> 0
        else -> null
    }
    if (choice != null && choice < numbers.size) return choice
    val byLabel = labels.indices.filter { has(t, Regex.escape(labels[it].lowercase())) }
    if (byLabel.size == 1) return byLabel[0]
    val typed = t.filter { it.isDigit() }
    if (typed.length >= 3) return numbers.indices.singleOrNull { numbers[it].filter { c -> c.isDigit() }.endsWith(typed) }
    return null
}

private val ones = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
    "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
private val tens = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")

/** Turns what the speech model writes ("Set it to thirty.") into what the rules expect. */
fun tidy(heard: String): String {
    var t = heard.trim()
        .replace(Regex("[!?,;]|\\.(?!\\d)"), " ")
        .replace(Regex("(\\d)\\.(\\d{2})"), "$1:$2")
        .replace(Regex("(?i)(\\d)(am|pm)\\b"), "$1 $2")
        .replace(Regex("(?i)\\bd ?and ?d\\b|\\bd n d\\b"), "dnd")
        .replace(Regex("\\s+"), " ").trim()
    val tensPattern = tens.joinToString("|")
    val units = ones.subList(1, 10).joinToString("|")
    t = Regex("(?i)\\b($tensPattern)(?:[ -]($units))?\\b").replace(t) { m ->
        val ten = (tens.indexOf(m.groupValues[1].lowercase()) + 2) * 10
        (ten + ones.indexOf(m.groupValues[2].lowercase()).coerceAtLeast(0)).toString()
    }
    // "one" is left alone on its own, so "the second one" still reads naturally
    t = Regex("(?i)\\b(${ones.drop(2).reversed().joinToString("|")})\\b").replace(t) {
        ones.indexOf(it.value.lowercase()).toString()
    }
    // "7 30 a m" means 7:30 am
    t = t.replace(Regex("(?i)\\b([ap]) m\\b"), "$1m")
        .replace(Regex("(?i)\\b(\\d{1,2}) (\\d{2}) ?(am|pm)\\b"), "$1:$2 $3")
    return t.replace(Regex("(?i)\\bhundred percent\\b|\\ba hundred\\b|\\bone hundred\\b"), "100")
}

private val smallWords = setOf("my", "the", "a", "an", "is", "are", "was", "of", "in", "on", "at", "to", "i", "me",
    "it", "that", "did", "do", "about", "and", "for")

private fun keywords(text: String) = text.lowercase().replace("'s", "").split(Regex("[^\\p{L}\\p{N}]+"))
    .filter { it.isNotEmpty() && it !in smallWords }.map { if (it.length > 3) it.removeSuffix("s") else it }.toSet()

/** The saved notes that share the most words with the question, newest first. */
fun findMemories(query: String, notes: List<String>): List<String> {
    val wanted = keywords(query)
    if (wanted.isEmpty()) return emptyList()
    val scored = notes.asReversed().map { note -> note to keywords(note).count { it in wanted } }
    val best = scored.maxOfOrNull { it.second } ?: 0
    // At least half of what was asked about has to be in the note
    return if (best == 0 || best * 2 < wanted.size) emptyList() else scored.filter { it.second == best }.map { it.first }
}

/** Passwords, codes and card numbers are never stored. */
fun tooSecret(text: String) =
    Regex("(?i)\\b(password|passcode|pin|otp|cvv)\\b").containsMatchIn(text) || text.count { it.isDigit() } >= 12

private fun parseMemory(input: String): Command? {
    val said = input.trim().trimEnd('.', '!', '?')
        .replace(Regex("(?i)^(?:(?:hey|hi|ok|okay) (?:breezy|breezie|breeze)|breezy)\\b[,.!? ]*"), "")
        .replace(Regex("(?i)^(?:please |can you |could you )"), "")
    fun first(pattern: String) = Regex(pattern, RegexOption.IGNORE_CASE).find(said)
    first("^(?:remember|make a note|note down)(?: that)? (.+)$")?.let { return Command.Remember(it.groupValues[1]) }
    first("^forget (?:about |what i said about )?(.+)$")?.let {
        val what = it.groupValues[1]
        if (what.lowercase() !in setOf("it", "that", "this")) return Command.Forget(what)
    }
    first("^what do you remember(?: about (.+))?$")?.let { return Command.Recall(it.groupValues[1]) }
    first("^(?:what did i (?:say|tell you) about|where did i (?:keep|put|leave)) (.+)$")?.let {
        return Command.Recall(it.groupValues[1])
    }
    first("^(?:where|when|what|who)(?:'s| is| are) (my .+)$")?.let { return Command.Recall(it.groupValues[1]) }
    return null
}

private val healthQuestion = Regex("(?i)\\b(phone health|health of (?:my|the) phone|phone status|system status|status report|diagnostics)\\b|" +
    "\\bhow(?:'s| is) (?:my|the) (?:phone|battery)\\b|\\b(?:what's|what is|how much|check)(?: is)? (?:my |the )?(?:battery|storage|ram)\\b")
