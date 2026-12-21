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
