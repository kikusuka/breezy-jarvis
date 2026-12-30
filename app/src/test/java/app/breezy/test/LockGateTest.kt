package app.breezy.test

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockGateTest {
    @Test fun lockedPhoneOnlyHelpsYouFindIt() {
        assertTrue(LockGate.allows(parse("I lost my phone")))
        for (said in listOf("call amma", "torch on", "send a message to ravi saying hi", "what do you remember", "tell me a joke"))
            assertFalse(said, LockGate.allows(parse(said)))
    }
}
