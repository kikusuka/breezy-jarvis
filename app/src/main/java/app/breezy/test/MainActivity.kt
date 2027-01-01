package app.breezy.test

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.app.NotificationManager
import android.content.Intent
import android.app.role.RoleManager
import android.content.pm.PackageManager
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.PopupWindow
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import app.breezy.test.Gestures.Swipe

class MainActivity : Activity() {
    private var voice: Voice? = null
    private lateinit var wake: WakeListener
    private lateinit var face: FaceView
    private lateinit var status: TextView
    private var wakeOn = true
    private lateinit var bar: ListenBar
    private lateinit var actions: Actions
    private lateinit var greeting: TextView
    private lateinit var question: TextView
    private lateinit var chips: View
    private lateinit var talk: LinearLayout
    private lateinit var talkScroll: ScrollView
    private var pending: TextView? = null
    private var typing = false
    private lateinit var steps: TextView
    private lateinit var root: FrameLayout
    private var page: View? = null
    private lateinit var home: View
    private lateinit var settings: View
    private lateinit var wakeSwitch: Switch
    private lateinit var homeSwitch: Switch
    private lateinit var brainState: TextView
    private lateinit var dndState: TextView
    private lateinit var handsState: TextView
    private lateinit var brightState: TextView
    private lateinit var overlayState: TextView
    private lateinit var phoneState: TextView
    private lateinit var contactState: TextView
    private lateinit var voiceState: TextView
    private lateinit var earsState: TextView
    private lateinit var speedState: TextView
    private lateinit var cloudState: TextView
    private lateinit var agentState: TextView
    private lateinit var memoryState: TextView
    private var learning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Crash.watch(this)
        Crash.report(this)
        Style.use(this)
        // Dark status bar icons on the bright sky
        @Suppress("DEPRECATION")
        if (Style.bright) window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
            View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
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
        if (intent.getBooleanExtra("screen_calls", false)) askToScreenCalls()
        home = buildHome()
        settings = buildSettings().apply { visibility = View.GONE }
        root = FrameLayout(this).apply {
            setBackgroundColor(Style.BG)
            addView(sky())
            addView(FrameLayout(this@MainActivity).apply {
                addView(home)
                addView(settings)
                addView(bar, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
                keepClearOfSystemBars(this)
            })
        }
        setContentView(root)
        Finder.restore(this)
        warnNoLock()
        Canary.gate(this) {
            if (!getSharedPreferences("look", MODE_PRIVATE).getBoolean("welcomed", false)) welcome()
        }

        // With the keyboard up there isn't room for everything, so the answer gets the space
        var tallest = 0
        (root.getChildAt(1)).addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val height = bottom - top
            tallest = maxOf(tallest, height)
            typing = height < tallest * 3 / 4
            root.post { arrange() }
        }
    }

    private var downX = 0f
    private var downY = 0f
    private var swiped = false
    private var onFace = false
    private var onInput = false
    private var input: View? = null

    private fun askToScreenCalls() {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 5)
        }
        if (Build.VERSION.SDK_INT < 29) return
        val roles = getSystemService(RoleManager::class.java)
        if (!roles.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
            startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), 8)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("screen_calls", false)) askToScreenCalls()
    }

    private fun within(view: View?, e: MotionEvent): Boolean {
        if (view == null || !view.isShown) return false
        val box = Rect()
        return view.getGlobalVisibleRect(box) && box.contains(e.rawX.toInt(), e.rawY.toInt())
    }

    // Swipes only move around or start listening. Nothing is sent, deleted or changed by one.
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            downX = e.rawX
            downY = e.rawY
            swiped = false
            onFace = page == null && within(face, e)
            onInput = within(input, e)
        }
        if (e.actionMasked == MotionEvent.ACTION_UP && !swiped && !bar.isOpen && !onInput) {
            val d = resources.displayMetrics.density
            val swipe = Gestures.read((e.rawX - downX) / d, (e.rawY - downY) / d, e.eventTime - e.downTime)
            if (swipe != null && act(swipe)) {
                // Stops the finger lifting from also counting as a tap
                val cancel = MotionEvent.obtain(e).apply { action = MotionEvent.ACTION_CANCEL }
                super.dispatchTouchEvent(cancel)
                cancel.recycle()
                return true
            }
        }
        return super.dispatchTouchEvent(e)
    }

    private var openedBy: Swipe? = null

    /** On Breezy: up to talk, down to clear. On home: left for chats, right for settings. The opposite swipe goes back. */
    private fun act(swipe: Swipe): Boolean {
        val away = page != null || settings.visibility == View.VISIBLE
        if (away) {
            val back = if (openedBy == Swipe.RIGHT) Swipe.LEFT else Swipe.RIGHT
            if (swipe != back) return false
            if (page != null) closePage() else showSettings(false)
            openedBy = null
            return true
        }
        when {
            swipe == Swipe.LEFT -> { openedBy = swipe; showChats() }
            swipe == Swipe.RIGHT -> { openedBy = swipe; showSettings(true) }
            swipe == Swipe.UP && onFace -> listen()
            swipe == Swipe.DOWN && onFace -> {
                voice?.stop()
                talk.removeAllViews()
                pending = null
                arrange()
            }
            else -> return false
        }
        return true
    }

    /** Big wisp and suggestions at first; once you talk, the chat gets the room. */
    private fun arrange() {
        val started = talk.childCount > 0
        val intro = if (started || typing) View.GONE else View.VISIBLE
        for (v in listOf(greeting, question, chips)) if (v.visibility != intro) v.visibility = intro
        talkScroll.visibility = if (started) View.VISIBLE else View.GONE
        face.visibility = if (typing) View.GONE else View.VISIBLE
        status.visibility = if (typing) View.GONE else View.VISIBLE
        steps.visibility = if (typing || !started) View.GONE else View.VISIBLE
        val tall = dp(if (started) 170 else 300)
        if (face.layoutParams.height != tall) face.layoutParams = face.layoutParams.apply { height = tall }
    }

    private fun sky() = ImageView(this).apply {
        setImageResource(Style.sky)
        scaleType = ImageView.ScaleType.CENTER_CROP
    }

    /** A scrolling screen with the sky standing still behind it. */
    private fun skyPage(content: View) = FrameLayout(this).apply {
        isClickable = true
        addView(sky())
        addView(ScrollView(this@MainActivity).apply { addView(content) })
    }

    private fun title(words: String, back: () -> Unit) = label("\u2039  $words", 26f).apply {
        typeface = font(true)
        setPadding(0, dp(4), 0, dp(10))
        setOnClickListener { back() }
    }

    private fun link(words: String, tap: () -> Unit) = label(words, 12f, Style.TEAL).apply {
        setPadding(dp(14), dp(12), 0, dp(12))
        setOnClickListener { tap() }
    }

    private val SAVE_LOG = 41

    private fun showJournal() {
        val text = Journal.recent(filesDir, 300).ifEmpty { "Nothing yet." }
        val view = android.widget.ScrollView(this).apply {
            addView(android.widget.TextView(this@MainActivity).apply {
                this.text = text
                textSize = 12f
                setPadding(dp(16), dp(8), dp(16), dp(8))
                setTextIsSelectable(true)
            })
        }
        AlertDialog.Builder(this).setTitle("Full log").setView(view)
            .setPositiveButton("Save all") { _, _ ->
                startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                    .setType("text/plain").putExtra(Intent.EXTRA_TITLE, "breezy-log.txt"), SAVE_LOG)
            }
            .setNeutralButton("Delete") { _, _ ->
                AlertDialog.Builder(this).setMessage("Delete the whole log? This can't be undone.")
                    .setPositiveButton("Delete") { _, _ -> Journal.clear(filesDir) }
                    .setNegativeButton("Keep", null).show()
            }
            .setNegativeButton("Close", null).show()
    }

    // Touching Breezy means you've found the phone
    override fun onUserInteraction() {
        Finder.stop()
    }

    private fun userName() = Memory.all(this).firstNotNullOfOrNull {
        Regex("(?i)my name is (\\w+)").find(it)?.groupValues?.get(1)
    }

    private fun chip(words: String, tap: () -> Unit) = label(words, 14f).apply {
        background = crayon(Style.pill)
        gravity = Gravity.CENTER
        setPadding(dp(20), dp(10), dp(20), dp(10))
        setOnClickListener { tap() }
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dp(5); marginEnd = dp(5) }
    }

    private fun menu(anchor: View) {
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(4))
        }
        val popup = PopupWindow(list, dp(190), -2, true)
        fun item(name: String, open: () -> Unit) = list.addView(label(name, 16f).apply {
            background = crayon(Style.pill)
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(14), dp(16), dp(14))
            setOnClickListener { popup.dismiss(); open() }
        }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
        item("chats") { openedBy = null; showChats() }
        item("action log") { showLog() }
        item("settings") { openedBy = null; showSettings(true) }
        popup.setBackgroundDrawable(rounded(Style.BG, 28))
        popup.elevation = dp(8).toFloat()
        popup.showAsDropDown(anchor, 0, 0, Gravity.END)
    }

    private fun bubble(words: String, mine: Boolean): TextView {
        val view = label(words, 16f, if (mine) Style.INK else Style.TEXT).apply {
            background = crayon(if (mine) R.drawable.pill_blue else Style.pill)
            setPadding(dp(20), dp(12), dp(20), dp(12))
            maxWidth = resources.displayMetrics.widthPixels * 3 / 4
        }
        talk.addView(view, LinearLayout.LayoutParams(-2, -2).apply {
            gravity = if (mine) Gravity.END else Gravity.START
            bottomMargin = dp(8)
        })
        while (talk.childCount > 20) talk.removeViewAt(0)
        arrange()
        talkScroll.post { talkScroll.fullScroll(View.FOCUS_DOWN) }
        return view
    }

    private fun buildHome(): View {
        face = FaceView(this).apply { onCloud = true; setOnClickListener { listen() } }
        status = label("", 13f, Style.MUTED).apply { gravity = Gravity.CENTER }
        greeting = label("HI THERE", 30f).apply { gravity = Gravity.CENTER; typeface = font(true) }
        question = label("what's on your mind?", 16f, Style.MUTED).apply { gravity = Gravity.CENTER }
        steps = label("", 12f, Style.TEAL).apply { gravity = Gravity.CENTER; isSingleLine = true }
        Trail.onChange = { runOnUiThread { steps.text = Trail.last() } }
        talk = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        talkScroll = ScrollView(this).apply {
            addView(talk)
            visibility = View.GONE
        }

        val input = EditText(this).apply {
            hint = "type to breezy"
            typeface = font()
            textSize = 16f
            setHintTextColor(Style.MUTED)
            setTextColor(Style.TEXT)
            background = crayon(Style.pill)
            setPadding(dp(24), dp(16), dp(24), dp(16))
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_SEND
        }
        this.input = input
        val round = ImageButton(this).apply {
            setImageResource(R.drawable.ic_mic)
            setColorFilter(Style.INK)
            background = crayon(R.drawable.round_blue)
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
        // Suggestions that need your details are only started for you to finish
        fun start(words: String) {
            input.setText(words)
            input.setSelection(words.length)
            input.requestFocus()
            getSystemService(InputMethodManager::class.java).showSoftInput(input, 0)
        }
        fun pair(a: View, b: View) = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(8), 0, 0)
            addView(a)
            addView(b)
        }
        chips = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(16), 0, 0)
            addView(pair(chip("set an alarm") { start("set an alarm for ") }, chip("how's my phone?") { handle("phone status") }))
            addView(pair(chip("call someone") { start("call ") }, chip("just chat") { start("") }))
        }

        val more = label("\u22EE", 26f, Style.MUTED).apply {
            gravity = Gravity.CENTER
            contentDescription = "Menu"
            setPadding(dp(16), dp(4), dp(8), dp(4))
            setOnClickListener { menu(it) }
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(10), dp(18), dp(14))
            addView(more, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.END })
            addView(face, LinearLayout.LayoutParams(-1, dp(300)))
            addView(steps, LinearLayout.LayoutParams(-1, -2))
            addView(status, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            addView(greeting, LinearLayout.LayoutParams(-1, -2))
            addView(question, LinearLayout.LayoutParams(-1, -2))
            addView(chips, LinearLayout.LayoutParams(-1, -2))
            // Takes the spare room, so the input stays at the bottom
            addView(FrameLayout(this@MainActivity).apply { addView(talkScroll) },
                LinearLayout.LayoutParams(-1, 0, 1f).apply { bottomMargin = dp(8) })
            addView(LinearLayout(this@MainActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(input, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
                addView(round, LinearLayout.LayoutParams(dp(68), dp(68)))
            })
        }
    }

    /** A full-screen list on top of home, used for chats and the log. */
    private fun showPage(title: String, content: LinearLayout.() -> Unit) {
        closePage()
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
            addView(title(title) { closePage() })
            content()
        }
        page = skyPage(list)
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
            AlertDialog.Builder(this@MainActivity).setMessage("Delete every saved chat, the action log and the full log?")
                .setPositiveButton("Delete") { _, _ -> History.clear(this@MainActivity); Journal.clear(filesDir); showChats() }
                .setNegativeButton("Cancel", null).show()
        })
    }

    private fun showChat(chat: List<History.Entry>) = showPage(History.stamp(chat.first().time)) {
        for (e in chat) addView(label(e.text, 16f, if (e.mine) Style.INK else Style.TEXT).apply {
            background = crayon(if (e.mine) R.drawable.pill_blue else Style.pill)
            setPadding(dp(20), dp(12), dp(20), dp(12))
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
            background = crayon(Style.card)
            setPadding(dp(22), dp(16), dp(22), dp(16))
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

    private fun heading(words: String) = label(words, 17f, Style.TEXT).apply {
        typeface = font(true)
        setPadding(dp(6), dp(20), 0, dp(10))
    }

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
        handsState = detail()
        brightState = detail()
        overlayState = detail()
        phoneState = detail()
        contactState = detail()
        voiceState = detail()
        earsState = detail()
        speedState = detail()
        cloudState = detail()
        agentState = detail()
        memoryState = detail()
        val pack = Uri.parse("package:$packageName")
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(20), dp(32))
            addView(title("settings") { showSettings(false) })
            addView(FaceView(this@MainActivity), LinearLayout.LayoutParams(-1, dp(110)))
            addView(heading("talking to me"))
            addView(row("Hey Breezy in this app", detail("I listen while I'm open"), wakeSwitch))
            addView(row("Hey Breezy everywhere", detail("Home screen and other apps too"), homeSwitch))
            addView(row("Only my voice", voiceState) { myVoice() })
            val wakePrefs = getSharedPreferences("wake", MODE_PRIVATE)
            fun darkText() = if (wakePrefs.getBoolean("dark", false)) "On. Uses more battery. Tap to turn off."
                else "Off. Turn on so I can hear you when the screen is dark."
            val darkState = detail(darkText())
            addView(row("Listen with screen off", darkState) {
                wakePrefs.edit().putBoolean("dark", !wakePrefs.getBoolean("dark", false)).apply()
                darkState.text = darkText()
            })
            addView(row("Swipes", detail("On me: up to talk, down to clear. On home: left for chats, right for settings. Swipe back the other way.")))
            val heads = Switch(this@MainActivity).apply {
                isChecked = HeadsUp.on(this@MainActivity)
                setOnCheckedChangeListener { _, on -> HeadsUp.set(this@MainActivity, on); showState() }
            }
            headsState = detail(headsStatus())
            addView(row("Heads-ups", headsState!!, heads))
            addView(row("Offline hearing", earsState) { ears() })
            if (Link.supported) {
                addView(heading("my laptop"))
                linkState = detail(Link.status(this@MainActivity))
                addView(row("Link my laptop", linkState!!) {
                    Link.scan(this@MainActivity)
                })
                unlinkRow = row("Unlink", detail("Forget the laptop on this phone")) {
                    Link.forget(this@MainActivity)
                    android.widget.Toast.makeText(this@MainActivity, "Unlinked. Also press forget on the laptop.", android.widget.Toast.LENGTH_LONG).show()
                    showState()
                }
                addView(unlinkRow)
            }
            addView(heading("how I think"))
            addView(row("On-phone brain", brainState) { brain() })
            addView(row("Your own AI key", cloudState) { cloudDialog() })
            addView(row("What I remember", memoryState) { memoryDialog() })
            addView(row("Open-ended tasks", agentState) { openTasks() })
            addView(heading("what I can touch"))
            if (resources.getBoolean(R.bool.app_control)) {
                addView(row("Use apps for me", handsState) {
                    AlertDialog.Builder(this@MainActivity)
                        .setTitle("Before you turn this on")
                        .setMessage("Payment and banking apps may refuse to work while this access is on. Say \"payment mode\" to switch it off before paying. You can turn it on again here.")
                        .setPositiveButton("Open settings") { _, _ ->
                            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                        }
                        .setNegativeButton("Not now", null)
                        .show()
                })
                addView(row("Payments and safety", detail("Read this before you pay for anything")) {
                    Canary.guide(this@MainActivity) { showState() }
                })
            }
            addView(row("Show over other apps", overlayState) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pack))
            })
            addView(row("Calls", phoneState) {
                requestPermissions(arrayOf(Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.CALL_PHONE), 2)
            })
            calendarState = detail(calendarStatus())
            addView(row("Calendar", calendarState!!) {
                requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 6)
            })
            addView(row("Privacy policy", detail("What stays on your phone, and what doesn't")) {
                startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://github.com/kikusuka/breezy-jarvis/blob/main/PRIVACY.md")))
            })
            addView(row("Full log", detail("Everything I heard, said and did. Stays on this phone")) { showJournal() })
            addView(row("Call rules", detail("Say: only let amma's calls through for an hour")) { askToScreenCalls() })
            addView(row("Contacts", contactState) {
                requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS), 5)
            })
            addView(row("Do not disturb", dndState) {
                startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            })
            addView(row("Screen brightness", brightState) {
                startActivity(Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, pack))
            })
            if (!Canary.on(this@MainActivity)) addView(heading("how I look"))
            val choices = listOf("auto", "day", "evening", "night")
            val chosen = Style.choice(this@MainActivity)
            if (!Canary.on(this@MainActivity)) addView(row("Sky", detail(if (chosen == "auto") "Follows the time of day. Tap to change."
                else "Always $chosen. Tap to change.")) {
                Style.choose(this@MainActivity, choices[(choices.indexOf(chosen) + 1) % choices.size])
                recreate()
            })
            addView(heading("about"))
            addView(row("Made by Breezy Labs", detail("breezy-labs.wispbyte.org")) { website() })
            addView(row("Set me up again", detail("The welcome steps")) {
                showSettings(false)
                welcome()
            })
            addView(row("Your privacy", detail("Actions and the on-phone brain stay on this phone. With Offline hearing on, your voice does too; with Google, it may not. With your own AI key, chat goes to that service. With Open-ended tasks on, so does the text on screens I work with.")))
            addView(row("Last command speed", speedState))
            addView(row("Credits", detail("Voice: \"Jenny\" (Dioco Jenny TTS dataset), run with Piper and sherpa-onnx. Speech recognition: NVIDIA Parakeet TDT 0.6B v2 (CC BY 4.0) and Silero VAD. Pronunciation: espeak-ng (GPL 3.0). On-phone brain: MediaPipe and Qwen2.5 (Apache 2.0). QR scanning: ZXing (Apache 2.0). Font: Comic Relief (SIL Open Font License). Full list: github.com/kikusuka/breezy-jarvis")))
        }
        return skyPage(page)
    }

    /** Newer Android draws under the status bar and keyboard: the sky may, the controls mustn't. */
    private fun keepClearOfSystemBars(content: View) {
        if (android.os.Build.VERSION.SDK_INT < 35) return
        content.setOnApplyWindowInsetsListener { view, insets ->
            val taken = insets.getInsets(android.view.WindowInsets.Type.systemBars() or
                android.view.WindowInsets.Type.displayCutout() or android.view.WindowInsets.Type.ime())
            val params = view.layoutParams as FrameLayout.LayoutParams
            params.setMargins(taken.left, taken.top, taken.right, taken.bottom)
            view.layoutParams = params
            android.view.WindowInsets.CONSUMED
        }
    }

    /** Without a screen lock, the locked-phone protection can't work. Said once. */
    private fun warnNoLock() {
        val look = getSharedPreferences("look", MODE_PRIVATE)
        if (getSystemService(android.app.KeyguardManager::class.java).isDeviceSecure || look.getBoolean("warned_lock", false)) return
        look.edit().putBoolean("warned_lock", true).apply()
        AlertDialog.Builder(this).setTitle("Set a screen lock")
            .setMessage("Without one, anyone holding your phone can use me. Add a PIN or fingerprint in your phone's settings.")
            .setPositiveButton("Okay", null).show()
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

    private var unlinkRow: View? = null
    private var linkState: TextView? = null
    private var headsState: TextView? = null
    private var calendarState: TextView? = null

    private fun calendarAllowed() = checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    private fun calendarStatus() = if (calendarAllowed()) "✓ Allowed" else "Not allowed yet. Tap to allow."
    private fun headsStatus(): String {
        if (!HeadsUp.on(this)) return "Off. I can speak up before events and when the battery is low."
        val missing = listOfNotNull(
            if (WakeService.instance == null) "Hey Breezy everywhere" else null,
            if (!calendarAllowed()) "Calendar (below)" else null)
        return if (missing.isEmpty()) "✓ On and watching" else "Waiting for: ${missing.joinToString(" and ")}"
    }

    private fun showAccess() {
        // Nothing to unlink until a laptop is linked
        linkState?.text = Link.status(this)
        headsState?.text = headsStatus()
        calendarState?.text = calendarStatus()
        unlinkRow?.visibility = if (Link.paired(this)) View.VISIBLE else View.GONE
        fun words(ok: Boolean) = if (ok) "Allowed" else "Tap to allow"
        handsState.text = if (HandsService.instance != null) "Allowed. Try: open youtube and search for lo-fi"
            else "Tap, then turn on ${getString(R.string.app_name)}"
        overlayState.text = words(Settings.canDrawOverlays(this))
        dndState.text = words(getSystemService(NotificationManager::class.java).isNotificationPolicyAccessGranted)
        brightState.text = words(Settings.System.canWrite(this))
        contactState.text = words(checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED)
        phoneState.text = words(listOf(Manifest.permission.ANSWER_PHONE_CALLS, Manifest.permission.CALL_PHONE)
            .all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED })
        showEars()
        speedState.text = Timing.summary()
        memoryState.text = "${Memory.all(this).size} saved. Tap to see or delete."
        agentState.text = when {
            !Agent.enabled(this) -> "Off. Let your AI work through longer tasks."
            !Cloud.on(this) -> "Add your own AI key first."
            !resources.getBoolean(R.bool.app_control) -> "On. Your AI chains phone actions. It never sees your screen."
            HandsService.instance == null -> "Turn on \"Use apps for me\" below."
            else -> "On. Screen text goes to your AI during tasks."
        }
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
            bubble(words, true)
            pending = bubble("\u2026", false)
        } else {
            val waiting = pending
            if (waiting != null) waiting.text = words else bubble(words, false)
            pending = null
            talkScroll.post { talkScroll.fullScroll(View.FOCUS_DOWN) }
        }
    }

    private fun said(words: String) {
        say(words, false)
        voice?.speak(words)
    }

    private fun website() = startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://breezy-labs.wispbyte.org")))

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val where = data?.data
        if (requestCode == SAVE_LOG) {
            if (resultCode != RESULT_OK || where == null) return
            try { contentResolver.openOutputStream(where)?.use { Journal.export(filesDir, it) } }
            catch (e: Exception) { android.widget.Toast.makeText(this, "Couldn't save the log.", android.widget.Toast.LENGTH_LONG).show() }
            return
        }
        if (!Link.onScan(this, requestCode, resultCode, data) { showState() }) super.onActivityResult(requestCode, resultCode, data)
    }

    private fun handle(said: String, done: (String) -> Unit = {}) {
        say(said, true)
        mood(FaceView.Mood.THINKING)
        Assistant.handle(this, actions, said) { reply ->
            say(reply, false)
            mood(null)
            voice?.speak(reply)
            done(reply)
            Link.askPending(this) { said(it) }
        }
    }

    /** First run: the few things Breezy needs, one tap each. */
    private fun welcome() {
        getSharedPreferences("look", MODE_PRIVATE).edit().putBoolean("welcomed", true).apply()
        showPage("welcome") {
            fun step(title: String, why: String, tap: () -> Unit) =
                addView(row(title, label(why, 13f, Style.MUTED), null, tap))
            addView(label("Hi, I'm Breezy. Tap each one you'd like. You can skip any and change it later in settings.", 16f)
                .apply { setPadding(dp(6), 0, dp(6), dp(14)) })
            step("1. Your name", "So I can say hi properly") { askName() }
            step("2. Microphone", "So I can hear you") {
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 3)
            }
            step("3. Hey Breezy everywhere", "Call me from any screen. I may ask to show over other apps first.") {
                homeScreen()
            }
            step("4. Calls and contacts", "So \"call amma\" works") {
                requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE,
                    Manifest.permission.ANSWER_PHONE_CALLS), 5)
            }
            step("5. Calendar", "For your morning briefing") {
                requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 6)
            }
            step("6. My on-phone brain", "For chatting. A download of about 550 MB, so use Wi-Fi. Progress shows in settings.") {
                brain()
            }
            step("All done", "Try saying: good morning") { closePage() }
            addView(label("made by Breezy Labs", 13f, Style.MUTED).apply { setPadding(dp(6), dp(16), dp(6), 0) })
        }
    }

    private fun askName() {
        val box = EditText(this).apply { hint = "your name"; isSingleLine = true }
        AlertDialog.Builder(this)
            .setTitle("What should I call you?")
            .setView(box)
            .setPositiveButton("Save") { _, _ ->
                val name = box.text.toString().trim().substringBefore(' ').filter { it.isLetter() }
                if (name.isNotEmpty()) {
                    Memory.all(this).filter { it.startsWith("my name is", true) }.forEach { Memory.remove(this, it) }
                    Memory.add(this, "my name is $name")
                    greeting.text = "HI ${name.uppercase()}"
                }
            }
            .setNegativeButton("Skip", null)
            .show()
    }

    private fun openTasks() {
        if (Agent.enabled(this)) {
            Agent.enable(this, false)
            Agent.cancel()
            showState()
            return
        }
        AlertDialog.Builder(this)
            .setTitle("Open-ended tasks")
            .setMessage(if (!resources.getBoolean(R.bool.app_control))
                "Your AI chooses which phone actions to use, such as alarms, directions, searches and music. What you ask is sent to your AI service. It can't see your screen or tap anything."
                else "Your AI chooses the steps and I carry them out. During a task, the text on the screen of the app being used is sent to your AI service. That can include private messages.\n\nI never read money, password or system apps, and I ask before sending, buying, deleting or calling. Those checks can't catch everything, so watch me work.")
            .setPositiveButton("Turn on") { _, _ ->
                Agent.enable(this, true)
                showState()
            }
            .setNegativeButton("Not now", null)
            .show()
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
        status.text = if (active) "say \"hey breezy\"" else "tap the mic to talk"
        wakeSwitch.isChecked = wakeOn
        homeSwitch.isChecked = WakeService.instance != null
        showAccess()
    }

    override fun onResume() {
        super.onResume()
        face.post { Link.askPending(this) { said(it) } }
        // The sky may have moved on while Breezy was away
        if (Style.now(this) != Style.phase) recreate()
        greeting.text = userName()?.let { "HI ${it.uppercase()}" } ?: "HI THERE"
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
