package app.breezy.test

import android.content.Context
import java.io.File

/** Things you asked Breezy to remember. A plain list on this phone, never sent anywhere. */
object Memory {
    private fun file(context: Context) = File(context.filesDir, "memory.txt")
    fun all(context: Context): List<String> =
        if (file(context).exists()) file(context).readLines().filter { it.isNotBlank() } else emptyList()

    private fun save(context: Context, items: List<String>) = file(context).writeText(items.joinToString("\n"))
    fun add(context: Context, text: String) = save(context, all(context).filter { !it.equals(text, true) } + text)
    fun remove(context: Context, text: String) = save(context, all(context) - text)
    fun clear(context: Context) { file(context).delete() }
}
