package app.breezy.test

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

class JournalTest {
    private fun dir(): File = Files.createTempDirectory("log").toFile()
    private fun all(d: File) = ByteArrayOutputStream().also { Journal.export(d, it) }.toString("UTF-8")

    @Test fun secretsAreNotWritten() {
        val d = dir()
        Journal.write(d, "YOU", "my password is tiger")
        Journal.write(d, "YOU", "use AIzaSyA1234567890abcdefghijklmn")
        assertFalse(all(d).contains("tiger"))
        assertFalse(all(d).contains("AIza"))
    }

    @Test fun oldPartsAreZippedInOrderAndCapped() {
        val d = dir()
        for (i in 1..200) Journal.write(d, "DID", "step $i.", 1000L + i, part = 500, cap = 100_000)
        assertTrue(d.listFiles()!!.any { it.name.endsWith(".gz") })
        assertTrue(all(d).indexOf("step 1.") < all(d).indexOf("step 200."))
        assertTrue(Journal.recent(d, 50).contains("step 151."))
        for (i in 201..600) Journal.write(d, "DID", "step $i.", 2000L + i, part = 500, cap = 1000)
        assertFalse(all(d).contains("step 1."))
        assertTrue(all(d).contains("step 600."))
    }
}
