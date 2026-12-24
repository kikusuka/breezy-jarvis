package app.breezy.test

import android.content.Context

/** Obvious commands run instantly by the rules. Everything else goes to the brain. */
object Assistant {
    fun handle(context: Context, actions: Actions, said: String, reply: (String) -> Unit) {
        Timing.brain = 0
        actions.answer(said)?.let { reply(it); return }
        val quick = parse(said)
        if (quick != Command.Unknown) {
            reply(actions.run(quick))
            return
        }
        val cloud = Cloud.on(context)
        if (!cloud && !Brain.ready(context)) {
            reply("I don't know that one yet. Download my brain or add your AI key in the app.")
            return
        }
        val began = System.currentTimeMillis()
        val finish: (Decision) -> Unit = { decision ->
            Timing.brain = System.currentTimeMillis() - began
            reply(when (decision) {
                is Decision.Act -> actions.run(decision.command) // the reply says what really happened
                is Decision.Say -> decision.text
            })
        }
        if (cloud) Cloud.ask(context, said, finish) else Brain.ask(context, said, finish)
    }
}
