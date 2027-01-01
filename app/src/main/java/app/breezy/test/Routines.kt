package app.breezy.test

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.util.Calendar

/** Things you asked for every day. Only your own words make one, and only harmless actions are allowed. */
object Routines {
    data class Routine(val hour: Int, val minute: Int, val words: String)
    sealed interface Request {
        data class Add(val routine: Routine) : Request
        data class Problem(val why: String) : Request
        object ListThem : Request
        object Clear : Request
    }

    private const val EVERY = "(?:every ?day|daily|every night|every morning|every evening)"
    private const val AT = "at (\\d{1,2})(?:[:.](\\d{2}))? ?(am|pm|a\\.m|p\\.m)?"

    fun allowed(command: Command) = command is Command.Volume || command is Command.VolumeStep ||
        command is Command.Torch || command is Command.Dnd || command is Command.Brightness

    fun read(input: String): Request? {
        val said = input.lowercase().trim().trimEnd('.', '!', '?').replace(Regex("^(?:hey )?breezy[, ]*"), "")
        if (Regex("^(?:what are |show |list )?(?:my )?routines$").matches(said)) return Request.ListThem
        if (Regex("^(?:delete|remove|stop|clear|cancel) (?:all )?(?:my |the )?routines$").matches(said)) return Request.Clear
        val every = Regex("\\b$EVERY\\b").find(said) ?: return null
        val at = Regex("\\b$AT(?![a-z0-9])").find(said) ?: return null
        var hour = at.groupValues[1].toInt()
        val minute = at.groupValues[2].ifEmpty { "0" }.toInt()
        var half = at.groupValues[3].replace(".", "")
        if (half.isEmpty() && every.value == "every morning") half = "am"
        if (half.isEmpty() && (every.value == "every night" || every.value == "every evening")) half = "pm"
        if (hour > 23 || minute > 59 || (half.isNotEmpty() && hour !in 1..12)) return Request.Problem("That time doesn't look right.")
        if (half.isEmpty() && hour in 1..12) return Request.Problem("AM or PM? Say it again with that.")
        if (half.isNotEmpty()) hour = hour % 12 + if (half == "pm") 12 else 0
        val words = said.replace(at.value, " ").replace(every.value, " ").replace(Regex("\\s+"), " ").trim().trim(',').trim()
        if (!allowed(parse(words))) return Request.Problem("Daily routines can change volume, torch, do not disturb or brightness.")
        return Request.Add(Routine(hour, minute, words))
    }

    private fun prefs(context: Context) = context.getSharedPreferences("routines", Context.MODE_PRIVATE)

    fun all(context: Context) = prefs(context).getString("list", "")!!.lines().mapNotNull { line ->
        val p = line.split("|", limit = 3)
        if (p.size == 3) Routine(p[0].toInt(), p[1].toInt(), p[2]) else null
    }

    private fun save(context: Context, list: List<Routine>) =
        prefs(context).edit().putString("list", list.joinToString("\n") { "${it.hour}|${it.minute}|${it.words}" }).apply()

    private fun intent(context: Context, index: Int) = PendingIntent.getBroadcast(context, index,
        Intent(context, RoutineReceiver::class.java).putExtra("index", index),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun schedule(context: Context, index: Int, routine: Routine) {
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, routine.hour)
            set(Calendar.MINUTE, routine.minute)
            set(Calendar.SECOND, 0)
            // A minute's margin, so one that has just run waits for tomorrow
            if (timeInMillis <= System.currentTimeMillis() + 60_000) add(Calendar.DAY_OF_YEAR, 1)
        }
        context.getSystemService(AlarmManager::class.java)
            .setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.timeInMillis, intent(context, index))
    }

    fun scheduleAll(context: Context) = all(context).forEachIndexed { i, r -> schedule(context, i, r) }

    fun answer(context: Context, said: String): String? = when (val request = read(said)) {
        null -> null
        is Request.Problem -> request.why
        is Request.Add -> if (all(context).size >= 20) "That's 20 routines already. Say \"delete routines\" first." else {
            save(context, all(context) + request.routine)
            scheduleAll(context)
            "Okay. Every day around %d:%02d: %s.".format(request.routine.hour, request.routine.minute, request.routine.words)
        }
        Request.ListThem -> all(context).joinToString("\n") { "%d:%02d  %s".format(it.hour, it.minute, it.words) }
            .ifEmpty { "No routines yet." }
        Request.Clear -> {
            val alarms = context.getSystemService(AlarmManager::class.java)
            all(context).indices.forEach { alarms.cancel(intent(context, it)) }
            save(context, emptyList())
            "All routines are gone."
        }
    }

    fun fire(context: Context, index: Int) {
        val routine = all(context).getOrNull(index) ?: return
        schedule(context, index, routine)
        val command = parse(routine.words)
        if (!allowed(command)) return
        // Never open a permission screen on its own
        val notifications = context.getSystemService(NotificationManager::class.java)
        val missing = (command is Command.Dnd && !notifications.isNotificationPolicyAccessGranted) ||
            (command is Command.Brightness && !android.provider.Settings.System.canWrite(context))
        val result = if (missing) "I couldn't: ${routine.words}. Allow it in my settings." else Actions(context) {}.run(command)
        History.acted(context, "Routine: $result")
        notifications.createNotificationChannel(NotificationChannel("routines", "Routines", NotificationManager.IMPORTANCE_LOW))
        notifications.notify(700 + index, Notification.Builder(context, "routines")
            .setSmallIcon(R.drawable.icon_small).setContentTitle("Breezy routine").setContentText(result).setAutoCancel(true).build())
    }
}

/** Runs a routine when its time comes, and sets them again after the phone restarts. */
class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val index = intent.getIntExtra("index", -1)
        if (index >= 0) Routines.fire(context, index)
        else if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            intent.action == Intent.ACTION_TIMEZONE_CHANGED || intent.action == Intent.ACTION_TIME_CHANGED) Routines.scheduleAll(context)
    }
}
