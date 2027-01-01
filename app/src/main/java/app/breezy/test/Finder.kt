package app.breezy.test

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * "I lost my phone": rings on the alarm volume so silent mode doesn't matter, buzzes and blinks.
 * Stops on unlock, on "found it", or by itself after a minute, and puts the volume back.
 */
object Finder {
    private val main = Handler(Looper.getMainLooper())
    private var stopper: (() -> Unit)? = null

    fun start(context: Context) {
        stop()
        val app = context.applicationContext
        val audio = app.getSystemService(AudioManager::class.java)
        val before = audio.getStreamVolume(AudioManager.STREAM_ALARM)
        saved(app).edit().putInt("volume", before).commit()
        try {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        } catch (e: SecurityException) {
            // Do Not Disturb can forbid this; ring at whatever volume it has
        }

        val sound: Ringtone? = RingtoneManager.getRingtone(app,
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
        sound?.audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
        sound?.play()

        @Suppress("DEPRECATION")
        val buzzer = app.getSystemService(Vibrator::class.java)
        buzzer?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 600, 400), 0))

        val cameras = app.getSystemService(CameraManager::class.java)
        val flash = try {
            cameras.cameraIdList.firstOrNull {
                cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (e: Exception) { null }
        var lit = false
        fun light(on: Boolean) {
            if (flash != null) try { cameras.setTorchMode(flash, on) } catch (e: Exception) { /* camera busy */ }
        }
        val blink = object : Runnable {
            override fun run() {
                lit = !lit
                light(lit)
                if (sound?.isPlaying == false) sound.play()
                main.postDelayed(this, 500)
            }
        }
        main.post(blink)

        // Unlocking the phone means you've found it
        val unlocked = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) { stop() }
        }
        app.registerReceiver(unlocked, IntentFilter(Intent.ACTION_USER_PRESENT))

        stopper = {
            main.removeCallbacksAndMessages(null)
            sound?.stop()
            buzzer?.cancel()
            light(false)
            try { audio.setStreamVolume(AudioManager.STREAM_ALARM, before, 0) } catch (e: SecurityException) {}
            saved(app).edit().clear().apply()
            app.unregisterReceiver(unlocked)
        }
        main.postDelayed({ stop() }, 60_000)
    }

    private fun saved(context: Context) = context.getSharedPreferences("finder", Context.MODE_PRIVATE)

    /** If Breezy was killed mid-ring, put the alarm volume back. */
    fun restore(context: Context) {
        val before = saved(context).getInt("volume", -1)
        if (before < 0 || stopper != null) return
        try { context.getSystemService(AudioManager::class.java).setStreamVolume(AudioManager.STREAM_ALARM, before, 0) }
        catch (e: SecurityException) {}
        saved(context).edit().clear().apply()
    }

    /** Returns whether it was ringing. */
    fun stop(): Boolean {
        val end = stopper ?: return false
        stopper = null
        end()
        return true
    }
}
