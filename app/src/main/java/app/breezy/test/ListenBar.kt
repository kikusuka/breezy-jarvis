package app.breezy.test

import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Breezy's own bottom bar, shown instead of the system speech popup. */
class ListenBar(
    context: Context,
    private val onHeard: (String, (String?) -> Unit) -> Unit,
    private val onClosed: () -> Unit
) : LinearLayout(context) {
    private val face = FaceView(context)
    private val words = TextView(context).apply {
        textSize = 19f
        gravity = Gravity.CENTER
        setTextColor(Style.TEXT)
    }
    private var recognizer: SpeechRecognizer? = null

    private val closeLater = Runnable { close() }

    private var followUp = false
    private var hints = ArrayList<String>()
    private val listenAgain = Runnable { if (isOpen) listen() }
    private val leaves = Regex("^(Opening |Calling |Here's |Message to )|tap save\\.$")
    private val goodbye = Regex("^(stop|bye|goodbye|thanks|thank you|that's all|close)( breezy)?$", RegexOption.IGNORE_CASE)

    val isOpen get() = visibility == View.VISIBLE

    init {
        orientation = VERTICAL
        setPadding(context.dp(24), context.dp(16), context.dp(24), context.dp(36))
        val r = context.dp(32).toFloat()
        background = GradientDrawable().apply {
            setColor(Style.SURFACE)
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setStroke(context.dp(1), 0x556EDCE2)
        }
        elevation = 24f
        addView(face, LayoutParams(-1, context.dp(110)))
        addView(words, LayoutParams(-1, -2))
        visibility = View.GONE
        setOnClickListener { close() }
    }

    /** hints: words the recognizer should expect, such as app names. */
    fun open(hints: ArrayList<String>) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            words.text = "No speech recognition on this phone."
            visibility = View.VISIBLE
            postDelayed(closeLater, 2000)
            return
        }
        this.hints = hints
        followUp = false
        slideUp()
        words.text = "Listening..."
        listen()
    }

    private fun listen() {
        removeCallbacks(closeLater)
        recognizer?.destroy()
        face.mood = FaceView.Mood.LISTENING
        val ask = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        if (Build.VERSION.SDK_INT >= 33) ask.putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, hints)
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onPartialResults(partialResults: Bundle?) {
                    first(partialResults)?.let { words.text = it }
                }
                override fun onResults(results: Bundle?) {
                    val said = first(results)
                    if (said == null || goodbye.matches(said.trim())) { close(); return }
                    words.text = "Thinking..."
                    face.mood = FaceView.Mood.THINKING
                    onHeard(said) { reply ->
                        if (isOpen) {
                            if (reply == null) close()
                            else {
                                words.text = reply
                                face.mood = FaceView.Mood.SPEAKING
                                removeCallbacks(closeLater)
                                // Time for the reply to be spoken before the mic opens again
                                val talking = 900L + reply.length * 70L
                                followUp = true
                                if (leaves.containsMatchIn(reply)) postDelayed(closeLater, talking + 800)
                                else postDelayed(listenAgain, talking)
                            }
                        }
                    }
                }
                override fun onError(error: Int) {
                    face.mood = FaceView.Mood.IDLE
                    // Silence after an answer just means you're done
                    if (!followUp) words.text = "I didn't catch that. (code $error)"
                    postDelayed(closeLater, if (followUp) 1500L else 2500L)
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

    private fun slideUp() {
        visibility = View.VISIBLE
        translationY = context.dp(220).toFloat()
        animate().translationY(0f).setDuration(220).start()
    }

    private fun first(results: Bundle?) =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

    fun close() {
        if (!isOpen) return
        removeCallbacks(closeLater)
        removeCallbacks(listenAgain)
        recognizer?.destroy()
        recognizer = null
        face.level = 0f
        visibility = View.GONE
        onClosed()
    }
}
