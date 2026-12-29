package app.breezy.test

import app.breezy.test.Gestures.Swipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GesturesTest {
    @Test fun clearSwipes() {
        assertEquals(Swipe.UP, Gestures.read(5f, -150f, 200))
        assertEquals(Swipe.DOWN, Gestures.read(0f, 120f, 200))
        assertEquals(Swipe.LEFT, Gestures.read(-200f, 20f, 200))
        assertEquals(Swipe.RIGHT, Gestures.read(200f, -20f, 200))
    }

    @Test fun tapsSlowDragsAndDiagonalsDoNothing() {
        assertNull(Gestures.read(3f, 4f, 80))
        assertNull(Gestures.read(0f, -300f, 900))
        assertNull(Gestures.read(100f, -100f, 200))
    }
}
