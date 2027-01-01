package app.breezy.test

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.view.Gravity
import android.view.WindowManager

/** Listens for "Hey Breezy" while you use other apps, and shows the bar on top. */
class WakeService : Service() {
    companion object {
        var instance: WakeService? = null
        /** While Breezy's own screen is showing, it does the listening itself. */
        var appVisible = false
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var wake: WakeListener
    private lateinit var bar: ListenBar
    private lateinit var actions: Actions
    private var voice: Voice? = null
    private var barShown = false
    private var screenOn = true
    private var awake: PowerManager.WakeLock? = null
    /** Off unless you turn it on: the mic then stays on with the screen dark. */
    private val dark get() = getSharedPreferences("wake", MODE_PRIVATE).getBoolean("dark", false)
    private val resumeLater = Runnable { resume() }

    private val watch = object : Runnable {
        override fun run() {
            try {
                HeadsUp.check(this@WakeService) { words ->
                    if (!barShown && !appVisible) {
                        // don't hear ourselves
                        pause()
                        voice?.speak(words)
                        main.postDelayed(resumeLater, 6000)
                    }
                }
            } catch (e: Exception) {
                // a calendar that can't be read is not worth stopping the wake word for
            }
            awake?.let { if (it.isHeld) it.acquire(10 * 60_000L) }
            main.postDelayed(this, 60000)
        }
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            screenOn = intent.action == Intent.ACTION_SCREEN_ON
            if (screenOn) {
                release()
                resume()
            } else {
                bar.rest()
                pause()
                if (dark) {
                    // the processor has to stay up to hear anything
                    awake = getSystemService(PowerManager::class.java)
                        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "breezy:dark").apply {
                            setReferenceCounted(false)
                            acquire(10 * 60_000L) // renewed every minute while listening
                        }
                    resume()
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        actions = Actions(this) {}
        voice = Voice(this).apply { warm() }
        wake = WakeListener(assets,
            verify = { VoiceMatch.matches(this, it) },
            onWake = { main.post { show() } },
            onError = { why -> main.post { wake.stop(); notify("Wake word stopped: $why") } })
        Brain.warm(this)
        Ears.warm(this)
        bar = ListenBar(this, onHeard = { said, done ->
            Assistant.handle(this, actions, said) { reply ->
                voice?.speak(reply)
                done(reply)
            }
        }, onClosed = { hide() },
            onRest = { main.postDelayed(resumeLater, 800) },
            onWakeUp = { pause() })
        registerReceiver(screen, IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop") {
            stopSelf()
            return START_NOT_STICKY
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("wake", "Hey Breezy", NotificationManager.IMPORTANCE_LOW)
        )
        try {
            val note = note("Say \"Hey Breezy\"")
            if (Build.VERSION.SDK_INT >= 30) startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(1, note)
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        resume()
        main.removeCallbacks(watch)
        main.postDelayed(watch, 5000)
        // Android does not let a mic service restart itself from the background
        return START_NOT_STICKY
    }

    private fun note(text: String): Notification {
        val stop = PendingIntent.getService(
            this, 0, Intent(this, WakeService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, "wake")
            .setSmallIcon(R.drawable.icon_small)
            .setContentTitle("Breezy is listening")
            .setContentText(text)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .setOngoing(true)
            .build()
    }

    private fun notify(text: String) =
        getSystemService(NotificationManager::class.java).notify(1, note(text))

    fun resume() {
        if (!appVisible && (screenOn || dark) && (!barShown || bar.isResting)) wake.start()
    }

    fun pause() {
        main.removeCallbacks(resumeLater)
        wake.stop()
    }

    private fun show() {
        if (appVisible || (!screenOn && !dark)) return
        if (barShown) {
            voice?.stop()
            bar.wakeUp()
            return
        }
        wake.stop()
        voice?.stop()
        Ears.warm(this) // load while you are still talking
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.BOTTOM }
        try {
            getSystemService(WindowManager::class.java).addView(bar, params)
            barShown = true
            bar.open(ArrayList(listOf("Breezy", "torch", "DND") + appNames(this)))
        } catch (e: Exception) {
            notify("Couldn't show the bar: ${e.message}")
            resume()
        }
    }

    private fun hide() {
        if (!barShown) return
        barShown = false
        getSystemService(WindowManager::class.java).removeView(bar)
        // Let the spoken reply finish before the mic opens again
        main.postDelayed(resumeLater, 1500)
    }

    private fun release() {
        awake?.let { if (it.isHeld) it.release() }
        awake = null
    }

    override fun onDestroy() {
        instance = null
        unregisterReceiver(screen)
        release()
        main.removeCallbacks(watch)
        bar.close()
        pause()
        voice?.shutdown()
        super.onDestroy()
    }
}
