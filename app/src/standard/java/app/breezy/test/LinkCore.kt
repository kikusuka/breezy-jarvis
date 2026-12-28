package app.breezy.test

import org.json.JSONObject
import java.net.InetSocketAddress
import java.net.Socket
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The wire protocol shared with desktop/link.js. No Android in here, so it can be tested against the laptop code. */
object LinkCore {
    class Laptop(val hosts: List<String>, val port: Int, val key: ByteArray)

    private fun b64(data: ByteArray) = Base64.getEncoder().encodeToString(data)
    private fun unb64(text: String) = Base64.getDecoder().decode(text)
    private fun sha(vararg parts: ByteArray) =
        MessageDigest.getInstance("SHA-256").run { parts.forEach { update(it) }; digest() }

    private fun cipher(mode: Int, key: ByteArray, iv: ByteArray, label: String) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        updateAAD(label.toByteArray())
    }

    fun seal(key: ByteArray, value: JSONObject, label: String): String {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        return b64(iv + cipher(Cipher.ENCRYPT_MODE, key, iv, label).doFinal(value.toString().toByteArray()))
    }

    fun open(key: ByteArray, box: String, label: String): JSONObject {
        val data = unb64(box)
        return JSONObject(String(cipher(Cipher.DECRYPT_MODE, key, data.copyOf(12), label).doFinal(data, 12, data.size - 12)))
    }

    /** Only home-network addresses are ever contacted, whatever a QR code says. */
    fun local(host: String) = Regex("^(127\\.|10\\.|192\\.168\\.|172\\.(1[6-9]|2\\d|3[01])\\.|169\\.254\\.)[0-9.]+$").containsMatchIn(host)

    private fun exchange(hosts: List<String>, port: Int, message: JSONObject, wait: Int = 60000): Pair<String, JSONObject>? {
        for (host in hosts.filter { local(it) }) {
            val socket = Socket()
            try {
                socket.connect(InetSocketAddress(host, port), 2500)
                socket.soTimeout = wait
                socket.getOutputStream().write((message.toString() + "\n").toByteArray())
                val line = socket.getInputStream().bufferedReader().readLine() ?: return null
                return host to JSONObject(line)
            } catch (e: java.net.ConnectException) {
                continue // try the laptop's next address
            } catch (e: java.net.SocketTimeoutException) {
                if (!socket.isConnected) continue
                return null
            } finally {
                socket.close()
            }
        }
        throw java.io.IOException("not reachable")
    }

    /** Returns the laptop and the number both screens must show, or null if the code is bad or used. */
    fun pair(qr: String, name: String): Pair<Laptop, String>? {
        val parts = qr.split(":")
        if (parts.size != 5 || parts[0] != "breezy-pair" || parts[1] != "1") return null
        val hosts = parts[2].split(",")
        val port = parts[3].toIntOrNull() ?: return null
        val secret = Base64.getUrlDecoder().decode(parts[4])
        if (secret.size != 32) return null
        val mine = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
        val pub = b64(mine.public.encoded)
        val hello = JSONObject().put("t", "pair").put("pub", pub)
            .put("box", seal(secret, JSONObject().put("name", name), "pair$pub"))
        val (host, reply) = exchange(hosts, port, hello) ?: return null
        val theirPub = reply.getString("pub")
        open(secret, reply.getString("box"), "paired$theirPub") // only the laptop that showed the QR can answer
        val shared = KeyAgreement.getInstance("ECDH").run {
            init(mine.private)
            doPhase(KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(unb64(theirPub))), true)
            generateSecret()
        }
        val key = sha("breezy-link".toByteArray(), shared, secret)
        val digest = sha("breezy-code".toByteArray(), key)
        val number = digest.copyOf(4).fold(0L) { n, b -> (n shl 8) or (b.toLong() and 255) } % 1000000
        return Laptop(listOf(host) + hosts.filter { it != host }, port, key) to number.toString().padStart(6, '0')
    }

    /** Sends one request and returns the laptop's answer, or null if the laptop refused it. */
    fun send(laptop: Laptop, request: JSONObject): JSONObject? {
        val id = b64(ByteArray(12).also { SecureRandom().nextBytes(it) })
        request.put("id", id).put("time", System.currentTimeMillis())
        val message = JSONObject().put("t", "cmd").put("box", seal(laptop.key, request, "req"))
        val (_, reply) = exchange(laptop.hosts, laptop.port, message) ?: return null
        return open(laptop.key, reply.getString("box"), "res").takeIf { it.optString("id") == id }
    }
}
