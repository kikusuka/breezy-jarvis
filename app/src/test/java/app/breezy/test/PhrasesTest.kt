package app.breezy.test

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Things people really say to Breezy. Every build has to understand all of them. */
class PhrasesTest {
    private fun means(said: String, kind: String) = assertEquals(said, kind, parse(said).javaClass.simpleName)

    @Test fun phone() {
        means("torch on", "Torch")
        means("hey breezy, torch on", "Torch")
        means("turn on dnd", "Dnd")
        means("volume 30", "Volume")
        means("set an alarm for 7:30 am", "Alarm")
        means("timer 5 minutes", "Timer")
        means("call amma", "Call")
        means("how's my phone", "PhoneHealth")
        means("open youtube", "Open")
    }

    @Test fun play() {
        means("please open YouTube and play my song from Sumit ke", "Play")
        means("hey breezy. open youtube and play maaye song by sumedh k", "Play")
        means("play lo-fi on spotify", "Play")
    }

    @Test fun apps() {
        means("open youtube and search for cats", "App")
        means("tap search", "App")
        means("scroll down", "App")
        means("don't tap send", "Unknown")
    }

    @Test fun lost() {
        means("hey breezy I lost my mobile or phone", "FindPhone")
        means("where's my phone?", "FindPhone")
        means("found it", "FoundPhone")
        means("i lost my phone charger", "Unknown")
    }

    @Test fun morning() {
        means("good morning", "Briefing")
        means("hey breezy good morning", "Briefing")
        means("what's on my day", "Briefing")
    }

    @Test fun actions() {
        means("navigate to the airport", "Navigate")
        means("search for pasta recipes", "Search")
        means("whatsapp saying I'm on my way", "Share")
        means("payment mode", "PaymentMode")
        means("open youtube and search for cats", "App")
    }

    @Test fun safety() {
        assertTrue(Safety.blocked("com.phonepe.app", ""))
        assertTrue(Safety.blocked("com.google.android.apps.nbu.paisa.user", ""))
        assertTrue(Safety.blocked("com.android.settings", ""))
        assertFalse(Safety.blocked("com.google.android.youtube", "YouTube"))
        assertTrue(Safety.needsYes("Send"))
        assertTrue(Safety.needsYes("Delete chat"))
        assertFalse(Safety.needsYes("Search"))
        assertTrue(Safety.ownWords("message ravi saying I'm late", "I'm late"))
        assertFalse(Safety.ownWords("message ravi saying I'm late", "my address is 4 Hill Road"))
    }

    @Test fun followUps() {
        FollowUp.remember(Command.Torch(true), 0)
        assertEquals(Command.Torch(false), FollowUp.resolve("now turn it off", 1000))
        assertEquals(null, FollowUp.resolve("turn it off", 500000))
        assertEquals(null, FollowUp.resolve("louder", 1000))
        FollowUp.remember(Command.Call("amma"), 0)
        assertEquals(Command.Call("amma"), FollowUp.resolve("call her again", 1000))
        assertEquals(Command.Message("amma", "i'm late"), FollowUp.resolve("message her saying i'm late", 1000))
        FollowUp.remember(Command.Laptop("open youtube"), 0)
        assertEquals(Command.Laptop("volume up"), FollowUp.resolve("louder", 1000))
        assertEquals(Command.Laptop("pause"), FollowUp.resolve("pause it", 1000))
        assertEquals(null, FollowUp.resolve("delete it", 1000))
        FollowUp.clear()
    }

    @Test fun closeAndCache() {
        means("close youtube", "Leave")
        means("go home", "Leave")
        means("clear the cache", "ClearCache")
        assertEquals(Command.ClearCache("youtube"), parse("clear youtube cache"))
        means("cut the call", "EndCall")
    }
}
