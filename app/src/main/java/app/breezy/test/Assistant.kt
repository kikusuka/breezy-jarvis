package app.breezy.test

import android.app.KeyguardManager
import android.content.Context

/** Obvious commands run instantly by the rules. Everything else goes to the brain. */
object Assistant {
    private fun name(command: Command) = command.toString().substringBefore('(').substringAfterLast('.').substringBefore('@')

    fun handle(context: Context, actions: Actions, said: String, reply: (String) -> Unit) {
        // Nothing else gets through a locked phone, not even to the AI
        if (context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            val command = parse(said)
            val words = if (LockGate.allows(command)) actions.run(command) else "Unlock your phone first."
            Journal.add(context, "LOCKED", "$said -> $words")
            reply(words)
            return
        }
        History.said(context, said, true)
        Trail.start("Heard: $said")
        val answer: (String) -> Unit = { words ->
            History.said(context, words, false)
            reply(words)
        }
        fun act(command: Command) {
            Trail.add("Doing: ${name(command)}")
            val result = actions.run(command)
            if (command !is Command.Ask && command != Command.Unknown) {
                History.acted(context, "${name(command)}: $result")
            }
            Trail.add(result)
            answer(result)
        }
        Timing.brain = 0
        val used: (String) -> Unit = { result ->
            History.acted(context, "Used an app: $result")
            Trail.add(result)
            answer(result)
        }
        // "Make it louder" and friends stand for a full command
        val followed = FollowUp.resolve(said)
        // Laptop requests go first, so the phone never does them to itself
        ((followed ?: parse(said)) as? Command.Laptop)?.let {
            FollowUp.remember(it)
            Trail.add("Asking your laptop")
            Link.send(context, it.text) { words ->
                History.acted(context, "Laptop: ${it.text}")
                Trail.add(words)
                answer(words)
            }
            return
        }
        (CallRules.answer(context, said) ?: Routines.answer(context, said))?.let {
            Trail.add(it)
            answer(it)
            return
        }
        if (Agent.answer(said, answer)) return
        if (followed != null) {
            FollowUp.remember(followed)
            act(followed)
            return
        }
        if (Hands.answer(context, actions, said, used)) return
        actions.answer(said)?.let {
            History.acted(context, "Number choice: $it")
            Trail.add(it)
            answer(it)
            return
        }
        val quick = parse(said)
        if (quick != Command.Unknown) FollowUp.remember(quick) else FollowUp.clear()
        if (quick is Command.App) {
            Hands.run(context, actions, quick.steps, used)
            return
        }
        if (quick is Command.Play && quick.app == "youtube" && HandsService.instance != null) {
            Hands.run(context, actions, listOf(Step.Play(quick.query, quick.app), Step.FirstVideo), used)
            return
        }
        if (quick != Command.Unknown) {
            act(quick)
            return
        }
        if (Agent.ready(context)) {
            Trail.add("Working it out with your AI")
            Agent.run(context, actions, said) { words ->
                Trail.add(words)
                answer(words)
            }
            return
        }
        val cloud = Cloud.on(context)
        if (!cloud && !Brain.ready(context)) {
            answer("I don't know that one yet. Download my brain or add your AI key in the app.")
            return
        }
        Trail.add(if (cloud) "Thinking with your AI" else "Thinking on this phone")
        val began = System.currentTimeMillis()
        val finish: (Decision) -> Unit = { decision ->
            Timing.brain = System.currentTimeMillis() - began
            when (decision) {
                is Decision.Act -> act(decision.command) // the reply says what really happened
                is Decision.Say -> {
                    Trail.add("Answered")
                    answer(decision.text)
                }
            }
        }
        if (cloud) Cloud.ask(context, said, finish) else Brain.ask(context, said, finish)
    }
}
