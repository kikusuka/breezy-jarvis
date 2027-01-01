package app.breezy.test

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Your own AI key, for any OpenAI-compatible service. Only requests the rules don't understand
 * are sent. Its answer goes through the same guard as the on-phone brain.
 */
object Cloud {
    private fun prefs(context: Context) = context.getSharedPreferences("cloud", Context.MODE_PRIVATE)
    fun url(context: Context) = prefs(context).getString("url", "").orEmpty()
    fun model(context: Context) = prefs(context).getString("model", "").orEmpty()
    private fun key(context: Context) = prefs(context).getString("key", "").orEmpty()
    fun on(context: Context) = url(context).isNotEmpty() && model(context).isNotEmpty() && key(context).isNotEmpty()

    /** Returns a sentence if something is wrong, or null once saved. A blank key keeps the old one. */
    fun save(context: Context, url: String, model: String, key: String): String? {
        val address = url.trim().trimEnd('/')
        val secret = key.trim().ifEmpty { if (address == url(context)) key(context) else "" }
        if (!address.startsWith("https://")) return "The address must start with https://"
        if (model.isBlank() || secret.isEmpty()) return "Fill in the model name and the key."
        prefs(context).edit().putString("url", address).putString("model", model.trim()).putString("key", secret).apply()
        return null
    }

    fun forget(context: Context) = prefs(context).edit().clear().apply()

    /** One turn of a longer task. Gives the reply, or null and what went wrong. */
    fun chat(context: Context, messages: JSONArray, done: (String?, String) -> Unit) {
        val address = url(context) + "/chat/completions"
        val body = JSONObject().put("model", model(context)).put("messages", messages).toString()
        val secret = key(context)
        val main = Handler(Looper.getMainLooper())
        val started = System.currentTimeMillis()
        Thread {
            var reply: String? = null
            var problem = "I couldn't reach your AI service."
            try {
                val link = URL(address).openConnection() as HttpURLConnection
                link.instanceFollowRedirects = false // never send the key anywhere else
                link.connectTimeout = 10000
                link.readTimeout = 45000
                link.requestMethod = "POST"
                link.doOutput = true
                link.setRequestProperty("Content-Type", "application/json")
                link.setRequestProperty("Authorization", "Bearer $secret")
                link.outputStream.use { it.write(body.toByteArray()) }
                note(context, address, model(context), started, "answer ${link.responseCode}")
                if (link.responseCode != 200) problem = "Your AI service said no, error ${link.responseCode}."
                else reply = JSONObject(link.inputStream.bufferedReader().use { it.readText() })
                    .getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
            } catch (e: Exception) {
                note(context, address, model(context), started, "failed: ${e.javaClass.simpleName}")
                // the message above says enough
            }
            main.post { done(reply, problem) }
        }.start()
    }

    private fun note(context: Context, address: String, model: String, started: Long, result: String) =
        Journal.add(context, "AI", "${URL(address).host} $model, ${(System.currentTimeMillis() - started) / 1000}s, $result")

    // The last few things said to your AI, kept in memory only and forgotten after ten quiet minutes.
    // Only AI conversation goes in here, never your briefing, contacts or calendar replies.
    private val recent = mutableListOf<Pair<String, String>>()
    private var lastTalk = 0L

    fun ask(context: Context, said: String, done: (Decision) -> Unit) {
        val address = url(context) + "/chat/completions"
        val name = model(context)
        val secret = key(context)
        val main = Handler(Looper.getMainLooper())
        if (System.currentTimeMillis() - lastTalk > 10 * 60 * 1000) recent.clear()
        val before = recent.toList()
        val started = System.currentTimeMillis()
        Thread {
            val decision = try {
                fun message(role: String, text: String) = JSONObject().put("role", role).put("content", text)
                val messages = JSONArray().put(message("system", Brain.instructions))
                for ((asked, answered) in before) {
                    messages.put(message("user", asked))
                    messages.put(message("assistant", JSONObject().put("action", "none").put("say", answered).toString()))
                }
                messages.put(message("user", said))
                val body = JSONObject().put("model", name).put("messages", messages)
                val link = URL(address).openConnection() as HttpURLConnection
                link.instanceFollowRedirects = false // never send the key anywhere else
                link.connectTimeout = 10000
                link.readTimeout = 30000
                link.requestMethod = "POST"
                link.doOutput = true
                link.setRequestProperty("Content-Type", "application/json")
                link.setRequestProperty("Authorization", "Bearer $secret")
                link.outputStream.use { it.write(body.toString().toByteArray()) }
                note(context, address, name, started, "answer ${link.responseCode}")
                if (link.responseCode != 200) Decision.Say("Your AI service said no, error ${link.responseCode}.")
                else {
                    val text = link.inputStream.bufferedReader().use { it.readText() }
                    decide(said, JSONObject(text).getJSONArray("choices").getJSONObject(0)
                        .getJSONObject("message").getString("content"))
                }
            } catch (e: Exception) {
                note(context, address, name, started, "failed: ${e.javaClass.simpleName}")
                Decision.Say("I couldn't reach your AI service.")
            }
            main.post {
                if (decision is Decision.Say && !tooSecret(said)) {
                    recent.add(said to decision.text)
                    while (recent.size > 4) recent.removeAt(0)
                    lastTalk = System.currentTimeMillis()
                }
                done(decision)
            }
        }.start()
    }
}
