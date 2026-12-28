package app.breezy.test

import android.app.Activity
import android.app.AlertDialog
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.google.zxing.integration.android.IntentIntegrator
import org.json.JSONObject
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.concurrent.thread

/** "Link my laptop": pairing by QR, then asking the laptop to do things over your own Wi-Fi. */
object Link {
    const val supported = true
    private var pending: Pair<Int, String>? = null
    private val main = Handler(Looper.getMainLooper())

    private fun store(context: Context) = context.getSharedPreferences("laptop", 0)
    fun paired(context: Context) = store(context).contains("key")
    fun forget(context: Context) = store(context).edit().clear().apply()
    fun status(context: Context) =
        if (paired(context)) "✓ Linked. Try: volume up on my laptop. Tap to link again."
        else "Not linked. On your laptop: settings, phone, pair a phone. Then tap here."

    // The link key is locked with a key that never leaves this phone's secure storage
    private fun lock(): SecretKey {
        val keys = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keys.getKey("breezy-laptop", null) as SecretKey?)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(KeyGenParameterSpec.Builder("breezy-laptop", KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
            generateKey()
        }
    }

    private fun save(context: Context, laptop: LinkCore.Laptop) {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, lock()) }
        val text = Base64.getEncoder()
        store(context).edit()
            .putString("key", text.encodeToString(cipher.doFinal(laptop.key)))
            .putString("iv", text.encodeToString(cipher.iv))
            .putString("hosts", laptop.hosts.joinToString(","))
            .putInt("port", laptop.port).apply()
    }

    private fun laptop(context: Context): LinkCore.Laptop? = try {
        val saved = store(context)
        val text = Base64.getDecoder()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, lock(), GCMParameterSpec(128, text.decode(saved.getString("iv", ""))))
        }
        LinkCore.Laptop(saved.getString("hosts", "")!!.split(","), saved.getInt("port", 0),
            cipher.doFinal(text.decode(saved.getString("key", ""))))
    } catch (e: Exception) {
        null
    }

    private fun tell(activity: Activity, title: String, message: String) {
        if (!activity.isFinishing) AlertDialog.Builder(activity).setTitle(title).setMessage(message).setPositiveButton("OK", null).show()
    }

    fun scan(activity: Activity) {
        IntentIntegrator(activity)
            .setDesiredBarcodeFormats(IntentIntegrator.QR_CODE)
            .setPrompt("Point at the code in Breezy on your own laptop")
            .setBeepEnabled(false)
            .setOrientationLocked(false)
            .initiateScan()
    }

    fun onScan(activity: Activity, request: Int, result: Int, data: Intent?, changed: () -> Unit): Boolean {
        val scanned = IntentIntegrator.parseActivityResult(request, result, data) ?: return false
        val code = scanned.contents ?: return true
        if (!code.startsWith("breezy-pair:")) {
            tell(activity, "That's a different code", "Scan the one in Breezy on your laptop: settings, phone, pair a phone.")
            return true
        }
        val waiting = AlertDialog.Builder(activity).setTitle("Linking…")
            .setMessage("Looking for your laptop on this Wi-Fi.").setCancelable(false).show()
        thread {
            var unreachable = false
            val paired = try {
                LinkCore.pair(code, Build.MODEL)
            } catch (e: java.io.IOException) {
                unreachable = true
                null
            } catch (e: Exception) {
                null
            }
            main.post {
                if (!activity.isDestroyed) waiting.dismiss()
                if (unreachable) {
                    tell(activity, "Can't reach your laptop", "The code was fine, but nothing answered.\n\n" +
                        "1. Is this phone on the same Wi-Fi as the laptop, not mobile data?\n" +
                        "2. On the laptop: Windows Security, Firewall, Allow an app. Tick Breezy Assistant for Private.\n" +
                        "3. Set that Wi-Fi to Private in Windows network settings.\n\nThen get a new code and try again.")
                } else if (paired == null) {
                    tell(activity, "That code didn't work", "Codes work once and last 2 minutes. Press pair a phone on your laptop for a new one.")
                } else {
                    save(activity, paired.first)
                    changed()
                    tell(activity, "Check your laptop", "It should show the number ${paired.second}.\n\nPress Allow there only if the numbers match.")
                }
            }
        }
        return true
    }

    private fun ask(context: Context, request: JSONObject, reply: (String) -> Unit) {
        // Someone who picks up a locked phone must not be able to reach the laptop
        if (context.getSystemService(KeyguardManager::class.java).isDeviceLocked) return reply("Unlock your phone first.")
        val laptop = laptop(context) ?: return reply("Link your laptop first, in settings.")
        thread {
            val words = try {
                val answer = LinkCore.send(laptop, request)
                if (answer == null) "Your laptop didn't accept that. Check that you pressed Allow, or link again."
                else {
                    val list = answer.optJSONArray("list")
                    val lines = if (list == null) emptyList() else (0 until list.length()).map { list.getString(it) }
                    val text = answer.optString("text") + lines.take(8).joinToString("") { "\n• $it" } +
                        if (lines.size > 8) "\n…and ${lines.size - 8} more" else ""
                    if (answer.has("confirm") && !answer.isNull("confirm")) {
                        pending = answer.getInt("confirm") to (answer.optString("text") + "\n\n" + lines.joinToString("\n"))
                        "$text\nOpen Breezy and tap yes if that's right."
                    } else text
                }
            } catch (e: Exception) {
                "I can't reach your laptop. Is it on, with Breezy running, on the same Wi-Fi?"
            }
            main.post { reply(words) }
        }
    }

    fun send(context: Context, text: String, reply: (String) -> Unit) =
        ask(context, JSONObject().put("kind", "say").put("text", text), reply)

    /** Only a tap on this box says yes. Nothing spoken and nothing from an AI can. */
    fun askPending(activity: Activity, reply: (String) -> Unit) {
        val (id, what) = pending ?: return
        if (activity.isFinishing) return
        pending = null
        fun answer(yes: Boolean) = ask(activity, JSONObject().put("kind", "confirm").put("confirm", id).put("yes", yes), reply)
        AlertDialog.Builder(activity)
            .setTitle("On your laptop")
            .setMessage(what)
            .setPositiveButton("Yes, do it") { _, _ -> answer(true) }
            .setNegativeButton("No") { _, _ -> answer(false) }
            .show()
    }
}
