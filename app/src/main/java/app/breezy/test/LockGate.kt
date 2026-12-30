package app.breezy.test

/** What a locked phone will do for whoever is talking to it: help you find it, and nothing else. */
object LockGate {
    fun allows(command: Command) = command == Command.FindPhone || command == Command.FoundPhone
}
