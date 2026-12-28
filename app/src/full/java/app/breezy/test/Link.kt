package app.breezy.test

import android.app.Activity
import android.content.Context
import android.content.Intent

/** Canary has no laptop link at all. */
object Link {
    const val supported = false
    fun paired(context: Context) = false
    fun forget(context: Context) {}
    fun status(context: Context) = ""
    fun scan(activity: Activity) {}
    fun onScan(activity: Activity, request: Int, result: Int, data: Intent?, changed: () -> Unit) = false
    fun send(context: Context, text: String, reply: (String) -> Unit) = reply("Canary doesn't link to a laptop. Use Breezy Assistant for that.")
    fun askPending(activity: Activity, reply: (String) -> Unit) {}
}
