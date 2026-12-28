package app.breezy.test

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioManager
import android.provider.CalendarContract

/** Breezy speaking first: something on your calendar soon, or a low battery. Off until you turn it on. */
object HeadsUp {
    private fun prefs(context: Context) = context.getSharedPreferences("headsup", 0)
    fun on(context: Context) = prefs(context).getBoolean("on", false)
    fun set(context: Context, value: Boolean) = prefs(context).edit().putBoolean("on", value).apply()

    fun check(context: Context, speak: (String) -> Unit) {
        if (!on(context)) return
        val saved = prefs(context)
        val battery = Health.read(context)
        if (battery.battery <= 15 && !battery.charging) {
            if (!saved.getBoolean("low", false)) {
                saved.edit().putBoolean("low", true).apply()
                tell(context, "Your battery is at ${battery.battery} percent.", speak)
            }
        } else if (battery.battery > 25 || battery.charging) saved.edit().putBoolean("low", false).apply()

        if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) return
        val now = System.currentTimeMillis()
        val span = CalendarContract.Instances.CONTENT_URI.buildUpon()
            .appendPath(now.toString()).appendPath((now + 11 * 60000).toString()).build()
        context.contentResolver.query(span, arrayOf(CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY), null, null, null)?.use {
            while (it.moveToNext()) {
                val start = it.getLong(2)
                val id = "${it.getLong(0)}@$start"
                if (it.getInt(3) == 1 || start < now || saved.getString("told", "") == id) continue
                saved.edit().putString("told", id).apply()
                val minutes = ((start - now) / 60000).coerceAtLeast(1)
                tell(context, "${it.getString(1) ?: "Something"} starts in $minutes ${if (minutes == 1L) "minute" else "minutes"}.", speak)
                break
            }
        }
    }

    private fun tell(context: Context, words: String, speak: (String) -> Unit) {
        val notes = context.getSystemService(NotificationManager::class.java)
        notes.createNotificationChannel(NotificationChannel("headsup", "Heads-ups", NotificationManager.IMPORTANCE_DEFAULT))
        notes.notify(7, Notification.Builder(context, "headsup").setSmallIcon(R.drawable.icon_small)
            .setContentTitle("Breezy").setContentText(words).setVisibility(Notification.VISIBILITY_PRIVATE).build())
        // Stay quiet in do not disturb, on silent, or during a call
        val audio = context.getSystemService(AudioManager::class.java)
        val quiet = notes.currentInterruptionFilter > NotificationManager.INTERRUPTION_FILTER_ALL ||
            audio.ringerMode != AudioManager.RINGER_MODE_NORMAL || audio.mode != AudioManager.MODE_NORMAL
        if (!quiet) speak(words)
    }
}
