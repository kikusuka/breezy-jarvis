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
    private val pulse = PulseView(context)
    private val words = TextView(context).apply {
        textSize = 20f
        gravity = Gravity.CENTER
        setTextColor(0xFFE6EDF3.toInt())
    }
    private var recognizer: SpeechRecognizer? = null

    private val closeLater = Runnable { close() }

    val isOpen get() = visibility == View.VISIBLE

    init {
        orientation = VERTICAL
        setPadding(48, 32, 48, 96)
        background = GradientDrawable().apply {
            setColor(0xFF161B22.toInt())
            cornerRadii = floatArrayOf(64f, 64f, 64f, 64f, 0f, 0f, 0f, 0f)
        }
        elevation = 24f
        addView(pulse, LayoutParams(-1, 240))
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
        visibility = View.VISIBLE
        words.text = "Listening..."
        pulse.active = true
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
                    pulse.active = false
                    if (said == null) { close(); return }
                    words.text = "Thinking..."
                    onHeard(said) { reply ->
                        if (isOpen) {
                            if (reply == null) close()
                            else {
                                words.text = reply
                                removeCallbacks(closeLater)
                                postDelayed(closeLater, 2500L + reply.length * 25L)
                            }
                        }
                    }
                }
                override fun onError(error: Int) {
                    pulse.active = false
                    words.text = "I didn't catch that. (code $error)"
                    postDelayed(closeLater, 1800)
                }
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() { pulse.active = false }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            startListening(ask)
        }
    }

    private fun first(results: Bundle?) =
        results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }

    fun close() {
        if (!isOpen) return
        removeCallbacks(closeLater)
        recognizer?.destroy()
        recognizer = null
        pulse.active = false
        visibility = View.GONE
        onClosed()
    }
}
