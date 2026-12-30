package app.breezy.test

import app.breezy.test.CallRules.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallRulesTest {
    @Test fun requests() {
        assertEquals(Request.Start(listOf("amma"), 60), CallRules.read("Only let amma's calls through for an hour"))
        assertEquals(Request.Start(listOf("amma", "ravi"), 30), CallRules.read("only answer calls from amma and ravi for 30 minutes"))
        assertEquals(Request.Start(emptyList(), 120), CallRules.read("silence all calls for 2 hours"))
        assertEquals(Request.Stop, CallRules.read("let all calls through"))
        assertNull(CallRules.read("call amma"))
        assertNull(CallRules.read("only let me know"))
    }

    @Test fun whoRings() {
        val allowed = setOf(CallRules.key("98765 43210"))
        assertTrue(CallRules.rings("+91 98765 43210", allowed, null, 0))
        assertFalse(CallRules.rings("+91 90000 00000", allowed, null, 0))
        assertFalse(CallRules.rings("", allowed, null, 0))
        assertTrue(CallRules.rings("+91 90000 00000", allowed, 1_000, 60_000))
        assertFalse(CallRules.rings("+91 90000 00000", allowed, 0, 600_000))
    }
}
