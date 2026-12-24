package app.breezy.test

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Environment
import android.os.StatFs

data class Health(
    val battery: Int, val charging: Boolean, val heat: Float,
    val ramFree: Float, val ramTotal: Float, val spaceFree: Float, val spaceTotal: Float, val network: String
) {
    fun report() = "Battery $battery percent${if (charging) ", charging" else ""}, at %.0f degrees. ".format(heat) +
        "%.1f of %.0f gigabytes of memory free. %.0f gigabytes of storage free. Network: $network."
            .format(ramFree, ramTotal, spaceFree)

    companion object {
        fun read(context: Context): Health {
            val b = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, 0) ?: 0
            val scale = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val memory = ActivityManager.MemoryInfo()
            context.getSystemService(ActivityManager::class.java).getMemoryInfo(memory)
            val disk = StatFs(Environment.getDataDirectory().path)
            val net = context.getSystemService(ConnectivityManager::class.java)
            val can = net.getNetworkCapabilities(net.activeNetwork)
            val gb = 1024f * 1024f * 1024f
            return Health(
                level * 100 / scale.coerceAtLeast(1),
                (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0,
                (b?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f,
                memory.availMem / gb, memory.totalMem / gb,
                disk.availableBytes / gb, disk.totalBytes / gb,
                when {
                    can == null -> "offline"
                    can.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    can.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile data"
                    else -> "connected"
                }
            )
        }
    }
}
