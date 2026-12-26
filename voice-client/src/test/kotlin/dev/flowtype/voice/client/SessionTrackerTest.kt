package dev.flowtype.voice.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionTrackerTest {
    private val tracker = SessionTracker()

    @Test
    fun repliesFromAnOlderSessionAreDropped() {
        val first = tracker.begin()
        val second = tracker.begin()
        assertNull(tracker.accept(first, VoiceProtocol.FINAL, 0, "old"))
        assertEquals("new", tracker.accept(second, VoiceProtocol.PARTIAL, 0, "new"))
        assertTrue(tracker.active)
    }

    @Test
    fun theTextSoFarSurvivesTheProcessDying() {
        val session = tracker.begin()
        tracker.accept(session, VoiceProtocol.PARTIAL, 0, "hello there")
        assertEquals("hello there", tracker.died())
        assertFalse(tracker.active)
        assertNull("only once", tracker.died())
    }

    @Test
    fun anErrorCarriesTheTextSoFarAndEndsTheSession() {
        val session = tracker.begin()
        tracker.accept(session, VoiceProtocol.PARTIAL, 0, "half")
        assertEquals("half", tracker.accept(session, VoiceProtocol.ERROR, 0, null))
        assertNull(tracker.accept(session, VoiceProtocol.LEVEL, 0, null))
    }

    @Test
    fun aFinalTextEndsTheSession() {
        val session = tracker.begin()
        assertEquals("done", tracker.accept(session, VoiceProtocol.FINAL, 0, "done"))
        assertNull(tracker.died())
    }

    @Test
    fun aNewSessionStartsWithNoText() {
        val first = tracker.begin()
        tracker.accept(first, VoiceProtocol.PARTIAL, 0, "first")
        tracker.begin()
        assertEquals("", tracker.died())
    }

    @Test
    fun aCleanupFollowsItsFinalTextOnce() {
        val n = tracker.begin()
        assertEquals("raw", tracker.accept(n, VoiceProtocol.FINAL, 0, "raw", cleaning = true))
        assertFalse(tracker.active)
        assertEquals("Clean.", tracker.accept(n, VoiceProtocol.CLEANED, 0, "Clean."))
        assertNull("only once", tracker.accept(n, VoiceProtocol.CLEANED, 0, "again"))
    }

    @Test
    fun noCleanupIsAcceptedUnlessOneWasAnnounced() {
        val n = tracker.begin()
        tracker.accept(n, VoiceProtocol.FINAL, 0, "raw")
        assertNull(tracker.accept(n, VoiceProtocol.CLEANED, 0, "Clean."))
    }

    @Test
    fun aCleanupForAnOlderOrCancelledSessionIsDropped() {
        val first = tracker.begin()
        tracker.accept(first, VoiceProtocol.FINAL, 0, "raw", cleaning = true)
        val second = tracker.begin()
        assertNull("a new dictation began", tracker.accept(first, VoiceProtocol.CLEANED, 0, "Clean."))
        tracker.accept(second, VoiceProtocol.FINAL, 0, "raw 2", cleaning = true)
        tracker.end()
        assertNull("cancelled", tracker.accept(second, VoiceProtocol.CLEANED, 0, "Clean 2."))
    }

    @Test
    fun cleaningAloneTakesOneAnswerAndNothingElse() {
        val n = tracker.beginCleaning("both")
        assertFalse(tracker.active)
        assertNull(tracker.accept(n, VoiceProtocol.PARTIAL, 0, "x"))
        assertEquals("Both.", tracker.accept(n, VoiceProtocol.CLEANED, 0, "Both."))
        assertNull(tracker.accept(n, VoiceProtocol.CLEANED, 0, "again"))
        tracker.beginCleaning("both")
        assertEquals("both", tracker.cleaningDied())
    }

    @Test
    fun theRawTextComesBackIfTheProcessDiesWhileCleaning() {
        val n = tracker.begin()
        tracker.accept(n, VoiceProtocol.FINAL, 0, "raw", cleaning = true)
        assertNull("the session itself was over", tracker.died())
        assertEquals("raw", tracker.cleaningDied())
        assertNull(tracker.cleaningDied())
    }
}
