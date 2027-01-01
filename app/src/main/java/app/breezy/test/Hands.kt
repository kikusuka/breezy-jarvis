package app.breezy.test

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Uses other apps for you: tap, type, scroll. It only does the steps in your own sentence.
 * Nothing written on a screen is ever treated as a command.
 */
class HandsService : AccessibilityService() {
    override fun onServiceConnected() { instance = this }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() = Hands.cancel()
    private var stop: View? = null

    /** A stop button that stays on top while a task runs. Null removes it. */
    fun showStop(onStop: (() -> Unit)?) {
        val windows = getSystemService(WindowManager::class.java)
        stop?.let { windows.removeView(it) }
        stop = null
        if (onStop == null) return
        val button = label("\u25A0  stop Breezy", 15f, Style.INK).apply {
            background = rounded(0xFFF2A7B0.toInt(), 24)
            setPadding(dp(18), dp(10), dp(18), dp(10))
            setOnClickListener { onStop() }
        }
        val place = WindowManager.LayoutParams(-2, -2, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT)
        place.gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
        place.y = dp(40)
        windows.addView(button, place)
        stop = button
    }

    override fun onDestroy() {
        showStop(null)
        instance = null
        super.onDestroy()
    }

    companion object {
        var instance: HandsService? = null
            private set
    }
}

object Hands {
    private class Waiting(val step: Step.Tap, val rest: List<Step>, val app: String, val label: String, val at: Long)

    private val main = Handler(Looper.getMainLooper())
    private var waiting: Waiting? = null
    private var turn = 0

    fun cancel() {
        turn++
        waiting = null
        main.removeCallbacksAndMessages(null)
    }

    /** A yes or no to "should I?". Returns false if this sentence is about something else. */
    fun answer(context: Context, actions: Actions, said: String, done: (String) -> Unit): Boolean {
        val asked = waiting ?: return false
        waiting = null
        val words = said.lowercase().trim().trimEnd('.', '!')
        if (SystemClock.elapsedRealtime() - asked.at > 60_000) return false
        if (Regex("(yes|yeah|yep|yes do it|do it|confirm|go ahead)( please| breezy)?").matches(words)) {
            step(context, actions, listOf<Step>(asked.step) + asked.rest, ++turn, 0, asked, done)
            return true
        }
        if (Regex("(no|nope|cancel|stop|don't|dont)( thanks| breezy)?").matches(words)) {
            done("Okay, I left it.")
            return true
        }
        return false
    }

    fun run(context: Context, actions: Actions, steps: List<Step>, done: (String) -> Unit) {
        cancel()
        step(context, actions, steps, turn, 0, null, done)
    }

    private fun step(
        context: Context, actions: Actions, steps: List<Step>, mine: Int, tries: Int,
        approved: Waiting?, done: (String) -> Unit
    ) {
        if (mine != turn) return
        val now = steps.firstOrNull() ?: return done("Done.")
        fun next(wait: Long, yes: Waiting? = null) {
            if (steps.size == 1) done(finished(now))
            else main.postDelayed({ step(context, actions, steps.drop(1), mine, 0, yes, done) }, wait)
        }
        fun again(otherwise: String) {
            if (tries >= 6) done(otherwise)
            else main.postDelayed({ step(context, actions, steps, mine, tries + 1, approved, done) }, 700)
        }

        if (now is Step.Open) {
            val result = actions.run(Command.Open(now.app))
            if (!result.startsWith("Opening") || steps.size == 1) return done(result)
            Trail.add(result)
            main.postDelayed({ step(context, actions, steps.drop(1), mine, 0, null, done) }, 2500)
            return
        }

        if (now is Step.Play) {
            val result = actions.run(Command.Play(now.query, now.app))
            if (!result.startsWith("Opening") || steps.size == 1) return done(result)
            Trail.add(result)
            main.postDelayed({ step(context, actions, steps.drop(1), mine, 0, null, done) }, 3000)
            return
        }

        val service = HandsService.instance
            ?: return done(
                if (context.resources.getBoolean(R.bool.app_control)) "Turn on \"Use apps for me\" in my settings first."
                else "This version can't use other apps. That needs Breezy Assistant Canary.")
        if (now is Step.Back || now is Step.Home) {
            service.performGlobalAction(
                if (now is Step.Back) AccessibilityService.GLOBAL_ACTION_BACK else AccessibilityService.GLOBAL_ACTION_HOME)
            return next(900)
        }

        val screen = screen(service) ?: return again("Open the app first, or say: open an app and tap something.")
        val app = screen.packageName?.toString().orEmpty()
        if (Safety.blocked(app, appName(context, app))) return done("I don't touch money, password or system apps.")
        val nodes = all(screen)
        if (nodes.any { it.isPassword } || Safety.sensitiveScreen(nodes.joinToString(" ") { words(it) })) {
            return done("This looks like a password or payment screen, so it's all yours.")
        }

        when (now) {
            Step.FirstVideo -> {
                // Only ever inside YouTube, and never an advert
                if (app != "com.google.android.youtube") return again("Here are the results. Tap the one you want.")
                val video = nodes.firstOrNull {
                    val about = it.contentDescription?.toString().orEmpty()
                    it.isVisibleToUser && about.contains("play video", true) && !about.contains("sponsored", true)
                } ?: return again("Here are the results. Tap the one you want.")
                val button = clickable(video) ?: return done("Here are the results. Tap the one you want.")
                if (!button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return done("The tap didn't work.")
                next(500)
            }
            is Step.Tap -> {
                val target = find(nodes, now.label) ?: return again("I can't see \"${now.label}\" here.")
                val button = clickable(target) ?: return done("I can't tap \"${now.label}\".")
                // Judge the button by everything written on it, not only by the word you used
                val label = (all(button).joinToString(" ") { words(it) } + " " + words(target)).trim().take(200)
                val agreed = approved != null && approved.app == app && approved.label == label
                if (!agreed && (Safety.needsYes(label) || (now.label.isNotBlank() && Safety.needsYes(now.label)))) {
                    waiting = Waiting(now, steps.drop(1), app, label, SystemClock.elapsedRealtime())
                    return done("Should I tap \"${now.label}\"? Say yes or no.")
                }
                Trail.add("Tapping ${now.label}")
                if (!button.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return done("The tap didn't work.")
                next(1500)
            }
            is Step.Type -> {
                if (tooSecret(now.text)) return done("I don't type passwords or codes.")
                val boxes = nodes.filter { it.isEditable && it.isVisibleToUser }
                val box = boxes.firstOrNull { it.isFocused } ?: boxes.firstOrNull()
                    ?: return again("I can't find a box to type in.")
                Trail.add("Typing")
                val value = Bundle().apply {
                    putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, now.text)
                }
                if (!box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, value)) return done("I couldn't type there.")
                next(1200)
            }
            is Step.Scroll -> {
                val list = nodes.firstOrNull { it.isScrollable && it.isVisibleToUser }
                    ?: return again("There's nothing to scroll here.")
                list.performAction(
                    if (now.down) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
                    else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
                next(900)
            }
            else -> done("I can't do that yet.")
        }
    }

    private fun finished(step: Step) = when (step) {
        is Step.Tap -> "Tapped ${step.label}."
        is Step.Type -> "Typed it. I haven't sent anything."
        is Step.Scroll -> "Scrolled."
        Step.Back -> "Went back."
        Step.Home -> "You're home."
        Step.FirstVideo -> "Playing it."
        is Step.Play -> "Done."
        is Step.Open -> "Done."
    }

    /** The app you're looking at. Breezy's own windows don't count. */
    internal fun screen(service: HandsService): AccessibilityNodeInfo? =
        // A locked screen ends any app task
        if (service.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked) null else service.windows
        .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        .sortedByDescending { it.layer }
        .mapNotNull { it.root }
        .firstOrNull()
        ?.takeIf { it.packageName?.toString() != service.packageName }

    internal fun appName(context: Context, packageName: String): String = try {
        context.packageManager.let { it.getApplicationLabel(it.getApplicationInfo(packageName, 0)).toString() }
    } catch (e: Exception) { "" }

    internal fun all(root: AccessibilityNodeInfo): List<AccessibilityNodeInfo> {
        val found = mutableListOf<AccessibilityNodeInfo>()
        val queue = ArrayDeque(listOf(root))
        while (queue.isNotEmpty() && found.size < 1500) {
            val node = queue.removeFirst()
            found.add(node)
            for (i in 0 until node.childCount) node.getChild(i)?.let { queue.add(it) }
        }
        return found
    }

    internal fun words(node: AccessibilityNodeInfo) =
        listOfNotNull(node.text, node.contentDescription, node.hintText).joinToString(" ")

    private fun find(nodes: List<AccessibilityNodeInfo>, label: String): AccessibilityNodeInfo? {
        val seen = nodes.filter { it.isVisibleToUser }
        fun texts(n: AccessibilityNodeInfo) = listOfNotNull(n.text, n.contentDescription, n.hintText).map { it.toString() }
        val whole = Regex("(?<![\\p{L}\\p{N}])${Regex.escape(label)}(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
        return seen.firstOrNull { n -> texts(n).any { it.equals(label, true) } }
            ?: seen.firstOrNull { n -> texts(n).any { whole.containsMatchIn(it) } }
    }

    internal fun clickable(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node
        repeat(6) {
            val n = current ?: return null
            if (n.isClickable) return n
            current = n.parent
        }
        return null
    }
}
