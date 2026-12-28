package app.breezy.test

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.provider.Settings

/** Warnings and the payment guide for the experimental build that can use other apps. */
object Canary {
    fun on(context: Context) = context.resources.getBoolean(R.bool.app_control)

    private val warnings = listOf(
        "This is experimental" to "Breezy Assistant Canary can read your screen and tap, type and scroll in other apps. It can get things wrong, and a wrong tap can send, delete or buy something. It asks before risky steps, but those checks can't catch everything. Watch it while it works.",
        "Your screen can be shared" to "If you turn on open-ended tasks, the text on screen is sent to the AI service whose key you added. That can include private messages. Don't use it around anything you wouldn't send there.",
        "Payments may stop working" to "Payment and banking apps may refuse to open or pay while Canary's access is on. Before paying, say \"payment mode\" or use Settings, then Payments and safety. Turn access back on afterwards. Some apps may still refuse while Canary is installed; if so, uninstall it.",
        "Your choice" to "Use this only on your own phone, and only if you understand the above. If you're not sure, use the normal Breezy Assistant instead."
    )

    private fun accepted(context: Context) = context.getSharedPreferences("canary", 0).getBoolean("accepted", false)

    /** Every warning, in order. Leaving at any point closes the app. */
    fun gate(activity: Activity, then: () -> Unit) {
        if (!on(activity) || accepted(activity)) return then()
        fun show(i: Int) {
            AlertDialog.Builder(activity)
                .setTitle("${warnings[i].first}  (${i + 1}/${warnings.size})")
                .setMessage(warnings[i].second)
                .setCancelable(false)
                .setPositiveButton(if (i == warnings.lastIndex) "I accept" else "I understand") { _, _ ->
                    if (i < warnings.lastIndex) show(i + 1) else {
                        activity.getSharedPreferences("canary", 0).edit().putBoolean("accepted", true).apply()
                        then()
                    }
                }
                .setNegativeButton("Close") { _, _ -> activity.finishAndRemoveTask() }
                .show()
        }
        show(0)
    }

    fun guide(activity: Activity, turnedOff: () -> Unit) {
        AlertDialog.Builder(activity)
            .setTitle("Payments and safety")
            .setMessage(
                "BEFORE YOU PAY\nSay \"payment mode\", or press Turn off below. Then close your payment app fully and open it again.\n\n" +
                "AFTER YOU PAY\nPress Open settings, find Breezy Assistant Canary (it may be under Downloaded or Installed apps) and switch it on.\n\n" +
                "IF THE SWITCH IS GREYED OUT\nOpen your phone's Settings, Apps, Breezy Assistant Canary, the three dots, Allow restricted settings. Then try again.\n\n" +
                "STILL NOT PAYING?\nUninstall Canary. Never skip a bank's warning to keep it."
            )
            .setPositiveButton("Turn off now") { _, _ ->
                HandsService.instance?.disableSelf()
                turnedOff()
            }
            .setNeutralButton("Open settings") { _, _ -> activity.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .setNegativeButton("Close", null)
            .show()
    }
}
