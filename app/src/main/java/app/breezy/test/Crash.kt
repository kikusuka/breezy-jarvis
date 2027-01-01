package app.breezy.test

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import java.io.File

/** If Breezy closes by itself, it keeps a note of why on this phone and offers to show it next time. */
object Crash {
    private var watching = false
    private fun file(context: Context) = File(context.filesDir, "crash.txt")

    fun watch(context: Context) {
        if (watching) return
        watching = true
        val app = context.applicationContext
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            Journal.add(app, "CRASH", error.toString())
            try {
                file(app).writeText("Breezy ${app.packageManager.getPackageInfo(app.packageName, 0).versionName}\n" +
                    error.stackTraceToString().take(3000))
            } catch (e: Exception) {}
            before?.uncaughtException(thread, error)
        }
    }

    fun report(activity: Activity) {
        val saved = file(activity)
        if (!saved.exists()) return
        val text = saved.readText()
        saved.delete()
        AlertDialog.Builder(activity)
            .setTitle("I closed unexpectedly")
            .setMessage(text.take(700))
            .setPositiveButton("Copy") { _, _ ->
                activity.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Breezy error", text))
            }
            .setNegativeButton("Close", null)
            .show()
    }
}
