package app.breezy.test

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractor
import com.k2fsa.sherpa.onnx.SpeakerEmbeddingExtractorConfig
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Checks that "Hey Breezy" came from the person who trained it. Everything stays on the phone;
 * only a list of numbers describing the voice is saved. It is a filter, not a security lock.
 */
object VoiceMatch {
    private const val THRESHOLD = 0.4f
    private var extractor: SpeakerEmbeddingExtractor? = null
    @Volatile var lastScore = 0f

    private fun file(context: Context) = File(context.filesDir, "voice.txt")
    fun enrolled(context: Context) = file(context).exists()
    fun forget(context: Context) { file(context).delete() }

    /** Cuts the silence off both ends. Returns null if there is hardly any sound. */
    private fun trim(samples: FloatArray): FloatArray? {
        val peak = samples.maxOfOrNull { abs(it) } ?: return null
        if (peak < 0.02f) return null
        val first = samples.indexOfFirst { abs(it) > peak * 0.08f }
        val last = samples.indexOfLast { abs(it) > peak * 0.08f }
        if (first < 0 || last - first < 6000) return null
        return samples.copyOfRange(first, last + 1)
    }

    @Synchronized
    private fun embed(context: Context, samples: FloatArray): FloatArray? {
        val engine = extractor ?: SpeakerEmbeddingExtractor(
            context.assets, SpeakerEmbeddingExtractorConfig(model = "spk/model.onnx", numThreads = 1)
        ).also { extractor = it }
        val stream = engine.createStream()
        try {
            stream.acceptWaveform(trim(samples) ?: return null, 16000)
            stream.inputFinished()
            if (!engine.isReady(stream)) return null
            return unit(engine.compute(stream))
        } finally {
            stream.release()
        }
    }

    private fun unit(v: FloatArray): FloatArray {
        val size = sqrt(v.fold(0f) { sum, x -> sum + x * x }).coerceAtLeast(1e-6f)
        return FloatArray(v.size) { v[it] / size }
    }

    fun matches(context: Context, samples: FloatArray): Boolean {
        if (!enrolled(context)) return true
        return try {
            val saved = file(context).readText().split(",").map { it.toFloat() }.toFloatArray()
            val now = embed(context, samples) ?: return false
            lastScore = saved.indices.fold(0f) { sum, i -> sum + saved[i] * now[i] }
            lastScore >= THRESHOLD
        } catch (e: Throwable) {
            Journal.add(context, "ERROR", "Voice check failed, so I let the speaker in: ${e.javaClass.simpleName}")
            true // never lock the owner out because of a fault
        }
    }

    /** Records three samples. Call from a background thread; returns null on success. */
    @SuppressLint("MissingPermission")
    fun enroll(context: Context, prompt: (String) -> Unit): String? {
        var mic: AudioRecord? = null
        return try {
            val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 6400))
            mic = recorder
            val prints = mutableListOf<FloatArray>()
            var tries = 0
            while (prints.size < 3 && tries < 6) {
                tries++
                prompt("Say \"Hey Breezy\" now (${prints.size + 1} of 3)")
                recorder.startRecording()
                val audio = ShortArray(40000)
                var got = 0
                while (got < audio.size) {
                    val n = recorder.read(audio, got, audio.size - got)
                    if (n <= 0) break
                    got += n
                }
                recorder.stop()
                val print = embed(context, FloatArray(got) { audio[it] / 32768f })
                prompt(if (print == null) "I didn't hear you. Again." else "Got it.")
                if (print != null) prints.add(print)
                Thread.sleep(900)
            }
            if (prints.size < 3) "I couldn't hear you clearly. Try somewhere quieter."
            else {
                val average = unit(FloatArray(prints[0].size) { i -> prints.map { it[i] }.sum() })
                file(context).writeText(average.joinToString(","))
                null
            }
        } catch (e: Throwable) {
            e.message ?: "Recording failed."
        } finally {
            mic?.release()
        }
    }
}
