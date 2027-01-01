package app.breezy.test

/** What a locked phone will do for whoever is talking to it: help you find it, and nothing else.
 *  Stopping the ring needs an unlock, so whoever picks it up cannot silence it by talking. */
object LockGate {
    fun allows(command: Command) = command == Command.FindPhone
}
