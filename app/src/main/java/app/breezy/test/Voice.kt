package app.breezy.test

import android.content.Context
import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import java.io.File
import java.util.concurrent.Executors

/**
 * Breezy's own voice, made on the phone (Piper, "Jenny" voice from the Dioco Jenny dataset).
 * If it cannot run, the phone's normal voice is used instead.
 */
class Voice(context: Context) {
    companion object {
        /** True while Breezy is talking, so the mic can wait. */
        @Volatile var busy = false
            private set
        private var engine: OfflineTts? = null
        // Short replies repeat a lot ("Torch is on."), so keep their audio ready
        private val cache = object : LinkedHashMap<String, Pair<FloatArray, Int>>(16, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<FloatArray, Int>>?) = size > 40
        }
        private val worker = Executors.newSingleThreadExecutor()
        @Volatile private var turn = 0
        private val timer = Handler(Looper.getMainLooper())
        private val unload = Runnable { worker.execute { engine?.release(); engine = null } }

        /** Frees the memory after 3 quiet minutes. */
        private fun restTimer() {
            timer.removeCallbacks(unload)
            timer.postDelayed(unload, 3 * 60 * 1000L)
        }
    }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    var onStart: () -> Unit = {}
    var onDone: () -> Unit = {}

    private val backup = TextToSpeech(app) { }.apply {
        setSpeechRate(0.9f)
        setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = begin()
            override fun onDone(id: String?) = end()
            @Deprecated("needed by the base class")
            override fun onError(id: String?) = end()
        })
    }

    private fun begin() { busy = true; main.post { onStart() } }
    private fun end() { busy = false; main.post { onDone() } }

    /** The model needs real files, so copy it out of the app the first time. */
    private fun unpack(assets: AssetManager, from: String, to: File) {
        val inside = assets.list(from).orEmpty()
        if (inside.isEmpty()) {
            assets.open(from).use { input -> to.outputStream().use { input.copyTo(it) } }
        } else {
            to.mkdirs()
            inside.forEach { unpack(assets, "$from/$it", File(to, it)) }
        }
    }

    private fun load(): OfflineTts {
        engine?.let { return it }
        val folder = File(app.filesDir, "tts-jenny")
        File(app.filesDir, "tts").deleteRecursively() // the earlier voice
        val done = File(folder, "complete")
        if (!done.exists()) {
            unpack(app.assets, "tts", folder)
            done.createNewFile()
        }
        val vits = OfflineTtsVitsModelConfig(
            model = File(folder, "voice.onnx").path,
            tokens = File(folder, "tokens.txt").path,
            dataDir = File(folder, "espeak-ng-data").path
        )
        return OfflineTts(config = OfflineTtsConfig(
            model = OfflineTtsModelConfig(vits = vits, numThreads = 4)
        )).also { engine = it }
    }

    fun warm() = worker.execute {
        restTimer()
        try { load() } catch (_: Throwable) {} }

    fun speak(text: String) {
        stop()
        val mine = turn
        busy = true
        restTimer()
        worker.execute {
            try {
                val tts = load()
                // One sentence at a time, so the first words come out sooner
                val parts = text.split(Regex("(?<=[.?!])\\s+")).filter { it.isNotBlank() }
                for (part in parts) {
                    if (mine != turn) return@execute
                    val began = System.currentTimeMillis()
                    val (samples, rate) = cache[part] ?: tts.generate(part, 0, 0.95f)
                        .let { it.samples to it.sampleRate }
                        .also { if (part.length <= 60) cache[part] = it }
                    if (part == parts.first()) Timing.voice = (System.currentTimeMillis() - began).coerceAtLeast(1)
                    if (mine != turn) return@execute
                    begin()
                    play(samples, rate, mine)
                }
                if (mine == turn) end()
            } catch (e: Throwable) {
                if (mine == turn) backup.speak(text, TextToSpeech.QUEUE_FLUSH, null, "reply")
            }
        }
    }

    private fun play(samples: FloatArray, rate: Int, mine: Int) {
        if (samples.isEmpty()) return
        val track = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder()
                .setSampleRate(rate)
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(rate * 4 / 2)
            .build()
        try {
            track.play()
            var at = 0
            while (at < samples.size && mine == turn) {
                val n = track.write(samples, at, minOf(2048, samples.size - at), AudioTrack.WRITE_BLOCKING)
                if (n <= 0) break
                at += n
            }
            // Wait for the tail to finish playing
            val limit = System.currentTimeMillis() + samples.size * 1000L / rate + 1000
            track.stop()
            while (mine == turn && track.playbackHeadPosition < at && System.currentTimeMillis() < limit) Thread.sleep(30)
        } finally {
            track.release()
        }
    }

    fun stop() {
        turn++
        busy = false
        backup.stop()
    }

    fun shutdown() {
        stop()
        backup.shutdown()
    }
}
