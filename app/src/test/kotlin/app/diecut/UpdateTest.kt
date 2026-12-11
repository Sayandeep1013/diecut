package app.diecut

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateTest {
    @Test
    fun versionsCompareAsNumbers() {
        assertTrue(UpdateRules.compare("1.10.0", "1.9.0") > 0)
        assertTrue(UpdateRules.compare("1.3.0", "1.2.0") > 0)
        assertEquals(0, UpdateRules.compare("v1.3.0", "1.3"))
        assertTrue(UpdateRules.compare("1.2.0", "1.3.0") < 0)
        // A build of work in progress counts as its base version, so any release past it is offered.
        assertTrue(UpdateRules.compare("1.3.0", "1.0.0-dev.40") > 0)
    }

    @Test
    fun onlyDiecutsOwnApksAreOffered() {
        val good = "https://github.com/Sayandeep1013/diecut/releases/download/v1.3.0/diecut-v1.3.0.apk"
        assertEquals(good, UpdateRules.ours(good))
        assertNull(UpdateRules.ours("https://github.com/someone/else/releases/download/v1/x.apk"))
        assertNull(UpdateRules.ours("https://github.com/Sayandeep1013/diecut/releases/download/../../x/y.apk"))
        assertNull(UpdateRules.ours("https://github.com/Sayandeep1013/diecut/releases/download/v1/x%2F.apk"))
        assertNull(UpdateRules.ours("https://github.com/Sayandeep1013/diecut/releases/download/v1.3.0/diecut-v1.3.0.aab"))
        assertNull(UpdateRules.ours(null))
        assertEquals("https://github.com/Sayandeep1013/diecut/releases/latest", UpdateRules.page("https://evil.example/"))
    }

    @Test
    fun laterWaitsAndSkipIsForThatVersionOnly() {
        val now = 1_000_000_000L
        val until = now + UpdateRules.SNOOZE_MS
        assertTrue(UpdateRules.shouldOffer("1.3.0", null, null, 0, now))
        assertFalse(UpdateRules.shouldOffer("1.3.0", null, "1.3.0", until, now))
        assertTrue(UpdateRules.shouldOffer("1.3.0", null, "1.3.0", until, until))
        // A newer version than the one put off is offered at once.
        assertTrue(UpdateRules.shouldOffer("1.4.0", null, "1.3.0", until, now))
        assertFalse(UpdateRules.shouldOffer("1.3.0", "1.3.0", null, 0, now))
        assertTrue(UpdateRules.shouldOffer("1.4.0", "1.3.0", null, 0, now))
        // Not put off for ever if the clock was wound back.
        assertTrue(UpdateRules.shouldOffer("1.3.0", null, "1.3.0", until, now - UpdateRules.SNOOZE_MS))
    }

    @Test
    fun asksGitHubAtMostEverySixHours() {
        val now = 10 * UpdateRules.EVERY_MS
        assertTrue(UpdateRules.due(0, now))
        assertFalse(UpdateRules.due(now - 60_000, now))
        assertTrue(UpdateRules.due(now - UpdateRules.EVERY_MS, now))
        assertTrue(UpdateRules.due(now + 60_000, now))
    }
}
