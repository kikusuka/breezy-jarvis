package app.breezy.test

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutinesTest {
    private fun add(said: String) = (Routines.read(said) as Routines.Request.Add).routine

    @Test fun dailyRequests() {
        assertEquals(Routines.Routine(22, 0, "turn volume down"), add("turn volume down at 10pm every day"))
        assertEquals(Routines.Routine(22, 30, "mute"), add("Every night at 10:30, mute"))
    }

    @Test fun onlyHarmlessThingsRepeat() {
        for (said in listOf("call amma every day at 9 am", "every day at 9 am delete my photos"))
            assertTrue(Routines.read(said) is Routines.Request.Problem)
        assertTrue(Routines.read("every day at 9 mute") is Routines.Request.Problem)
        assertNull(Routines.read("mute"))
    }
}
