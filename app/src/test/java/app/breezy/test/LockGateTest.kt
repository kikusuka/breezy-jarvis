package app.breezy.test

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LockGateTest {
    @Test fun lockedPhoneOnlyHelpsYouFindIt() {
        assertTrue(LockGate.allows(parse("I lost my phone")))
        assertFalse(LockGate.allows(parse("I found my phone")))
        for (said in listOf("call amma", "torch on", "send a message to ravi saying hi", "what do you remember", "tell me a joke"))
            assertFalse(said, LockGate.allows(parse(said)))
    }
}

class VolumeWordsTest {
    @Test fun politeAskForTheLaptop() {
        assertTrue(parse("hey could you please open downloads folder on my laptop") == Command.Laptop("open downloads folder"))
    }


    @Test fun lowMeansDown() {
        assertTrue(parse("turn the volume low") == Command.VolumeStep(false))
        assertTrue(parse("volume is too low") == Command.VolumeStep(true))
    }
}
