package app.breezy.test

import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Breezy's own bottom bar. It listens until nothing has happened for 3 minutes, then rests:
 * still on screen, but small and with the speech service off. Only the X or "bye" closes it.
 */
class ListenBar(
    context: Context,
    private val onHeard: (String, (String?) -> Unit) -> Unit,
    private val onClosed: () -> Unit,
    /** The bar stopped listening, so the wake word can take the mic. */
    private val onRest: () -> Unit,
    /** The bar wants the mic back. */
    private val onWakeUp: () -> Unit
) : LinearLayout(context.also { Style.use(it) }) {
    private val idleAfter = 3 * 60 * 1000L
    private val face = FaceView(context)
    private val words = TextView(context).apply {
        textSize = 19f
        typeface = context.font()
        gravity = Gravity.CENTER
        setTextColor(Style.TEXT)
    }
    private val steps = TextView(context).apply {
        textSize = 12f
        typeface = context.font()
        gravity = Gravity.CENTER
        setTextColor(Style.TEAL)
        visibility = View.GONE
    }
    private var recognizer: SpeechRecognizer? = null
    private var hints = ArrayList<String>()
    private var lastActive = 0L
    private val listenAgain: Runnable = object : Runnable {
        override fun run() {
            if (!isOpen || isResting) return
            // Don't open the mic while Breezy is still talking
            if (Voice.busy) postDelayed(this, 300) else listen()
        }
    }
    private val restLater = Runnable { rest() }
    private val closeLater = Runnable { close() }
    private val leaves = Regex("^(Opening |Calling |Here's |Message to )|tap save\\.$")
    private val goodbye = Regex("^(stop|bye|goodbye|thanks|thank you|that's all|close)( breezy)?$", RegexOption.IGNORE_CASE)

    val isOpen get() = visibility == View.VISIBLE
    var isResting = false
        private set

    init {
        orientation = VERTICAL
        setPadding(context.dp(24), context.dp(4), context.dp(24), context.dp(28))
        val r = context.dp(32).toFloat()
        background = GradientDrawable().apply {
            setColor(Style.SURFACE)
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setStroke(context.dp(1), 0x558CC8F0)
        }
        elevation = 24f
        val cross = context.label("\u2715", 18f, Style.MUTED).apply {
            gravity = Gravity.END
            contentDescription = "Close"
            setPadding(context.dp(24), context.dp(10), 0, context.dp(2))
            setOnClickListener { close() }
        }
        addView(cross, LayoutParams(-2, -2).apply { gravity = Gravity.END })
        addView(face, LayoutParams(-1, context.dp(110)))
        addView(words, LayoutParams(-1, -2))
        addView(steps, LayoutParams(-1, -2).apply { topMargin = context.dp(8) })
        visibility = View.GONE
        setOnClickListener { if (isResting) wakeUp() }
    }

    /** hints: words the recognizer should expect, such as app names. */
    fun open(hints: ArrayList<String>) {
        if (!Ears.inUse(context) && !SpeechRecognizer.isRecognitionAvailable(context)) {
            words.text = "No speech recognition on this phone."
            visibility = View.VISIBLE
            postDelayed(closeLater, 2000)
            return
        }
        this.hints = hints
        visibility = View.VISIBLE
        translationY = context.dp(220).toFloat()
        animate().translationY(0f).setDuration(220).start()
        start()
    }

    /** Back from resting. */
    fun wakeUp() {
        if (!isOpen || !isResting) return
        onWakeUp()
        start()
    }

    private fun start() {
        isResting = false
        steps.visibility = View.GONE
        lastActive = SystemClock.elapsedRealtime()
        size(110)
        words.text = "Listening..."
        listen()
    }

    private fun size(faceHeight: Int) {
        face.layoutParams = face.layoutParams.apply { height = context.dp(faceHeight) }
    }

    fun rest() {
        if (!isOpen || isResting) return
        isResting = true
        stopListening()
        steps.visibility = View.GONE
        face.level = 0f
        face.mood = FaceView.Mood.IDLE
        size(52)
        words.text = "Say \"Hey Breezy\" or tap me"
        onRest()
    }

    private fun stopListening() {
        removeCallbacks(listenAgain)
        removeCallbacks(restLater)
        Ears.stop()
        recognizer?.destroy()
        recognizer = null
    }

    private fun listen() {
        stopListening()
        face.mood = FaceView.Mood.LISTENING
        if (Ears.inUse(context)) {
            Ears.listen(context,
                onLevel = { face.level = it },
                onHeardEnd = { face.mood = FaceView.Mood.THINKING },
                onResult = { heard(it) },
                onError = { words.text = it; rest() })
            return
        }
        val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        if (Build.VERSION.SDK_INT >= 33) ask.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, hints)
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onPartialResults(partialResults: Bundle?) {
                    first(partialResults)?.let {
                        words.text = it
                        lastActive = SystemClock.elapsedRealtime()
                    }
                }
                override fun onResults(results: Bundle?) = heard(first(results))
                override fun onError(error: Int) {
                    if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) rest() else silence()
                }
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) { face.level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { face.level = 0f }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            startListening(ask)
        }
    }

    private fun heard(said: String?) {
        if (said == null) { silence(); return }
        if (goodbye.matches(said.trim())) { close(); return }
        lastActive = SystemClock.elapsedRealtime()
        words.text = "Thinking..."
        face.mood = FaceView.Mood.THINKING
        Trail.onBar = {
            steps.post {
                steps.text = Trail.text()
                steps.visibility = View.VISIBLE
            }
        }
        onHeard(said) { reply ->
            if (!isOpen || isResting) return@onHeard
            if (reply == null) { rest(); return@onHeard }
            words.text = reply
            face.mood = FaceView.Mood.SPEAKING
            // Time for the reply to be spoken before the mic opens again
            val talking = 900L + reply.length * 40L
            lastActive = SystemClock.elapsedRealtime() + talking
            postDelayed(if (leaves.containsMatchIn(reply)) restLater else listenAgain, talking)
        }
    }

    /** Nothing was said. Keep listening until 3 quiet minutes have passed. */
    private fun silence() {
        if (SystemClock.elapsedRealtime() - lastActive >= idleAfter) rest()
        else postDelayed(listenAgain, 500)
    }

    private fun first(results: Bundle?) =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

    fun close() {
        if (!isOpen) return
        removeCallbacks(closeLater)
        Trail.onBar = {}
        Hands.cancel()
        Agent.cancel()
        Finder.stop()
        stopListening()
        isResting = false
        face.level = 0f
        visibility = View.GONE
        onClosed()
    }
}
