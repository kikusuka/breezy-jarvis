package app.breezy.test

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saved chats and the action log. Both are plain files on this phone. */
object History {
    data class Entry(val time: Long, val mine: Boolean, val text: String)

    private fun chats(context: Context) = File(context.filesDir, "chats.jsonl")
    private fun log(context: Context) = File(context.filesDir, "actions.jsonl")

    private fun read(file: File): List<Entry> = if (!file.exists()) emptyList() else file.readLines().mapNotNull {
        try {
            val j = JSONObject(it)
            Entry(j.getLong("t"), j.optBoolean("mine"), j.getString("text"))
        } catch (e: Exception) { null }
    }

    /** Chats and actions can't grow for ever: past 1 MB the older half goes. */
    private fun trim(file: File) {
        if (file.length() < 1024 * 1024) return
        val lines = file.readLines()
        file.writeText(lines.drop(lines.size / 2).joinToString("\n", postfix = "\n"))
    }

    @Synchronized
    private fun add(file: File, mine: Boolean, text: String) = file.appendText(
        JSONObject().put("t", System.currentTimeMillis()).put("mine", mine)
            .put("text", if (Journal.clean(text).startsWith("(private")) "(private, not saved)" else text).toString() + "\n").also { trim(file) }

    fun said(context: Context, text: String, mine: Boolean) {
        Journal.add(context, if (mine) "YOU" else "BREEZY", text)
        add(chats(context), mine, text)
    }
    fun acted(context: Context, text: String) {
        Journal.add(context, "DID", text)
        add(log(context), false, text)
    }
    fun actions(context: Context) = read(log(context))

    /** One chat ends after 30 quiet minutes. Newest chat first. */
    fun sessions(context: Context): List<List<Entry>> {
        val all = mutableListOf<MutableList<Entry>>()
        for (e in read(chats(context))) {
            if (all.isEmpty() || e.time - all.last().last().time > 30 * 60 * 1000) all.add(mutableListOf())
            all.last().add(e)
        }
        return all.asReversed()
    }

    fun clear(context: Context) { chats(context).delete(); log(context).delete() }
    fun stamp(time: Long): String = SimpleDateFormat("d MMM, h:mm a", Locale.US).format(Date(time))
}

/** What Breezy is doing right now, step by step, for the home screen. */
object Trail {
    private val steps = mutableListOf<String>()
    var onChange: () -> Unit = {}
    var onBar: () -> Unit = {}
    fun start(step: String) { steps.clear(); add(step) }
    fun add(step: String) { steps.add(step); onChange(); onBar() }
    fun last() = steps.lastOrNull().orEmpty()
    fun text() = steps.takeLast(4).joinToString("\n") { "› $it" }
}
