package app.breezy.test

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.role.RoleManager
import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.ContactsContract.CommonDataKinds.Phone
import android.telecom.Call
import android.telecom.CallScreeningService

/**
 * "Only let Amma's calls through for an hour". Other calls are silenced, never rejected or
 * answered, so they still show as missed calls. Calling twice within three minutes rings.
 */
object CallRules {
    sealed interface Request {
        /** No names means silence everyone. */
        data class Start(val names: List<String>, val minutes: Int) : Request
        object Stop : Request
    }

    private const val TIME = "(?: for (?:the next )?(an?|\\d+|half an) ?(hours?|hrs?|minutes?|mins?))?"

    fun read(input: String): Request? {
        val said = input.lowercase().replace('’', '\'').trim().trimEnd('.', '!', '?').replace(Regex("^(?:hey )?breezy[, ]*"), "")
        if (Regex("^(?:(?:let|allow) (?:all|every) ?calls?(?: through)?(?: again)?|(?:stop|cancel|clear|end) (?:the )?call rules?)$").matches(said)) return Request.Stop
        fun minutes(amount: String, unit: String): Int {
            if (amount.isEmpty()) return 60
            val n = if (amount == "half an") 0.5 else amount.toDoubleOrNull() ?: 1.0
            return (n * if (unit.startsWith("h")) 60 else 1).toInt().coerceIn(1, 24 * 60)
        }
        Regex("^(?:silence|mute) (?:all )?(?:my )?(?:incoming )?calls$TIME$").find(said)?.let {
            return Request.Start(emptyList(), minutes(it.groupValues[1], it.groupValues[2]))
        }
        val only = Regex("^only (?:let|allow|answer|take|ring for|accept) (.+?)$TIME$").find(said) ?: return null
        val who = only.groupValues[1]
        val names = (Regex("^(?:the )?calls? (?:from )?(.+)$").find(who)?.groupValues?.get(1)
            ?: Regex("^(.+?)(?:'s)? calls?(?: through)?$").find(who)?.groupValues?.get(1)) ?: return null
        val list = names.split(Regex("\\s*(?:,| and | or )\\s*")).map { it.removeSuffix("'s").trim() }.filter { it.length > 1 }
        return if (list.isEmpty()) null else Request.Start(list, minutes(only.groupValues[2], only.groupValues[3]))
    }

    /** Numbers are compared by their last nine digits, so country codes don't matter. */
    fun key(number: String) = number.filter { it.isDigit() }.takeLast(9)

    fun rings(number: String, allowed: Set<String>, lastTry: Long?, now: Long) =
        (key(number).isNotEmpty() && key(number) in allowed) || (lastTry != null && now - lastTry < 3 * 60_000)

    private fun prefs(context: Context) = context.getSharedPreferences("calls", Context.MODE_PRIVATE)

    fun answer(context: Context, said: String): String? {
        val request = read(said) ?: return null
        if (request is Request.Stop) {
            stop(context)
            return "All calls ring again."
        }
        request as Request.Start
        if (Build.VERSION.SDK_INT < 29) return "Call rules need Android 10 or newer."
        // Someone holding your locked phone shouldn't be able to quiet your calls
        if (context.getSystemService(KeyguardManager::class.java).isKeyguardLocked) return "Unlock your phone first, then ask me again."
        val roles = context.getSystemService(RoleManager::class.java)
        val contacts = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED
        if (!roles.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) || !contacts) {
            context.startActivity(Intent(context, MainActivity::class.java).putExtra("screen_calls", true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return "Allow me to screen calls and read contacts, then say that again."
        }
        val allowed = mutableSetOf<String>()
        val found = mutableSetOf<String>()
        for (name in request.names) {
            var any = false
            context.contentResolver.query(Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use {
                val whole = Regex("\\b${Regex.escape(name)}\\b", RegexOption.IGNORE_CASE)
                while (it.moveToNext()) {
                    val person = it.getString(0) ?: continue
                    if (!whole.containsMatchIn(person)) continue
                    allowed.add(key(it.getString(1) ?: continue))
                    found.add(person)
                    any = true
                }
            }
            if (!any) return "I can't find $name in your contacts, so I haven't changed anything."
        }
        prefs(context).edit().clear()
            .putLong("until", System.currentTimeMillis() + request.minutes * 60_000L)
            .putStringSet("allowed", allowed).apply()
        val who = if (found.isEmpty()) "no one" else found.joinToString(", ")
        show(context, who, request.minutes)
        return "For ${request.minutes} minutes, only $who will ring. Others are silenced, and ring if they call again within 3 minutes."
    }

    fun stop(context: Context) {
        prefs(context).edit().clear().apply()
        context.getSystemService(NotificationManager::class.java).cancel(801)
    }

    /** Stays up as long as the rule does, so it can't be forgotten. */
    private fun show(context: Context, who: String, minutes: Int) {
        val notifications = context.getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel("calls", "Silenced calls", NotificationManager.IMPORTANCE_LOW))
        val off = PendingIntent.getBroadcast(context, 0, Intent(context, CallsOff::class.java), PendingIntent.FLAG_IMMUTABLE)
        notifications.notify(801, Notification.Builder(context, "calls").setSmallIcon(R.drawable.icon_small)
            .setContentTitle("Call rule is on").setContentText("Ringing: $who").setOngoing(true)
            .setTimeoutAfter(minutes * 60_000L)
            .addAction(Notification.Action.Builder(null, "Let all ring", off).build())
            .build())
    }

    /** True when this caller should be silenced. */
    fun silence(context: Context, number: String): Boolean {
        val prefs = prefs(context)
        val now = System.currentTimeMillis()
        if (now > prefs.getLong("until", 0)) return false
        val last = "try:" + key(number)
        val before = if (key(number).isEmpty() || !prefs.contains(last)) null else prefs.getLong(last, 0)
        if (rings(number, prefs.getStringSet("allowed", emptySet())!!, before, now)) return false
        prefs.edit().putLong(last, now).apply()
        return true
    }
}

class ScreenService : CallScreeningService() {
    override fun onScreenCall(details: Call.Details) {
        val number = details.handle?.schemeSpecificPart.orEmpty()
        val incoming = Build.VERSION.SDK_INT < 29 || details.callDirection == Call.Details.DIRECTION_INCOMING
        val quiet = incoming && Build.VERSION.SDK_INT >= 29 && CallRules.silence(this, number)
        val response = CallResponse.Builder()
        if (quiet && Build.VERSION.SDK_INT >= 29) response.setSilenceCall(true)
        respondToCall(details, response.build())
        if (!quiet) return
        History.acted(this, "Silenced a call")
        val notifications = getSystemService(NotificationManager::class.java)
        notifications.createNotificationChannel(NotificationChannel("calls", "Silenced calls", NotificationManager.IMPORTANCE_LOW))
        notifications.notify(800, Notification.Builder(this, "calls").setSmallIcon(R.drawable.icon_small)
            .setContentTitle("I silenced a call").setContentText(number.ifEmpty { "Hidden number" }).setAutoCancel(true).build())
    }
}

class CallsOff : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = CallRules.stop(context)
}
