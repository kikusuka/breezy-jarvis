package app.breezy.test

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeTest {
    @Test fun unreadableButtonsAreAskedAbout() {
        assertTrue(Safety.needsYes(""))
        assertTrue(Safety.needsYes("भेजें"))
        assertTrue(Safety.needsYes("➤"))
        assertFalse(Safety.needsYes("Search"))
    }

    @Test fun loneCodesAreHidden() {
        for (said in listOf("483920", "48 39 20.", "the code is 483920")) assertEquals("(private, not saved)", Journal.clean(said))
        assertEquals("volume 20 percent at 7:30", Journal.clean("volume 20 percent at 7:30"))
    }

    @Test fun hiddenCallerRingsTheSecondTime() {
        assertFalse(CallRules.rings("", emptySet(), null, 1000))
        assertTrue(CallRules.rings("", emptySet(), 1000, 2000))
    }

    @Test fun hinglishNoIsNo() {
        assertEquals(Command.Unknown, parse("torch on mat karo"))
    }
}
