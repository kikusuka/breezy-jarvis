package app.breezy.test

import android.app.Activity
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.view.Gravity
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var log: TextView
    private var voice: TextToSpeech? = null
    private lateinit var wake: WakeListener
    private lateinit var pulse: PulseView
    private lateinit var status: TextView
    private lateinit var toggle: Button
    private var wakeOn = true
    private lateinit var bar: ListenBar
    private lateinit var actions: Actions
    private lateinit var homeButton: Button
    private lateinit var brainButton: Button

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
        bar = ListenBar(this, onHeard = { said, done -> handle(said) { done(it) } }, onClosed = {
            // Wait for any spoken reply before the mic opens again
            pulse.removeCallbacks(resume)
            pulse.postDelayed(resume, 2500)
        })
        actions = Actions(this) {
            requestPermissions(arrayOf(Manifest.permission.ANSWER_PHONE_CALLS), 2)
        }
        homeButton = Button(this).apply { setOnClickListener { homeScreen() } }
        brainButton = Button(this).apply { setOnClickListener { brain() } }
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
            addView(homeButton, LinearLayout.LayoutParams(-1, -2))
            addView(brainButton, LinearLayout.LayoutParams(-1, -2))
        })
        addContentView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
    }

    private fun handle(said: String, done: (String) -> Unit = {}) {
        log.append("\nYou: $said\n")
        Assistant.handle(this, actions, said) { reply ->
            log.append("Breezy: $reply\n")
            (log.parent as ScrollView).post { (log.parent as ScrollView).fullScroll(ScrollView.FOCUS_DOWN) }
            voice?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "reply")
            done(reply)
        }
    }

    private fun showBrain() {
        brainButton.text = when {
            Brain.downloading -> "Brain: downloading ${Brain.progress}% (keep the app open)"
            Brain.ready(this) -> "Brain: ready"
            else -> "Brain: download (550 MB, Wi-Fi)"
        }
    }

    private fun brain() {
        if (Brain.downloading || Brain.ready(this)) return
        Brain.download(this, onProgress = { showBrain() }, onDone = { error ->
            showBrain()
            if (error == null) Brain.warm(this)
            log.append(if (error == null) "\nBreezy: My brain is ready.\n" else "\nBreezy: Download failed: $error\n")
        })
        showBrain()
    }

    private fun hasMic() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun resumeWake() {
        if (!wakeOn || bar.isOpen) return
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
        WakeService.appVisible = true
        WakeService.instance?.pause()
        homeButton.text = if (WakeService.instance != null) "Home screen: on" else "Home screen: off"
        // Let spoken replies finish before the mic opens again
        pulse.postDelayed(resume, 800)
        showState()
        showBrain()
        Brain.warm(this)
    }

    override fun onPause() {
        bar.close()
        pulse.removeCallbacks(resume)
        wake.stop()
        pulse.active = false
        WakeService.appVisible = false
        pulse.postDelayed({ if (!WakeService.appVisible) WakeService.instance?.resume() }, 1000)
        super.onPause()
    }

    private val resume = Runnable { resumeWake(); showState() }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 3 && !hasMic()) wakeOn = false
        showState()
    }

    private fun listen() {
        if (bar.isOpen) return
        if (!hasMic()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
            return
        }
        voice?.stop()
        pulse.removeCallbacks(resume)
        wake.stop()
        bar.open(ArrayList(listOf("Breezy", "torch", "DND") + appNames(this)))
    }

    override fun onDestroy() {
        voice?.shutdown()
        super.onDestroy()
    }

    private fun homeScreen() {
        if (WakeService.instance != null) {
            stopService(Intent(this, WakeService::class.java))
            homeButton.text = "Home screen: off"
            return
        }
        if (!hasMic()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            log.append("\nBreezy: Allow \"display over other apps\", come back, and tap Home screen again.\n")
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4)
        }
        startForegroundService(Intent(this, WakeService::class.java))
        homeButton.text = "Home screen: on"
    }
}
