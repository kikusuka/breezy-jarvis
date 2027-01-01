package app.breezy.test

import android.content.Context
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * The full log: everything said and done, on this phone only. The newest part is plain text;
 * older parts are zipped and only unpacked when you look. Only a tap can delete it.
 */
object Journal {
    private const val PART = 512 * 1024L
    private const val CAP = 5 * 1024 * 1024L
    private val keys = Regex("AIza[\\w-]{20,}|sk-[\\w-]{16,}|gsk_\\w{16,}")

    // A message that is only a code, or names one
    private val loneCode = Regex("(?i)^\\W*(\\d[ -]?){4,8}\\W*$|\\bcode\\b\\D{0,12}\\d{4,8}\\b")

    fun clean(text: String): String {
        val one = text.replace("\n", " ⏎ ")
        return if (tooSecret(one) || loneCode.containsMatchIn(one)) "(private, not saved)" else one.replace(keys, "(key hidden)")
    }

    private fun live(dir: File) = File(dir, "journal.txt")
    private fun old(dir: File) = dir.listFiles { f -> f.name.startsWith("journal-") && f.name.endsWith(".gz") }
        .orEmpty().sortedBy { it.name }

    @Synchronized
    fun write(dir: File, kind: String, text: String, now: Long = System.currentTimeMillis(), part: Long = PART, cap: Long = CAP) {
        val file = live(dir)
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(now))
        file.appendText("$stamp  $kind  ${clean(text)}\n")
        if (file.length() < part) return
        var n = now
        while (File(dir, "journal-%015d.gz".format(n)).exists()) n++
        GZIPOutputStream(File(dir, "journal-%015d.gz".format(n)).outputStream()).use { out -> file.inputStream().use { it.copyTo(out) } }
        file.delete()
        var total = old(dir).sumOf { it.length() }
        for (f in old(dir)) {
            if (total <= cap) break
            total -= f.length()
            f.delete()
        }
    }

    /** Oldest first, unpacked. */
    @Synchronized
    fun export(dir: File, out: OutputStream) {
        for (f in old(dir)) GZIPInputStream(f.inputStream()).use { it.copyTo(out) }
        if (live(dir).exists()) live(dir).inputStream().use { it.copyTo(out) }
    }

    @Synchronized
    fun recent(dir: File, lines: Int): String {
        var found = if (live(dir).exists()) live(dir).readLines() else emptyList()
        for (f in old(dir).asReversed()) {
            if (found.size >= lines) break
            found = GZIPInputStream(f.inputStream()).bufferedReader().use { it.readLines() } + found
        }
        return found.takeLast(lines).joinToString("\n")
    }

    @Synchronized
    fun clear(dir: File) {
        old(dir).forEach { it.delete() }
        live(dir).delete()
        write(dir, "LOG", "You deleted the log")
    }

    fun add(context: Context, kind: String, text: String) {
        try { write(context.filesDir, kind, text) } catch (e: Exception) { /* a full disk mustn't stop Breezy */ }
    }
}
