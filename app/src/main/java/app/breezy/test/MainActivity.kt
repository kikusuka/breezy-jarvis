package app.breezy.test

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Typeface
import android.text.InputType
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView

class MainActivity : Activity() {
    private var voice: Voice? = null
    private lateinit var wake: WakeListener
    private lateinit var face: FaceView
    private lateinit var status: TextView
    private var wakeOn = true
    private lateinit var bar: ListenBar
    private lateinit var actions: Actions
    private lateinit var youSaid: TextView
    private lateinit var answerText: TextView
    private lateinit var steps: TextView
    private lateinit var battery: TextView
    private lateinit var memoryFree: TextView
    private lateinit var space: TextView
    private lateinit var heat: TextView
    private lateinit var root: FrameLayout
    private var page: View? = null
    private lateinit var home: View
    private lateinit var settings: View
    private lateinit var wakeSwitch: Switch
    private lateinit var homeSwitch: Switch
    private lateinit var brainState: TextView
    private lateinit var dndState: TextView
    private lateinit var brightState: TextView
    private lateinit var overlayState: TextView
    private lateinit var phoneState: TextView
    private lateinit var contactState: TextView
    private lateinit var voiceState: TextView
    private lateinit var earsState: TextView
    private lateinit var speedState: TextView
    private lateinit var cloudState: TextView
    private lateinit var memoryState: TextView
    private var learning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Style.BG
        window.navigationBarColor = Style.BG
        voice = Voice(this).apply {
            onStart = { mood(FaceView.Mood.SPEAKING) }
            onDone = { mood(null) }
            warm()
        }
        wake = WakeListener(assets,
            verify = { VoiceMatch.matches(this, it) },
            onWake = { runOnUiThread { listen() } },
            onError = { why -> runOnUiThread {
                wake.stop()
                wakeOn = false
                showState()
                say("Wake word stopped: $why", false)
            } })
        bar = ListenBar(this, onHeard = { said, done -> handle(said) { done(it) } }, onClosed = {
            // Wait for any spoken reply before the mic opens again
            face.removeCallbacks(resume)
            face.postDelayed(resume, 2500)
            showState()
        }, onRest = {
            face.postDelayed(resume, 800)
        }, onWakeUp = {
            voice?.stop()
            face.removeCallbacks(resume)
            wake.stop()
        })
        actions = Actions(this) {
            requestPermissions(arrayOf(Manifest.permission.ANSWER_PHONE_CALLS), 2)
        }
        home = buildHome()
        settings = buildSettings().apply { visibility = View.GONE }
        root = FrameLayout(this).apply {
            setBackgroundColor(Style.BG)
            addView(home)
            addView(settings)
            addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        }
        setContentView(root)

        // With the keyboard up there isn't room for everything, so the answer gets the space
        var tallest = 0
        root.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val height = bottom - top
            tallest = maxOf(tallest, height)
            val show = if (height < tallest * 3 / 4) View.GONE else View.VISIBLE
            root.post {
                if (face.visibility != show) {
                    face.visibility = show
                    status.visibility = show
                    steps.visibility = show
                }
            }
        }
    }

    private fun link(words: String, tap: () -> Unit) = label(words, 12f, Style.TEAL).apply {
        setPadding(dp(14), dp(12), 0, dp(12))
        setOnClickListener { tap() }
    }

    private fun tile(value: TextView, name: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
        background = rounded(Style.SURFACE, 12)
        setPadding(0, dp(8), 0, dp(8))
        value.gravity = Gravity.CENTER
        addView(value)
        addView(label(name, 10f, Style.MUTED).apply { gravity = Gravity.CENTER; letterSpacing = 0.15f })
        setOnClickListener { handle("phone status") }
        layoutParams = LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(3); marginEnd = dp(3) }
    }

    private fun showHealth() {
        val h = Health.read(this)
        battery.text = "${h.battery}%"
        memoryFree.text = "%.1fG".format(h.ramFree)
        space.text = "%.0fG".format(h.spaceFree)
        heat.text = "%.0f°".format(h.heat)
    }

    private val healthTick = object : Runnable {
        override fun run() {
            showHealth()
            face.postDelayed(this, 5000)
        }
    }

    private fun buildHome(): View {
        face = FaceView(this).apply { hud = true; setOnClickListener { listen() } }
        status = label("", 12f, Style.MUTED).apply { gravity = Gravity.CENTER; letterSpacing = 0.1f }
        youSaid = label("", 14f, Style.MUTED).apply { gravity = Gravity.CENTER }
        answerText = label("At your service.", 21f).apply { gravity = Gravity.CENTER; setPadding(0, dp(6), 0, 0) }
        steps = label("", 12f, Style.TEAL).apply { typeface = Typeface.MONOSPACE; alpha = 0.8f }
        Trail.onChange = { runOnUiThread { steps.text = Trail.text() } }
        battery = label("", 17f)
        memoryFree = label("", 17f)
        space = label("", 17f)
        heat = label("", 17f)

        val input = EditText(this).apply {
            hint = "Ask Breezy"
            setHintTextColor(Style.MUTED)
            setTextColor(Style.TEXT)
            background = rounded(Style.SURFACE, 28)
            setPadding(dp(20), dp(14), dp(20), dp(14))
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
        }
        val round = ImageButton(this).apply {
            setImageResource(R.drawable.ic_mic)
            background = rounded(Style.TEAL, 28)
            contentDescription = "Talk or send"
        }
        fun submit() {
            val said = input.text.toString()
            if (said.isBlank()) listen()
            else {
                handle(said)
                input.text.clear()
            }
        }
        round.setOnClickListener { submit() }
        input.setOnEditorActionListener { _, _, _ -> submit(); true }
        input.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) =
                round.setImageResource(if (s.isNullOrBlank()) R.drawable.ic_mic else R.drawable.ic_send)
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        val top = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(label("BREEZY", 18f).apply { letterSpacing = 0.3f }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(link("CHATS") { showChats() })
            addView(link("LOG") { showLog() })
            addView(link("SETTINGS") { showSettings(true) })
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(14))
            addView(top)
            addView(LinearLayout(this@MainActivity).apply {
                addView(tile(battery, "BATTERY"))
                addView(tile(memoryFree, "RAM FREE"))
                addView(tile(space, "STORAGE"))
                addView(tile(heat, "TEMP"))
            })
            addView(face, LinearLayout.LayoutParams(-1, dp(270)).apply { topMargin = dp(8) })
            addView(status, LinearLayout.LayoutParams(-1, -2))
            addView(ScrollView(this@MainActivity).apply {
                addView(LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(0, dp(12), 0, 0)
                    addView(youSaid, LinearLayout.LayoutParams(-1, -2))
                    addView(answerText, LinearLayout.LayoutParams(-1, -2))
                })
            }, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(steps, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            addView(LinearLayout(this@MainActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(input, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
                addView(round, LinearLayout.LayoutParams(dp(56), dp(56)))
            })
        }
    }

    /** A full-screen list on top of home, used for chats and the log. */
    private fun showPage(title: String, content: LinearLayout.() -> Unit) {
        closePage()
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
            addView(label("\u2039  $title", 22f).apply {
                setPadding(0, 0, 0, dp(12))
                setOnClickListener { closePage() }
            })
            content()
        }
        page = ScrollView(this).apply {
            setBackgroundColor(Style.BG)
            isClickable = true
            addView(list)
        }
        root.addView(page, root.indexOfChild(bar))
    }

    private fun closePage() {
        page?.let { root.removeView(it) }
        page = null
    }

    private fun showChats(): Unit = showPage("Chats") {
        val sessions = History.sessions(this@MainActivity)
        if (sessions.isEmpty()) addView(detail("No chats yet."))
        for (chat in sessions.take(100)) {
            val first = chat.firstOrNull { it.mine } ?: chat.first()
            addView(row(first.text.take(60), detail("${History.stamp(chat.first().time)}  ·  ${chat.size} messages")) {
                showChat(chat)
            })
        }
        if (sessions.isNotEmpty()) addView(link("DELETE ALL CHATS AND LOGS") {
            AlertDialog.Builder(this@MainActivity).setMessage("Delete every saved chat and the action log?")
                .setPositiveButton("Delete") { _, _ -> History.clear(this@MainActivity); showChats() }
                .setNegativeButton("Cancel", null).show()
        })
    }

    private fun showChat(chat: List<History.Entry>) = showPage(History.stamp(chat.first().time)) {
        for (e in chat) addView(label(e.text, 16f, if (e.mine) Style.BG else Style.TEXT).apply {
            background = rounded(if (e.mine) Style.TEAL else Style.SURFACE, 18)
            setPadding(dp(16), dp(10), dp(16), dp(10))
            maxWidth = resources.displayMetrics.widthPixels * 3 / 4
        }, LinearLayout.LayoutParams(-2, -2).apply {
            gravity = if (e.mine) Gravity.END else Gravity.START
            bottomMargin = dp(8)
        })
    }

    private fun showLog() = showPage("Action log") {
        val done = History.actions(this@MainActivity).asReversed()
        if (done.isEmpty()) addView(detail("Nothing done yet."))
        for (e in done.take(200)) addView(row(e.text, detail(History.stamp(e.time))))
    }

    private fun row(title: String, detail: TextView, extra: View? = null, tap: (() -> Unit)? = null) =
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Style.SURFACE, 18)
            setPadding(dp(18), dp(14), dp(18), dp(14))
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(label(title, 16f))
                addView(detail)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            if (extra != null) addView(extra)
            if (tap != null) setOnClickListener { tap() }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) }
        }

    private fun detail(words: String = "") = label(words, 13f, Style.MUTED)

    private fun heading(words: String) = label(words, 13f, Style.TEAL).apply { setPadding(dp(4), dp(14), 0, dp(8)) }

    private fun buildSettings(): View {
        wakeSwitch = Switch(this).apply {
            setOnClickListener {
                wakeOn = isChecked
                if (wakeOn) resumeWake() else wake.stop()
                showState()
            }
        }
        homeSwitch = Switch(this).apply { setOnClickListener { homeScreen() } }
        brainState = detail()
        dndState = detail()
        brightState = detail()
        overlayState = detail()
        phoneState = detail()
        contactState = detail()
        voiceState = detail()
        earsState = detail()
        speedState = detail()
        cloudState = detail()
        memoryState = detail()
        val pack = Uri.parse("package:$packageName")
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
            addView(label("\u2039  Settings", 22f).apply {
                setPadding(0, 0, 0, dp(12))
                setOnClickListener { showSettings(false) }
            })
            addView(heading("LISTENING"))
            addView(row("Hey Breezy in this app", detail("Listens while Breezy is open"), wakeSwitch))
            addView(row("Hey Breezy everywhere", detail("Home screen and other apps"), homeSwitch))
            addView(row("Only my voice", voiceState) { myVoice() })
            addView(row("Offline hearing", earsState) { ears() })
            addView(heading("BRAIN"))
            addView(row("On-phone brain", brainState) { brain() })
            addView(row("Your own AI key", cloudState) { cloudDialog() })
            addView(row("Memory", memoryState) { memoryDialog() })
            addView(heading("ACCESS"))
            addView(row("Show over other apps", overlayState) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pack))
            })
            addView(row("Do not disturb", dndState) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            })
            addView(row("Screen brightness", brightState) {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pack))
            })
            addView(row("Making and ending calls", phoneState) {
                requestPermissions(arrayOf(Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.CALL_PHONE), 2)
            })
            addView(row("Contacts, for calls and messages", contactState) {
                requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 5)
            })
            addView(heading("SPEED"))
            addView(row("Last command", speedState))
            addView(heading("CREDITS"))
            addView(detail("Voice: \"Jenny\" (Dioco Jenny TTS dataset), run with Piper and sherpa-onnx. Speech recognition: NVIDIA Parakeet TDT 0.6B v2 (CC BY 4.0) and Silero VAD."))
            addView(heading("PRIVACY"))
            addView(detail("Actions and the brain run on this phone. With Offline hearing on, your voice never leaves it. With Google, it may."))
        }
        return ScrollView(this).apply {
            setBackgroundColor(Style.BG)
            isClickable = true
            addView(page)
        }
    }

    private fun showSettings(show: Boolean) {
        settings.visibility = if (show) View.VISIBLE else View.GONE
        home.visibility = if (show) View.GONE else View.VISIBLE
        showState()
    }

    @Deprecated("simple back handling is enough here")
    override fun onBackPressed() {
        if (bar.isOpen) bar.close()
        else if (page != null) closePage()
        else if (settings.visibility == View.VISIBLE) showSettings(false)
        else @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun showAccess() {
        fun words(ok: Boolean) = if (ok) "Allowed" else "Tap to allow"
        overlayState.text = words(Settings.canDrawOverlays(this))
        dndState.text = words(getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted)
        brightState.text = words(Settings.System.canWrite(this))
        contactState.text = words(checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
        phoneState.text = words(listOf(Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.CALL_PHONE)
            .all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED })
        showEars()
        speedState.text = Timing.summary()
        memoryState.text = "${Memory.all(this).size} saved. Tap to see or delete."
        cloudState.text = if (Cloud.on(this)) "On: ${Cloud.model(this)}. Chat is sent to this service."
            else "Off. Tap to use a bigger model."
        if (!learning) voiceState.text =
            if (VoiceMatch.enrolled(this)) "On. Tap to turn off." else "Off. Tap and say Hey Breezy 3 times."
    }

    /** null means go back to resting. */
    private fun mood(next: FaceView.Mood?) = runOnUiThread {
        face.mood = next ?: if (wakeOn && hasMic()) FaceView.Mood.IDLE else FaceView.Mood.OFF
    }

    private fun say(words: String, mine: Boolean) {
        if (mine) {
            youSaid.text = words
            answerText.text = "…"
        } else answerText.text = words
        showHealth()
    }

    private fun handle(said: String, done: (String) -> Unit = {}) {
        say(said, true)
        mood(FaceView.Mood.THINKING)
        Assistant.handle(this, actions, said) { reply ->
            say(reply, false)
            mood(null)
            voice?.speak(reply)
            done(reply)
        }
    }

    private fun cloudDialog() {
        fun field(hintText: String, value: String) = EditText(this).apply {
            hint = hintText
            setText(value)
            isSingleLine = true
        }
        val url = field("Address, e.g. https://api.openai.com/v1", Cloud.url(this))
        val model = field("Model name", Cloud.model(this))
        val key = field(if (Cloud.on(this)) "Key (blank keeps the saved one)" else "API key", "").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        val form = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(url)
            addView(model)
            addView(key)
        }
        AlertDialog.Builder(this)
            .setTitle("Your own AI key")
            .setMessage("What you say (when it isn't a simple command) goes to this service.")
            .setView(form)
            .setPositiveButton("Save") { _, _ ->
                val problem = Cloud.save(this, url.text.toString(), model.text.toString(), key.text.toString())
                showState()
                if (problem != null) cloudState.text = problem
            }
            .setNegativeButton("Cancel", null)
            .setNeutralButton("Remove") { _, _ -> Cloud.forget(this); showState() }
            .show()
    }

    private fun memoryDialog() {
        val notes = Memory.all(this).asReversed()
        val dialog = AlertDialog.Builder(this)
            .setTitle(if (notes.isEmpty()) "Nothing saved yet" else "Tap one to delete it")
            .setItems(notes.toTypedArray()) { _, i ->
                Memory.remove(this, notes[i])
                showState()
                memoryDialog()
            }
            .setNegativeButton("Close", null)
        if (notes.isNotEmpty()) dialog.setNeutralButton("Delete all") { _, _ -> Memory.clear(this); showState() }
        dialog.show()
    }

    private fun showEars() {
        earsState.text = when {
            Ears.downloading -> "Downloading ${Ears.progress}%. Keep the app open."
            !Ears.ready(this) -> "Using Google. Tap to download (660 MB, use Wi-Fi)"
            Ears.switchedOn(this) -> "On, works without internet. Tap to use Google."
            else -> "Off, using Google. Tap to turn on."
        }
    }

    private fun ears() {
        if (Ears.downloading) return
        if (Ears.ready(this)) {
            Ears.switch(this, !Ears.switchedOn(this))
            Ears.warm(this)
            showEars()
            return
        }
        Ears.download(this, onProgress = { showEars() }, onDone = { error ->
            showEars()
            if (error == null) Ears.warm(this)
            say(if (error == null) "I can hear you offline now." else "Download failed: $error", false)
        })
        showEars()
    }

    private fun showBrain() {
        brainState.text = when {
            Brain.downloading -> "Downloading ${Brain.progress}%. Keep the app open."
            Brain.ready(this) -> "Ready"
            else -> "Tap to download (550 MB, use Wi-Fi)"
        }
    }

    private fun brain() {
        if (Brain.downloading || Brain.ready(this)) return
        Brain.download(this, onProgress = { showBrain() }, onDone = { error ->
            showBrain()
            if (error == null) Brain.warm(this)
            say(if (error == null) "My brain is ready." else "Download failed: $error", false)
        })
        showBrain()
    }

    private fun myVoice() {
        if (learning) return
        if (VoiceMatch.enrolled(this)) {
            VoiceMatch.forget(this)
            showState()
            return
        }
        if (!hasMic()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
            return
        }
        learning = true
        face.removeCallbacks(resume)
        wake.stop()
        Thread {
            val problem = VoiceMatch.enroll(this) { words -> runOnUiThread { voiceState.text = words } }
            runOnUiThread {
                learning = false
                showState()
                if (problem != null) voiceState.text = problem
                resumeWake()
            }
        }.start()
    }

    private fun hasMic() =
        checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun resumeWake() {
        if (!wakeOn || learning || (bar.isOpen && !bar.isResting)) return
        if (hasMic()) wake.start()
        else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
    }

    private fun showState() {
        val active = wakeOn && hasMic()
        face.mood = if (active) FaceView.Mood.IDLE else FaceView.Mood.OFF
        status.text = if (active) "Say \"Hey Breezy\"" else "Tap the mic to talk"
        wakeSwitch.isChecked = wakeOn
        homeSwitch.isChecked = WakeService.instance != null
        showAccess()
    }

    override fun onResume() {
        super.onResume()
        face.post(healthTick)
        WakeService.appVisible = true
        WakeService.instance?.pause()
        // Let spoken replies finish before the mic opens again
        face.postDelayed(resume, 800)
        showState()
        showBrain()
        Brain.warm(this)
        Ears.warm(this)
    }

    override fun onPause() {
        bar.close()
        face.removeCallbacks(resume)
        wake.stop()
        WakeService.appVisible = false
        face.postDelayed({ if (!WakeService.appVisible) WakeService.instance?.resume() }, 1000)
        face.removeCallbacks(healthTick)
        super.onPause()
    }

    private val resume = Runnable { resumeWake(); showState() }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 3 && !hasMic()) wakeOn = false
        showState()
    }

    private fun listen() {
        if (bar.isOpen) {
            bar.wakeUp()
            return
        }
        if (!hasMic()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
            return
        }
        voice?.stop()
        face.removeCallbacks(resume)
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
            homeSwitch.isChecked = false
            return
        }
        homeSwitch.isChecked = false
        if (!hasMic()) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 4)
        }
        startForegroundService(Intent(this, WakeService::class.java))
        homeSwitch.isChecked = true
    }
}
