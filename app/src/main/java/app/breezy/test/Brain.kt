package app.breezy.test

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.LlmInferenceSession
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/** The small on-device model. It only suggests; Guard.kt decides what is allowed to run. */
object Brain {
    // Qwen2.5 0.5B Instruct, 8-bit, Apache 2.0. Swap this one line to try another model.
    private const val MODEL_URL =
        "https://huggingface.co/litert-community/Qwen2.5-0.5B-Instruct/resolve/main/Qwen2.5-0.5B-Instruct_multi-prefill-seq_q8_ekv1280.task"

    private val main = Handler(Looper.getMainLooper())
    private val worker = Executors.newSingleThreadExecutor()
    private var llm: LlmInference? = null

    @Volatile var downloading = false
    @Volatile var progress = 0

    private fun file(context: Context) = File(context.filesDir, "brain.task")

    fun ready(context: Context) = file(context).exists()

    fun download(context: Context, onProgress: () -> Unit, onDone: (String?) -> Unit) {
        if (downloading) return
        downloading = true
        progress = 0
        val target = file(context)
        Thread {
            var error: String? = null
            try {
                val part = File(target.path + ".part")
                val link = URL(MODEL_URL).openConnection() as HttpURLConnection
                link.connectTimeout = 20000
                link.readTimeout = 30000
                if (link.responseCode != 200) throw RuntimeException("server said ${link.responseCode}")
                val total = link.contentLengthLong
                var got = 0L
                var shown = -1
                link.inputStream.use { input ->
                    part.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            got += n
                            val percent = if (total > 0) (got * 100 / total).toInt() else 0
                            if (percent != shown) {
                                shown = percent
                                progress = percent
                                main.post { onProgress() }
                            }
                        }
                    }
                }
                if (total > 0 && got != total) throw RuntimeException("download was cut short")
                if (!part.renameTo(target)) throw RuntimeException("couldn't save the file")
            } catch (e: Exception) {
                error = e.message ?: "unknown error"
            }
            downloading = false
            main.post { onDone(error) }
        }.start()
    }

    private fun engine(context: Context): LlmInference = llm ?: LlmInference.createFromOptions(
        context.applicationContext,
        LlmInference.LlmInferenceOptions.builder()
            .setModelPath(file(context).path)
            .setMaxTokens(768)
            .build()
    ).also { llm = it }

    /** Load the model ahead of time so the first question is not slow. */
    fun warm(context: Context) {
        if (!ready(context) || Cloud.on(context)) return
        restTimer()
        worker.execute { try { engine(context) } catch (_: Throwable) {} }
    }

    fun ask(context: Context, said: String, done: (Decision) -> Unit) {
        restTimer()
        worker.execute {
            val decision = try {
                // Small talk skips the action step. So does anything the action step finds no action for.
                val output = if (smallTalk.matches(said.trim())) "" else generate(context, prompt(said))
                if (hasAction(output)) decide(said, output)
                else decide(said, generate(context, chatPrompt(said)))
            } catch (e: Throwable) {
                Decision.Say("My brain hit a problem: ${e.message}")
            }
            main.post { done(decision) }
        }
    }

    private val smallTalk = Regex(
        "(hi|hello|hey|yo|sup|what'?s up|how are you( doing)?|how'?s it going|good (morning|afternoon|evening))( breezy)?[?.!]*",
        RegexOption.IGNORE_CASE)

    private fun hasAction(output: String): Boolean {
        val action = Regex("\"action\"\\s*:\\s*\"([^\"]*)\"").find(output)?.groupValues?.get(1)?.trim()?.lowercase()
        return !action.isNullOrEmpty() && action != "none"
    }

    val instructions = """You are Breezy, a calm assistant on the user's phone. Answer with ONE line of JSON and nothing else.
Actions: torch {"on":true/false}, volume {"percent":0-100}, volume_step {"up":true/false}, dnd {"on":true/false}, brightness {"percent":0-100}, alarm {"hour":0-23,"minute":0-59}, timer {"seconds":N}, open {"app":"name"}, call {"name":"person"}, message {"name":"person","text":"words"}, none.
Use none for chat, questions, and anything you cannot do. "say" is one short, calm sentence.
User: it is pitch black in here
{"action":"torch","on":true,"say":"Lighting it up."}
User: my ears hurt
{"action":"volume_step","up":false,"say":"Turning it down."}
User: I need to sleep, no notifications
{"action":"dnd","on":true,"say":"Quiet mode on."}
User: wake me at quarter to seven
{"action":"alarm","hour":6,"minute":45,"say":"Alarm set."}
User: who painted the Mona Lisa
{"action":"none"}"""

    private fun generate(context: Context, text: String): String {
        val session = LlmInferenceSession.createFromOptions(
            engine(context),
            LlmInferenceSession.LlmInferenceSessionOptions.builder().setTopK(1).setTemperature(0.1f).build()
        )
        return try {
            session.addQueryChunk(text)
            session.generateResponse()
        } finally {
            session.close()
        }
    }

    private fun chatPrompt(said: String) = "<|im_start|>system\nYou are Breezy, a friendly voice assistant. " +
        "Reply to what the user said in one or two short sentences.<|im_end|>\n<|im_start|>user\n$said<|im_end|>\n" +
        "<|im_start|>assistant\n"

    private fun prompt(said: String) = "<|im_start|>system\n$instructions<|im_end|>\n" +
        "<|im_start|>user\n$said<|im_end|>\n<|im_start|>assistant\n"

    private val unload = Runnable { worker.execute { llm?.close(); llm = null } }

    /** Frees the memory after 3 quiet minutes. */
    private fun restTimer() {
        main.removeCallbacks(unload)
        main.postDelayed(unload, 3 * 60 * 1000L)
    }
}
