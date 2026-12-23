package app.breezy.test

import android.annotation.SuppressLint
import android.content.res.AssetManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig

/** Listens on the device for "Hey Breezy". No audio is saved or sent anywhere. */
class WakeListener(
    private val assets: AssetManager,
    private val onWake: () -> Unit,
    private val onError: (String) -> Unit,
    private val verify: (FloatArray) -> Boolean = { true }
) {
    private var spotter: KeywordSpotter? = null
    private var worker: Thread? = null
    @Volatile private var running = false

    fun start() {
        if (worker != null) return
        running = true
        worker = Thread { listen() }.also { it.start() }
    }

    /** Waits until the mic is released, so speech recognition can use it. */
    fun stop() {
        running = false
        worker?.join(3000)
        worker = null
    }

    private fun load() = KeywordSpotter(
        assets,
        KeywordSpotterConfig(
            featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
            modelConfig = OnlineModelConfig(
                transducer = OnlineTransducerModelConfig(
                    encoder = "kws/encoder.onnx",
                    decoder = "kws/decoder.onnx",
                    joiner = "kws/joiner.onnx"
                ),
                tokens = "kws/tokens.txt",
                numThreads = 1
            ),
            keywordsFile = "kws/keywords.txt"
        )
    )

    @SuppressLint("MissingPermission")
    private fun listen() {
        var mic: AudioRecord? = null
        try {
            val kws = spotter ?: load().also { spotter = it }
            val stream = kws.createStream("")
            val size = AudioRecord.getMinBufferSize(
                16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
            )
            mic = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(size, 6400)
            )
            mic.startRecording()
            val buffer = ShortArray(1600)
            var heard = false
            // The last 2.5 seconds, kept in memory only, to check whose voice it was
            val recent = FloatArray(40000)
            var at = 0
            while (running && !heard) {
                val n = mic.read(buffer, 0, buffer.size)
                if (n < 0) throw IllegalStateException("mic read failed ($n)")
                val chunk = FloatArray(n) { buffer[it] / 32768f }
                for (x in chunk) { recent[at] = x; at = (at + 1) % recent.size }
                stream.acceptWaveform(chunk, 16000)
                while (kws.isReady(stream)) {
                    kws.decode(stream)
                    if (kws.getResult(stream).keyword.isNotBlank()) {
                        heard = verify(FloatArray(recent.size) { recent[(at + it) % recent.size] })
                        kws.reset(stream)
                        break
                    }
                }
            }
            stream.release()
            mic.release()
            mic = null
            if (heard && running) onWake()
        } catch (e: Throwable) {
            onError(e.message ?: e.toString())
        } finally {
            mic?.release()
        }
    }
}
