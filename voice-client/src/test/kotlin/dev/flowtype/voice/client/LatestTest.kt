package dev.flowtype.voice.client

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LatestTest {
    private val latest = Latest()

    @Test fun onlyTheNewestRequestIsAnsweredAndOnlyOnce() {
        val first = latest.ask()
        val second = latest.ask()
        assertFalse(latest.answered(first))
        assertTrue(latest.answered(second))
        assertFalse(latest.answered(second))
    }

    @Test fun aDroppedRequestIsNotAnswered() {
        val request = latest.ask()
        assertTrue(latest.drop())
        assertFalse(latest.answered(request))
        assertFalse("nothing is on the way", latest.drop())
    }
}
