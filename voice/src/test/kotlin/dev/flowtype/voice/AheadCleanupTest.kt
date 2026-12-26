package dev.flowtype.voice

import dev.flowtype.voice.client.VoiceProtocol.Cleanup as Outcome
import java.util.concurrent.CancellationException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AheadCleanupTest {
    /** Takes out "um", and waits as told, giving up as the real one does. */
    private class Fake(override val runsOn: String = "gpu", private val waitMs: (String) -> Long = { 0 }) : CleanupEngine {
        val asked = java.util.Collections.synchronizedList(mutableListOf<String>())
        val given = java.util.Collections.synchronizedList(mutableListOf<String>())
        @Volatile var prepared = 0
        override val notes = ""
        override fun prepare(prompt: String) { prepared++ }
        override fun reply(prompt: String, message: String, timeoutMs: Long, stop: () -> Boolean): Cleaned = error("not used")
        override fun clean(prompt: String, raw: String, timeoutMs: Long, stop: () -> Boolean): Cleaned {
            asked += raw
            val end = System.nanoTime() + waitMs(raw) * 1_000_000
            val late = System.nanoTime() + timeoutMs * 1_000_000
            while (System.nanoTime() < end) {
                if (stop()) throw CancellationException()
                if (System.nanoTime() > late) throw TimeoutException()
                Thread.sleep(2)
            }
            given += raw
            return Cleaned(raw.replace(Regex("(?i)\\bum,? "), ""), 0, null)
        }
        override fun close() = Unit
    }

    private val one = "So um I talked to the landlord about the kitchen sink."
    private val two = "He said um the plumber can come by on Thursday morning."
    private val three = "Can you um be home then?"

    private class Session(val engine: Fake, model: Future<CleanupEngine> = CompletableFuture.completedFuture(engine), limitMs: Long = 2000, singleLine: Boolean = false) {
        @Volatile var cancelled = false
        val done = CountDownLatch(1)
        private val answered = CountDownLatch(1)
        @Volatile var result: Cleanup.Result? = null
        val ahead = AheadCleanup(Cleanup({ "prompt" }, limitMs), model, { CleanupHints.NONE }, singleLine, { cancelled }, done::countDown)

        fun until(what: () -> Boolean) {
            val end = System.nanoTime() + 5_000_000_000
            while (!what()) { check(System.nanoTime() < end) { "never happened; asked ${engine.asked}" }; Thread.sleep(2) }
        }

        fun finish(text: String, whole: Boolean = false): Cleanup.Result {
            ahead.finish(text, whole) { result = it; answered.countDown() }
            assertTrue(answered.await(5, TimeUnit.SECONDS))
            assertTrue("the model is given back", done.await(5, TimeUnit.SECONDS))
            return result!!
        }
    }

    @Test fun finishedSentencesAreCleanedBeforeTheStop() {
        val s = Session(Fake())
        s.ahead.partial(one)
        s.until { s.engine.prepared > 0 }
        Thread.sleep(120)
        assertEquals("it may not be over yet", emptyList<String>(), s.engine.asked.toList())
        s.ahead.partial("$one He said um")
        s.until { one in s.engine.given }
        s.ahead.partial("$one $two Can you um")
        s.until { two in s.engine.given }
        val result = s.finish("$one $two $three")
        assertEquals(listOf(one, two, three), s.engine.asked.toList())
        assertEquals(Outcome.CLEANED, result.outcome)
        assertEquals("So I talked to the landlord about the kitchen sink. He said the plumber can come by on Thursday morning. Can you be home then?", result.text)
    }

    @Test fun aSentenceHeardDifferentlyInTheEndIsCleanedAgain() {
        val s = Session(Fake())
        s.ahead.partial("$one He said um")
        s.until { one in s.engine.given }
        val heard = one.replace("sink", "sync")
        assertEquals("So I talked to the landlord about the kitchen sync. Can you be home then?", s.finish("$heard $three").text)
        assertEquals("the rest goes in one piece", "$heard $three", s.engine.asked.last())
    }

    @Test fun aCorrectionIsCleanedWithWhatItCorrects() {
        val s = Session(Fake())
        s.ahead.partial("$one He said um")
        s.until { one in s.engine.given }
        s.finish("$one No wait, it was the bathroom.")
        assertEquals("$one No wait, it was the bathroom.", s.engine.asked.last())
    }

    @Test fun aPieceInProgressIsWaitedForOnlyIfItIsStillWanted() {
        val wanted = Session(Fake(waitMs = { if (it == one) 150 else 0 }))
        wanted.ahead.partial("$one He said um")
        wanted.until { one in wanted.engine.asked }
        wanted.finish("$one $two")
        assertEquals(listOf(one, two), wanted.engine.asked.toList())

        val dropped = Session(Fake(waitMs = { if (it == one) 60_000 else 0 }))
        dropped.ahead.partial("$one He said um")
        dropped.until { one in dropped.engine.asked }
        assertEquals(two.replace("um ", ""), dropped.finish(two).text)
    }

    @Test fun whatWasCleanedStaysWhenTheEndTakesTooLong() {
        val s = Session(Fake(waitMs = { if (it == two) 60_000 else 0 }), limitMs = 150)
        s.ahead.partial("$one He said um")
        s.until { one in s.engine.given }
        val result = s.finish("$one $two")
        assertEquals(Outcome.CLEANED, result.outcome)
        assertEquals("So I talked to the landlord about the kitchen sink. $two", result.text)
    }

    @Test fun onTheCpuNothingHappensBeforeTheStop() {
        val s = Session(Fake(runsOn = "cpu"))
        s.ahead.partial("$one $two Can you um")
        Thread.sleep(150)
        assertEquals(0, s.engine.prepared)
        s.finish("$one $two $three")
        assertEquals(listOf("$one $two $three"), s.engine.asked.toList())
    }

    @Test fun aModelThatNeverLoadsKeepsTheRawText() {
        val s = Session(Fake(), model = CompletableFuture(), limitMs = 100)
        s.ahead.partial("$one $two Can you um")
        val result = s.finish("$one $two")
        assertEquals(Outcome.TIMED_OUT, result.outcome)
        assertEquals("$one $two", result.text)
    }

    @Test fun cancellingOrClosingStopsTheWorkAndAnswersNothing() {
        for (cancel in listOf(true, false)) {
            val s = Session(Fake(waitMs = { 60_000 }))
            s.ahead.partial("$one He said um")
            s.until { one in s.engine.asked }
            if (cancel) s.cancelled = true else s.ahead.close()
            assertTrue(s.done.await(5, TimeUnit.SECONDS))
            assertNull(s.result)
        }
    }

    @Test fun closingAfterTheStopStillAnswers() {
        val s = Session(Fake(waitMs = { 100 }))
        val answered = CountDownLatch(1)
        s.ahead.finish(one) { s.result = it; answered.countDown() }
        s.ahead.close()
        assertTrue(answered.await(5, TimeUnit.SECONDS))
        assertEquals(Outcome.CLEANED, s.result!!.outcome)
    }

    @Test fun aOneLineFieldLosesOnlyTheLastFullStop() {
        val s = Session(Fake(), singleLine = true)
        s.ahead.partial("$one He said um")
        s.until { one in s.engine.given }
        assertEquals("So I talked to the landlord about the kitchen sink. He said the plumber can come by on Thursday morning", s.finish("$one $two").text)
    }

    @Test fun aSpokenEditIsNeverCut() {
        val s = Session(Fake())
        s.finish("$one $two", whole = true)
        assertEquals(listOf("$one $two"), s.engine.asked.toList())
    }

    /** For the keyboard's record of outcomes (Phase 11, task 1): counts and states, never words. */
    @Test fun theAnswerSaysHowItWent() {
        val s = Session(Fake())
        s.ahead.partial("$one $two Can you")
        s.until { one in s.engine.given }
        val facts = s.finish("$one $two $three").facts!!
        assertEquals(3, facts.pieces)
        assertEquals(1, facts.ahead)
        assertEquals(listOf(Outcome.CLEANED, Outcome.CLEANED), facts.outcomes)
        assertEquals(CleanupPieces.words("$one $two $three"), facts.words)
        assertTrue(facts.gpu)
        assertEquals(dev.flowtype.voice.client.VoiceProtocol.Refused.NOTHING, facts.refused)
        assertTrue(facts.tookMs >= 0 && facts.loadWaitMs >= 0)
        for (word in listOf("landlord", "plumber", "kitchen")) assertTrue(word !in facts.toString())
    }
}
