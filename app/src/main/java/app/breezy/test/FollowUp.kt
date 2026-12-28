package app.breezy.test

/** "Make it louder", "turn it off", "call him": words that only make sense after what you just did. */
object FollowUp {
    private var last: Command? = null
    private var at = 0L

    fun remember(command: Command, now: Long = System.currentTimeMillis()) {
        last = command
        at = now
    }

    fun clear() { last = null }

    /** The full command those words stand for, or null if they mean nothing on their own. */
    fun resolve(said: String, now: Long = System.currentTimeMillis()): Command? {
        val before = last ?: return null
        if (now - at > 2 * 60 * 1000) return null
        val t = said.lowercase().trim().trimEnd('.', '!', '?')
            .replaceFirst(Regex("^(?:(?:hey )?breezy[,.]? |and |now |then |okay |ok )+"), "")
            .replaceFirst(Regex("^(?:can you |please )+"), "").removeSuffix(" please")
        val louder = Regex("(?:make it |a bit |even )?(?:louder|more)").matches(t)
        val quieter = Regex("(?:make it |a bit |even )?(?:quieter|softer|less)").matches(t)
        val on = Regex("(?:turn |switch )?(?:it |that )?(?:back )?on(?: again)?").matches(t)
        val off = Regex("(?:turn |switch )?(?:it |that )?off(?: again)?").matches(t)

        // Still talking about the laptop: only harmless sound and music words carry over
        if (before is Command.Laptop) {
            val word = when {
                louder -> "volume up"
                quieter -> "volume down"
                Regex("(?:pause|resume|mute|stop|play)(?: it| that)?|next(?: one| song)?|previous").matches(t) ->
                    t.removeSuffix(" it").removeSuffix(" that").removeSuffix(" one")
                else -> return null
            }
            return Command.Laptop(word)
        }
        if (louder || quieter) {
            return if (before is Command.Volume || before is Command.VolumeStep || before is Command.Play) Command.VolumeStep(louder) else null
        }
        if (on || off) return when (before) {
            is Command.Torch -> Command.Torch(on)
            is Command.Dnd -> Command.Dnd(on)
            else -> null
        }
        val person = when (before) {
            is Command.Call -> before.name
            is Command.Message -> before.name
            else -> return null
        }
        if (Regex("call (?:him|her|them)(?: back| again)?").matches(t)) return Command.Call(person)
        Regex("(?:message|text) (?:him|her|them)(?: (?:that |saying )?(.+))?").matchEntire(t)?.let {
            return Command.Message(person, it.groupValues[1])
        }
        return null
    }
}
