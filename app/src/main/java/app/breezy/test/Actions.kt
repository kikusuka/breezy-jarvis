package app.breezy.test

import android.Manifest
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
            is Command.Ask -> command.question
            Command.EndCall -> endCall()
            is Command.Call -> call(command.name)
            is Command.Message -> message(command.name, command.text)
            is Command.Event -> event(command)
            Command.Unknown -> "I don't know that one yet."
        }
    } catch (e: Exception) {
        "That didn't work: ${e.message}"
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

    /** Returns the saved name and number, or a sentence explaining why not. */
    private fun lookUp(wanted: String): Pair<Pair<String, String>?, String> {
        if (wanted.matches(Regex("[+\\d][\\d ]{2,}"))) return (wanted to wanted) to ""
        if (context.checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            return null to "I need contacts access. Allow it in Breezy's settings, then ask again."
        }
        val phone = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val found = mutableListOf<Pair<String, String>>()
        context.contentResolver.query(phone, arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        ), null, null, null)?.use {
            while (it.moveToNext()) found.add((it.getString(0) ?: continue) to (it.getString(1) ?: continue))
        }
        val exact = found.filter { it.first.equals(wanted, true) }
        val close = exact.ifEmpty { found.filter { c -> c.first.split(" ").any { it.equals(wanted, true) } } }
        val names = close.map { it.first }.distinct()
        return when (names.size) {
            0 -> null to "I couldn't find $wanted in your contacts."
            1 -> close.first() to ""
            else -> null to "Which one: ${names.take(3).joinToString(", ")}? Say the full name."
        }
    }

    private fun call(name: String): String {
        val (person, problem) = lookUp(name)
        if (person == null) return problem
        launch(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", person.second, null)))
        return "Here's ${person.first}. Tap call when you're ready."
    }

    private fun message(name: String, text: String): String {
        val (person, problem) = lookUp(name)
        if (person == null) return problem
        launch(Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", person.second, null)).putExtra("sms_body", text))
        return "Message to ${person.first} is ready. Check it and tap send."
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
