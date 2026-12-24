package app.breezy.test

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTransducerModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.sqrt

/**
 * Speech to text on the phone: NVIDIA Parakeet TDT 0.6B v2 (CC BY 4.0), with Silero to tell
 * when you start and stop talking. No internet needed once downloaded.
 */
object Ears {
    private const val FROM =
        "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8/resolve/main/"
    private val parts = listOf("tokens.txt", "decoder.int8.onnx", "joiner.int8.onnx", "encoder.int8.onnx")

    private val main = Handler(Looper.getMainLooper())
    private var engine: OfflineRecognizer? = null
    @Volatile var downloading = false
    @Volatile var progress = 0
    @Volatile private var turn = 0
    private var thread: Thread? = null

    private fun folder(context: Context) = File(context.filesDir, "ears")
    fun ready(context: Context) = parts.all { File(folder(context), it).exists() }

    private fun prefs(context: Context) = context.getSharedPreferences("breezy", Context.MODE_PRIVATE)
    fun switchedOn(context: Context) = prefs(context).getBoolean("offline", true)
    fun switch(context: Context, on: Boolean) = prefs(context).edit().putBoolean("offline", on).apply()
    fun inUse(context: Context) = ready(context) && switchedOn(context)

    fun download(context: Context, onProgress: () -> Unit, onDone: (String?) -> Unit) {
        if (downloading) return
        downloading = true
        progress = 0
        val into = folder(context).apply { mkdirs() }
        Thread {
            var error: String? = null
            try {
                var got = 0L
                val total = 662_000_000L
                var shown = -1
                for (name in parts) {
                    val target = File(into, name)
                    if (target.exists()) { got += target.length(); continue }
                    val part = File(target.path + ".part")
                    val link = URL(FROM + name).openConnection() as HttpURLConnection
                    link.connectTimeout = 20000
                    link.readTimeout = 30000
                    if (link.responseCode != 200) throw RuntimeException("server said ${link.responseCode}")
                    val size = link.contentLengthLong
                    var mine = 0L
                    link.inputStream.use { input ->
                        part.outputStream().use { output ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                output.write(buffer, 0, n)
                                mine += n
                                got += n
                                val percent = (got * 100 / total).toInt().coerceAtMost(99)
                                if (percent != shown) {
                                    shown = percent
                                    progress = percent
                                    main.post { onProgress() }
                                }
                            }
                        }
                    }
                    if (size > 0 && mine != size) throw RuntimeException("download was cut short")
                    if (!part.renameTo(target)) throw RuntimeException("couldn't save the file")
                }
            } catch (e: Exception) {
                error = e.message ?: "unknown error"
            }
            downloading = false
            main.post { onDone(error) }
        }.start()
    }

    @Synchronized
    private fun load(context: Context): OfflineRecognizer = engine ?: run {
        val dir = folder(context)
        OfflineRecognizer(config = OfflineRecognizerConfig(
            modelConfig = OfflineModelConfig(
                transducer = OfflineTransducerModelConfig(
                    encoder = File(dir, "encoder.int8.onnx").path,
                    decoder = File(dir, "decoder.int8.onnx").path,
                    joiner = File(dir, "joiner.int8.onnx").path
                ),
                tokens = File(dir, "tokens.txt").path,
                modelType = "nemo_transducer",
                numThreads = 4
            )
        )).also { engine = it }
    }

    private val unload = Runnable {
        Thread { synchronized(this) { engine?.release(); engine = null } }.start()
    }

    /** Frees the memory after 3 quiet minutes. */
    private fun restTimer() {
        main.removeCallbacks(unload)
        main.postDelayed(unload, 3 * 60 * 1000L)
    }

    fun warm(context: Context) {
        val app = context.applicationContext
        restTimer()
        if (inUse(app)) Thread { try { load(app) } catch (_: Throwable) {} }.start()
    }

    /** Listens for one sentence. All callbacks arrive on the main thread; text is null for silence. */
    @SuppressLint("MissingPermission")
    fun listen(context: Context, onLevel: (Float) -> Unit, onHeardEnd: () -> Unit, onResult: (String?) -> Unit,
               onError: (String) -> Unit) {
        stop()
        restTimer()
        val mine = turn
        val app = context.applicationContext
        thread = Thread {
            var mic: AudioRecord? = null
            var vad: Vad? = null
            try {
                load(app)
                val detector = Vad(app.assets, VadModelConfig(
                    sileroVadModelConfig = SileroVadModelConfig(
                        model = "vad/silero_vad.onnx", threshold = 0.5f,
                        minSilenceDuration = 0.55f, minSpeechDuration = 0.2f, windowSize = 512
                    ),
                    sampleRate = 16000
                ))
                vad = detector
                val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 6400))
                mic = recorder
                recorder.startRecording()
                // Keep the whole sentence ourselves so the first word is never clipped
                val audio = FloatArray(16000 * 15)
                var length = 0
                var spoke = false
                val buffer = ShortArray(512)
                while (mine == turn && length + buffer.size <= audio.size) {
                    val n = recorder.read(buffer, 0, buffer.size)
                    if (n <= 0) throw RuntimeException("the microphone is busy")
                    val chunk = FloatArray(n) { buffer[it] / 32768f }
                    chunk.copyInto(audio, length)
                    length += n
                    detector.acceptWaveform(chunk)
                    if (detector.isSpeechDetected()) spoke = true
                    val loud = sqrt(chunk.fold(0f) { s, x -> s + x * x } / n)
                    main.post { if (mine == turn) onLevel((loud * 8f).coerceIn(0f, 1f)) }
                    if (!detector.empty()) break // a sentence has ended
                    if (!spoke && length > 16000 * 6) break
                }
                recorder.stop()
                if (mine != turn) return@Thread
                var said: String? = null
                if (spoke) {
                    main.post { if (mine == turn) onHeardEnd() }
                    val began = System.currentTimeMillis()
                    // Locked, so it can't be unloaded while in use
                    synchronized(this@Ears) {
                        val recognizer = load(app)
                        val stream = recognizer.createStream()
                        try {
                            stream.acceptWaveform(audio.copyOfRange(0, length), 16000)
                            recognizer.decode(stream)
                            said = tidy(recognizer.getResult(stream).text).takeIf { it.isNotBlank() }
                        } finally {
                            stream.release()
                        }
                    }
                    Timing.ears = System.currentTimeMillis() - began
                }
                main.post { if (mine == turn) onResult(said) }
            } catch (e: Throwable) {
                main.post { if (mine == turn) onError(e.message ?: "my ears hit a problem") }
            } finally {
                mic?.release()
                vad?.release()
            }
        }.also { it.start() }
    }

    fun stop() {
        turn++
        // Give the mic back before anything else asks for it
        thread?.join(600)
        thread = null
    }
}
