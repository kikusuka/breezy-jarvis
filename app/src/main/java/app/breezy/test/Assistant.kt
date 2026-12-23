package app.breezy.test

import android.content.Context

/** Obvious commands run instantly by the rules. Everything else goes to the brain. */
object Assistant {
    fun handle(context: Context, actions: Actions, said: String, reply: (String) -> Unit) {
        actions.answer(said)?.let { reply(it); return }
        val quick = parse(said)
        if (quick != Command.Unknown) {
            reply(actions.run(quick))
            return
        }
        if (!Brain.ready(context)) {
            reply("I don't know that one yet. Download my brain in the app to chat.")
            return
        }
        Brain.ask(context, said) { decision ->
            reply(when (decision) {
                is Decision.Act -> actions.run(decision.command) // the reply says what really happened
                is Decision.Say -> decision.text
            })
        }
    }
}
