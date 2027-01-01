package app.breezy.test

import android.Manifest
import android.content.ActivityNotFoundException
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import android.provider.Settings
import android.telecom.TelecomManager
import kotlin.math.roundToInt

private fun launchable() = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)

fun appNames(context: Context): List<String> =
    context.packageManager.queryIntentActivities(launchable(), 0)
        .map { it.loadLabel(context.packageManager).toString() }

/** Carries out commands. Works from the app screen and from the background service. */
class Actions(private val context: Context, private val askPhoneAccess: () -> Unit) {
    fun run(command: Command): String = try {
        when (command) {
            is Command.Torch -> torch(command.on)
            is Command.Volume -> volume(command.percent)
            is Command.Dnd -> dnd(command.on)
            is Command.VolumeStep -> volumeStep(command.up)
            is Command.Brightness -> brightness(command.percent)
            is Command.Alarm -> alarm(command.hour, command.minute)
            is Command.Timer -> timer(command.seconds)
            is Command.Open -> open(command.app)
            is Command.Play -> play(command.query, command.app)
            is Command.Ask -> command.question
            Command.EndCall -> endCall()
            Command.Briefing -> briefing()
            is Command.Navigate -> start("Opening directions to ${command.place}.", "I need a maps app for that.",
                Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(command.place))))
            is Command.Search -> start("Opening a search for ${command.query}.", "I couldn't open a search.",
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(command.query))))
            is Command.Share -> start("Opening WhatsApp. Pick the chat and press send.", "WhatsApp isn't on this phone.",
                Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, command.text)
                    .setPackage("com.whatsapp"))
            Command.PaymentMode -> {
                val hands = HandsService.instance
                if (hands == null) "App control is off, so go ahead and pay."
                else {
                    hands.disableSelf()
                    "App control is off. Reopen your payment app. Turn me back on in accessibility settings later."
                }
            }
            Command.FindPhone -> {
                Finder.start(context)
                "I'm here! Ringing now. Unlock me or say \"found it\" to stop."
            }
            Command.FoundPhone -> if (Finder.stop()) "There I am." else "I wasn't ringing."
            Command.PhoneHealth -> Health.read(context).report()
            is Command.Remember -> remember(command.text)
            is Command.Recall -> recall(command.query)
            is Command.Forget -> forget(command.query)
            is Command.Call -> call(command.name, command.direct)
            is Command.Message -> message(command.name, command.text)
            is Command.Event -> event(command)
            is Command.App -> "Ask me that directly and I'll do it."
            is Command.Laptop -> "Ask me that directly and I'll do it."
            Command.Leave -> start("Back to your home screen. Android doesn't let me fully shut other apps; swipe it away in recents for that.",
                "I couldn't go home.", Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))
            is Command.ClearCache -> clearCache(command.app)
            Command.Unknown -> "I don't know that one yet."
        }
    } catch (e: Exception) {
        "That didn't work: ${e.message}"
    }

    /** Opens the app's own info page; only you can press Clear cache there. */
    private fun clearCache(asked: String): String {
        val wanted = asked.trim()
        val found = if (wanted.isEmpty()) null else context.packageManager.queryIntentActivities(launchable(), 0)
            .firstOrNull { it.loadLabel(context.packageManager).toString().equals(wanted, true) }
        return if (found != null) start("Here's ${found.loadLabel(context.packageManager)}. Tap Storage, then Clear cache. Android only lets you press that.",
            "I couldn't open that page.", Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${found.activityInfo.packageName}")))
        else start("Android doesn't let me clear caches. Pick the app here, then Storage, then Clear cache.",
            "I couldn't open your apps list.", Intent(Settings.ACTION_APPLICATION_SETTINGS))
    }

    private fun launch(intent: Intent) = context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    private fun torch(on: Boolean): String {
        val cameras = context.getSystemService(CameraManager::class.java)
        val id = cameras.cameraIdList.firstOrNull {
            cameras.getCameraCharacteristics(it)
                .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "I can't find a flash on this phone."
        cameras.setTorchMode(id, on)
        return if (on) "Torch is on." else "Torch is off."
    }

    private fun volume(percent: Int): String {
        val audio = context.getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val level = (max * percent / 100.0).roundToInt()
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, AudioManager.FLAG_SHOW_UI)
        return "Media volume set to about $percent%."
    }

    private fun volumeStep(up: Boolean): String {
        val audio = context.getSystemService(AudioManager::class.java)
        val direction = if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return if (up) "Turned it up a little." else "Turned it down a little."
    }

    private fun dnd(on: Boolean): String {
        val notifications = context.getSystemService(NotificationManager::class.java)
        if (!notifications.isNotificationPolicyAccessGranted) {
            launch(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return "Allow Breezy Assistant on this screen, then ask again."
        }
        notifications.setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        // Newer Android only lets an app switch off the Do Not Disturb that it switched on
        if (!on && Build.VERSION.SDK_INT >= 35 && notifications.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL)
            return "I've turned mine off. If it's still on, switch it off in your quick settings."
        return if (on) "Do not disturb is on." else "Do not disturb is off."
    }

    private fun brightness(percent: Int): String {
        if (!Settings.System.canWrite(context)) {
            launch(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")))
            return "Allow Breezy on this screen, then ask again."
        }
        val resolver = context.contentResolver
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS,
            (percent * 255 / 100).coerceAtLeast(5))
        return "Brightness set to about $percent%."
    }

    private fun alarm(hour: Int, minute: Int): String {
        launch(Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
        return "Asked your clock app for an alarm at %d:%02d.".format(hour, minute)
    }

    private fun timer(seconds: Int): String {
        launch(Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
        return "Asked your clock app to start the timer."
    }

    private fun briefing(): String {
        val now = Calendar.getInstance()
        val hello = when (now.get(Calendar.HOUR_OF_DAY)) {
            in 4..11 -> "Good morning."
            in 12..16 -> "Good afternoon."
            else -> "Good evening."
        }
        val parts = mutableListOf(hello,
            "It's ${SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(now.time)}.")
        parts.add(today(now))
        parts.add(Health.read(context).report())
        val notes = Memory.all(context).filterNot { it.startsWith("my name is", true) }.takeLast(3)
        if (notes.isNotEmpty()) parts.add("You asked me to remember: ${notes.joinToString("; ")}.")
        return parts.joinToString(" ")
    }

    /** The rest of today's events, if you let me read the calendar. */
    private fun today(now: Calendar): String {
        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            return "Allow Calendar in settings and I'll tell you your day."
        }
        val end = (now.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
        }
        val span = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(now.timeInMillis.toString()).appendPath(end.timeInMillis.toString()).build()
        val events = mutableListOf<String>()
        val clock = SimpleDateFormat("h:mm a", Locale.getDefault())
        context.contentResolver.query(span,
            arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY),
            null, null, CalendarContract.Instances.BEGIN)?.use {
            while (it.moveToNext() && events.size < 5) {
                val title = it.getString(0) ?: "something untitled"
                events.add(if (it.getInt(2) == 1) "$title, all day" else "$title at ${clock.format(it.getLong(1))}")
            }
        }
        return if (events.isEmpty()) "Nothing else on your calendar today."
        else "Today: ${events.joinToString("; ")}."
    }

    private fun start(said: String, otherwise: String, intent: Intent): String = try {
        launch(intent)
        said
    } catch (e: ActivityNotFoundException) {
        otherwise
    }

    private fun play(query: String, app: String): String {
        val (name, intent) = when (app) {
            "spotify" -> "Spotify" to Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(query)))
                .setPackage("com.spotify.music")
            "youtube music" -> "YouTube Music" to Intent(Intent.ACTION_VIEW,
                Uri.parse("https://music.youtube.com/search?q=" + Uri.encode(query)))
                .setPackage("com.google.android.apps.youtube.music")
            else -> "YouTube" to Intent(Intent.ACTION_VIEW,
                Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(query)))
                .setPackage("com.google.android.youtube")
        }
        return try {
            launch(intent)
            "Opening $name for $query."
        } catch (e: ActivityNotFoundException) {
            "$name isn't on this phone."
        }
    }

    private fun open(name: String): String {
        val manager = context.packageManager
        val apps = manager.queryIntentActivities(launchable(), 0)
            .map { it.loadLabel(manager).toString() to it.activityInfo.packageName }
        fun find(wanted: String) = apps.firstOrNull { it.first.equals(wanted, true) }
            ?: apps.filter { it.first.startsWith(wanted, true) }.singleOrNull()
        // Names the speech service tends to get wrong
        val heardAs = mapOf("cloud" to "claude", "lord" to "claude", "clod" to "claude")
        val match = find(name)
            ?: heardAs[name]?.let { find(it) }
            ?: return "I couldn't find one app called $name."
        val intent = manager.getLaunchIntentForPackage(match.second)
            ?: return "I can't open ${match.first}."
        launch(intent)
        return "Opening ${match.first}."
    }

    private data class Number(val person: String, val number: String, val label: String)
    private class Waiting(val options: List<Number>, val then: (Number) -> String) {
        val since = System.currentTimeMillis()
    }
    private companion object { var waiting: Waiting? = null }

    /** Handles the reply to "which number?". Returns null if this wasn't an answer to it. */
    fun answer(said: String): String? {
        val w = waiting ?: return null
        waiting = null
        if (System.currentTimeMillis() - w.since > 60_000) return null
        if (Regex("\\b(cancel|never mind|nevermind|no|stop)\\b").containsMatchIn(said.lowercase())) return "Okay, cancelled."
        val i = pickOption(said, w.options.map { it.label }, w.options.map { it.number }) ?: return null
        return try { w.then(w.options[i]) } catch (e: Exception) { "That didn't work: ${e.message}" }
    }

    /** Finds the number and does `then` with it, asking first if there is more than one. */
    private fun withNumber(wanted: String, then: (Number) -> String): String {
        waiting = null
        if (wanted.matches(Regex("[+\\d][\\d ]{2,}"))) return then(Number(wanted, wanted, ""))
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return "I need contacts access. Allow it in Breezy's settings, then ask again."
        }
        val found = mutableListOf<Number>()
        context.contentResolver.query(Phone.CONTENT_URI,
            arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER, Phone.TYPE, Phone.LABEL), null, null, null)?.use {
            while (it.moveToNext()) {
                val label = Phone.getTypeLabel(context.resources, it.getInt(2), it.getString(3)).toString()
                found.add(Number(it.getString(0) ?: continue, it.getString(1) ?: continue, label))
            }
        }
        val exact = found.filter { it.person.equals(wanted, true) }
        val close = exact.ifEmpty { found.filter { c -> c.person.split(" ").any { it.equals(wanted, true) } } }
        val names = close.map { it.person }.distinct()
        if (names.isEmpty()) return "I couldn't find $wanted in your contacts."
        if (names.size > 1) return "Which one: ${names.take(3).joinToString(", ")}? Say the full name."
        // The same number is often saved twice with different spacing
        val numbers = close.distinctBy { it.number.filter { c -> c.isDigit() }.takeLast(10) }.take(3)
        if (numbers.size == 1) return then(numbers[0])
        waiting = Waiting(numbers, then)
        val order = listOf("First", "Second", "Third")
        val list = numbers.mapIndexed { i, n ->
            "${order[i]}, ${n.label} ending ${n.number.filter { it.isDigit() }.takeLast(4)}"
        }.joinToString(". ")
        return "${names[0]} has ${numbers.size} numbers. $list. Which one?"
    }

    private fun call(name: String, direct: Boolean) = withNumber(name) { n ->
        val uri = Uri.fromParts("tel", n.number, null)
        if (direct && context.checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED) {
            launch(Intent(Intent.ACTION_CALL, uri))
            "Calling ${n.person}."
        } else {
            launch(Intent(Intent.ACTION_DIAL, uri))
            "Here's ${n.person}. Tap call when you're ready."
        }
    }

    private fun message(name: String, text: String) = withNumber(name) { n ->
        launch(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", n.number, null)).putExtra("sms_body", text))
        "Message to ${n.person} is ready. Check it and tap send."
    }

    private fun event(e: Command.Event): String {
        val start = Calendar.getInstance()
        start.set(Calendar.SECOND, 0)
        if (e.weekday != null) {
            var ahead = (e.weekday - start.get(Calendar.DAY_OF_WEEK) + 7) % 7
            if (ahead == 0) ahead = 7
            start.add(Calendar.DAY_OF_YEAR, ahead)
        } else start.add(Calendar.DAY_OF_YEAR, e.daysAhead)
        start.set(Calendar.HOUR_OF_DAY, e.hour ?: 9)
        start.set(Calendar.MINUTE, e.minute)
        launch(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
            .putExtra(CalendarContract.Events.TITLE, e.title)
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start.timeInMillis)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, start.timeInMillis + 3_600_000)
            .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, false))
        val day = SimpleDateFormat("EEEE d MMMM, h:mm a", Locale.US).format(start.time)
        return "${e.title}, $day. Check it and tap save."
    }

    private fun remember(text: String): String {
        if (tooSecret(text)) return "I don't store passwords, codes or card numbers."
        Memory.add(context, text)
        return "I'll remember that."
    }

    private fun recall(query: String): String {
        val notes = Memory.all(context)
        val found = if (query.isEmpty()) notes.asReversed() else findMemories(query, notes)
        if (found.isEmpty()) return "You haven't told me anything about that."
        return "You told me: ${found.take(3).joinToString(". ")}."
    }

    private fun forget(query: String): String {
        val found = findMemories(query, Memory.all(context))
        return when (found.size) {
            0 -> "I have nothing saved about that."
            1 -> { Memory.remove(context, found[0]); "Forgotten: ${found[0]}." }
            else -> "I have ${found.size} notes like that. Delete the right one in Settings, under Memory."
        }
    }

    private fun endCall(): String {
        if (Build.VERSION.SDK_INT < 28) return "This Android version can't do that."
        if (context.checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) {
            askPhoneAccess()
            return "I need phone access first. Allow it in Breezy, then ask again."
        }
        @Suppress("DEPRECATION")
        val ended = context.getSystemService(TelecomManager::class.java).endCall()
        return if (ended) "Call ended." else "I couldn't end a call."
    }
}
