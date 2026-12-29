package app.breezy.test

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The phone code really pairs with the laptop code. */
class LinkTest {
    @Test fun pairsAndTalksToTheLaptop() {
        val laptop = ProcessBuilder("node", "../desktop/test/serve.js").redirectErrorStream(true).start()
        try {
            val (port, secret) = laptop.inputStream.bufferedReader().readLine().split(" ")
            val qr = "breezy-pair:1:127.0.0.1:$port:$secret"
            val (link, number) = LinkCore.pair(qr, "test phone")!!
            assertEquals(6, number.length)
            Thread.sleep(300)
            val reply = LinkCore.send(link, JSONObject().put("kind", "say").put("text", "volume up"))!!
            assertEquals("laptop heard volume up", reply.getString("text"))
            assertNull(LinkCore.pair(qr, "second phone"))
            assertNull(LinkCore.pair("breezy-pair:1:8.8.8.8:80", "x"))
        } finally {
            laptop.destroy()
        }
    }

    @Test fun laptopPhrases() {
        fun sent(said: String) = (parse(said) as? Command.Laptop)?.text
        assertEquals("open youtube", sent("hey breezy, open youtube on my laptop"))
        assertEquals("shut down", sent("shut down my laptop"))
        assertEquals("how is my laptop", sent("how's my laptop"))
        assertEquals("fix my laptop", sent("why is my laptop so slow"))
        assertNull(sent("torch on"))
    }
}
