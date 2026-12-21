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
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.roundToInt

class MainActivity : Activity() {
    private lateinit var log: TextView
    private var voice: TextToSpeech? = null
    private lateinit var wake: WakeListener
    private lateinit var pulse: PulseView
    private lateinit var status: TextView
    private lateinit var toggle: Button
    private var wakeOn = true
    private var recognizing = false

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
        log.setTextColor(0xFFE6EDF3.toInt())
        wake = WakeListener(assets,
            onWake = { runOnUiThread { listen() } },
            onError = { why -> runOnUiThread {
                wake.stop()
                wakeOn = false
                showState()
                log.append("\nWake word stopped: $why\n")
            } })
        pulse = PulseView(this).apply { setOnClickListener { listen() } }
        status = TextView(this).apply {
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(0xFF8B949E.toInt())
        }
        toggle = Button(this).apply {
            setOnClickListener {
                wakeOn = !wakeOn
                if (wakeOn) resumeWake() else wake.stop()
                showState()
            }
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
            setBackgroundColor(0xFF0D1117.toInt())
            addView(pulse, LinearLayout.LayoutParams(-1, 360))
            addView(status, LinearLayout.LayoutParams(-1, -2))
            setPadding(48, 96, 48, 48)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(input, LinearLayout.LayoutParams(-1, -2))
            addView(send, LinearLayout.LayoutParams(-1, -2))
            addView(mic, LinearLayout.LayoutParams(-1, -2))
            addView(toggle, LinearLayout.LayoutParams(-1, -2))
        })
    }

    private fun handle(said: String) {
        val reply = run(parse(said))
        log.append("\nYou: $said\nBreezy: $reply\n")
        (log.parent as ScrollView).post { (log.parent as ScrollView).fullScroll(ScrollView.FOCUS_DOWN) }
        voice?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "reply")
    }

    private fun hasMic() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun resumeWake() {
        if (!wakeOn || recognizing) return
        if (hasMic()) wake.start()
        else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
    }

    private fun showState() {
        val active = wakeOn && hasMic()
        pulse.active = active
        status.text = if (active) "Say \"Hey Breezy\"" else "Tap Speak to talk"
        toggle.text = if (wakeOn) "Hey Breezy: on" else "Hey Breezy: off"
    }

    override fun onResume() {
        super.onResume()
        // Let spoken replies finish before the mic opens again
        pulse.postDelayed(resume, 800)
        showState()
    }

    override fun onPause() {
        pulse.removeCallbacks(resume)
        wake.stop()
        pulse.active = false
        super.onPause()
    }

    private val resume = Runnable { resumeWake(); showState() }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 3 && !hasMic()) wakeOn = false
        showState()
    }

    private fun listen() {
        if (recognizing) return
        voice?.stop()
        pulse.removeCallbacks(resume)
        wake.stop()
        val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
        )
        try {
            recognizing = true
            startActivityForResult(ask, 1)
        } catch (e: Exception) {
            recognizing = false
            resumeWake()
            log.append("\nBreezy: I can't find speech recognition on this phone.\n")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1) recognizing = false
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
        fun find(wanted: String) = apps.firstOrNull { it.first.equals(wanted, true) }
            ?: apps.filter { it.first.startsWith(wanted, true) }.singleOrNull()
        // Names the speech service tends to get wrong
        val heardAs = mapOf("cloud" to "claude", "lord" to "claude", "clod" to "claude")
        val match = find(name)
            ?: heardAs[name]?.let { find(it) }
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
