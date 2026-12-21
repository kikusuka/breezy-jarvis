package app.breezy.test

import android.app.Activity
import android.app.NotificationManager
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.telecom.TelecomManager
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private lateinit var log: TextView
    private var voice: TextToSpeech? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        log = TextView(this).apply {
            textSize = 18f
            text = "Try: torch on, it's too loud, timer 5 minutes, open camera\n"
        }
        voice = TextToSpeech(this) { }.apply { setSpeechRate(0.9f) }
        val mic = Button(this).apply {
            text = "Speak"
            setOnClickListener { listen() }
        }
        val input = EditText(this).apply { hint = "Tell Breezy..." }
        val send = Button(this).apply {
            text = "Send"
            setOnClickListener {
                val said = input.text.toString()
                if (said.isNotBlank()) {
                    handle(said)
                    input.text.clear()
                }
            }
        }
        val scroll = ScrollView(this).apply { addView(log) }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 96, 48, 48)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(input, LinearLayout.LayoutParams(-1, -2))
            addView(send, LinearLayout.LayoutParams(-1, -2))
            addView(mic, LinearLayout.LayoutParams(-1, -2))
        })
    }

    private fun handle(said: String) {
        val reply = run(parse(said))
        log.append("\nYou: $said\nBreezy: $reply\n")
        (log.parent as ScrollView).post { (log.parent as ScrollView).fullScroll(ScrollView.FOCUS_DOWN) }
        voice?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "reply")
    }

    private fun listen() {
        voice?.stop()
        val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
        )
        try {
            startActivityForResult(ask, 1)
        } catch (e: Exception) {
            log.append("\nBreezy: I can't find speech recognition on this phone.\n")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1 && resultCode == RESULT_OK) {
            data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let { handle(it) }
        }
    }

    override fun onDestroy() {
        voice?.shutdown()
        super.onDestroy()
    }

    private fun run(command: Command): String = try {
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

    private fun torch(on: Boolean): String {
        val cameras = getSystemService(CameraManager::class.java)
        val id = cameras.cameraIdList.firstOrNull {
            cameras.getCameraCharacteristics(it)
                .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        } ?: return "I can't find a flash on this phone."
        cameras.setTorchMode(id, on)
        return if (on) "Torch is on." else "Torch is off."
    }

    private fun volume(percent: Int): String {
        val audio = getSystemService(AudioManager::class.java)
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val level = (max * percent / 100.0).roundToInt()
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, AudioManager.FLAG_SHOW_UI)
        return "Media volume set to about $percent%."
    }

    private fun dnd(on: Boolean): String {
        val notifications = getSystemService(NotificationManager::class.java)
        if (!notifications.isNotificationPolicyAccessGranted) {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            return "Allow Breezy Assistant on this screen, then send that again."
        }
        notifications.setInterruptionFilter(
            if (on) NotificationManager.INTERRUPTION_FILTER_PRIORITY
            else NotificationManager.INTERRUPTION_FILTER_ALL
        )
        return if (on) "Do not disturb is on." else "Do not disturb is off."
    }

    private fun volumeStep(up: Boolean): String {
        val audio = getSystemService(AudioManager::class.java)
        val direction = if (up) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        return if (up) "Turned it up a little." else "Turned it down a little."
    }

    private fun brightness(percent: Int): String {
        if (!Settings.System.canWrite(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName")))
            return "Allow Breezy Assistant on this screen, then ask again."
        }
        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)
        Settings.System.putInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS,
            (percent * 255 / 100).coerceAtLeast(5))
        return "Brightness set to about $percent%."
    }

    private fun alarm(hour: Int, minute: Int): String {
        startActivity(Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
        return "Asked your clock app for an alarm at %d:%02d.".format(hour, minute)
    }

    private fun timer(seconds: Int): String {
        startActivity(Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
        return "Asked your clock app to start the timer."
    }

    private fun open(name: String): String {
        val launchable = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = packageManager.queryIntentActivities(launchable, 0)
            .map { it.loadLabel(packageManager).toString() to it.activityInfo.packageName }
        val match = apps.firstOrNull { it.first.equals(name, true) }
            ?: apps.filter { it.first.startsWith(name, true) }.singleOrNull()
            ?: return "I couldn't find one app called $name."
        val intent = packageManager.getLaunchIntentForPackage(match.second)
            ?: return "I can't open ${match.first}."
        startActivity(intent)
        return "Opening ${match.first}."
    }

    private fun endCall(): String {
        if (Build.VERSION.SDK_INT < 28) return "This Android version can't do that."
        if (checkSelfPermission(Manifest.permission.ANSWER_PHONE_CALLS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ANSWER_PHONE_CALLS), 2)
            return "Allow phone access, then ask again."
        }
        @Suppress("DEPRECATION")
        val ended = getSystemService(TelecomManager::class.java).endCall()
        return if (ended) "Call ended." else "I couldn't end a call."
    }
}
