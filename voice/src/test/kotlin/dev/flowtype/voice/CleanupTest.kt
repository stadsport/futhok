package dev.flowtype.voice

import dev.flowtype.voice.client.VoiceProtocol.Cleanup as Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeoutException

class CleanupTest {
    private class Fake(private val answer: (String) -> String) : CleanupEngine {
        var prompt: String? = null
        override val runsOn = "test"
        override val notes = ""
        override fun reply(prompt: String, message: String, timeoutMs: Long, stop: () -> Boolean): Cleaned = error("not used")
        override fun clean(prompt: String, raw: String, timeoutMs: Long, stop: () -> Boolean): Cleaned {
            this.prompt = prompt
            return Cleaned(answer(raw), 0, null)
        }
        override fun close() = Unit
    }

    private fun ready(engine: CleanupEngine) = CompletableFuture.completedFuture(engine)
    private val cleanup = Cleanup({ "the prompt, maybe: ${it.maybe.map { m -> m.term }}" }, limitMs = 200)

    @Test fun cleanTextReplacesTheRawText() {
        val engine = Fake { "So I was thinking we could grab lunch tomorrow." }
        val result = cleanup.run("um so I was thinking we could uh grab lunch tomorrow", ready(engine))
        assertEquals(Outcome.CLEANED, result.outcome)
        assertEquals("So I was thinking we could grab lunch tomorrow.", result.text)
        assertEquals("the prompt, maybe: []", engine.prompt)
    }

    @Test fun theHintsReachTheModelAndFitTheField() {
        val engine = Fake { "Kubernetes help.\n" }
        val result = cleanup.run("Cooper Needs help.", ready(engine), CleanupHints(listOf(Vocabulary.Maybe("Cooper Needs", "Kubernetes")), singleLine = true))
        assertEquals("the prompt, maybe: [Kubernetes]", engine.prompt)
        assertEquals("Kubernetes help", result.text)
    }

    @Test fun oneLineFieldsGetNoLineBreaksOrFinalFullStop() {
        val search = CleanupHints(singleLine = true)
        assertEquals("Flights to Denver on Friday", search.fit("Flights to Denver\n on Friday."))
        assertEquals("How tall is it?", search.fit("How tall is it?"))
        assertEquals("Wait...", search.fit("Wait..."))
        assertEquals("Hi.\n\nBye.", CleanupHints.NONE.fit("Hi.\n\nBye."))
    }

    @Test fun theVocabularyPartIsSentOnlyWithSomethingToAsk() {
        val prompt = CleanupPrompt("Clean it.\n\n[vocabulary]\n{maybe}\n")
        assertEquals("Clean it.", prompt.text())
        assertEquals("Clean it.\n\n- \"Win\" may be Nguyen\n- \"prayer\" may be Priya",
            prompt.text(CleanupHints(listOf(Vocabulary.Maybe("Win", "Nguyen"), Vocabulary.Maybe("prayer", "Priya")))))
        assertEquals("No parts.", CleanupPrompt("No parts.\n").text(CleanupHints(listOf(Vocabulary.Maybe("prayer", "Priya")))))
    }

    @Test fun nothingToCleanIsSaidSo() {
        val result = cleanup.run("Yes.", ready(Fake { " Yes. " }))
        assertEquals(Outcome.UNCHANGED, result.outcome)
        assertEquals("Yes.", result.text)
    }

    @Test fun anAnswerInsteadOfACleanupKeepsTheRawText() {
        val result = cleanup.run("what's the weather", ready(Fake { "It's sunny." }))
        assertEquals(Outcome.DRIFTED, result.outcome)
        assertEquals("what's the weather", result.text)
    }

    @Test fun aModelStillLoadingAtTheLimitKeepsTheRawText() {
        val result = cleanup.run("um hi", CompletableFuture())
        assertEquals(Outcome.TIMED_OUT, result.outcome)
        assertEquals("um hi", result.text)
    }

    @Test fun aSlowModelKeepsTheRawText() {
        val slow = object : CleanupEngine by Fake({ it }) {
            override fun reply(prompt: String, message: String, timeoutMs: Long, stop: () -> Boolean): Cleaned = error("not used")
        override fun clean(prompt: String, raw: String, timeoutMs: Long, stop: () -> Boolean): Cleaned {
                assert(timeoutMs in 1..200) { "gets the time left: $timeoutMs" }
                throw TimeoutException()
            }
        }
        assertEquals(Outcome.TIMED_OUT, cleanup.run("um hi", ready(slow)).outcome)
    }

    @Test fun noModelOrAFailingOneKeepsTheRawText() {
        assertEquals(Outcome.NO_MODEL, cleanup.run("um hi", CompletableFuture.failedFuture(NoModels())).outcome)
        assertEquals(Outcome.FAILED, cleanup.run("um hi", CompletableFuture.failedFuture(IllegalStateException())).outcome)
        val broken = Fake { error("GPU lost") }
        val result = cleanup.run("um hi", ready(broken))
        assertEquals(Outcome.FAILED, result.outcome)
        assertEquals("um hi", result.text)
    }

    @Test fun aReplyThatRanIntoTheLimitIsNoticed() {
        // Counted on the Fold7 with a limit of 6: 33 tokens used, "I think we left the umbrella".
        val sent = LiteRtLm.wrap("I I think we left the the umbrella at the cafe")
        assertEquals(true, LiteRtLm.cutOff(33, sent, "I think we left the umbrella", 6))
        assertEquals("a usual text", false, LiteRtLm.cutOff(114, "x".repeat(235), "x".repeat(205), 512))
        // 500 Chinese characters in English, wrongly thought cut off on the Fold7.
        assertEquals("Chinese", false, LiteRtLm.cutOff(800, "x".repeat(450) + "我".repeat(500), "x".repeat(1500), 512))
        assertEquals("Chinese, cut off", true, LiteRtLm.cutOff(1290, "x".repeat(450) + "我".repeat(1000), "x".repeat(2200), 512))
        assertEquals("a long one that ended by itself", false, LiteRtLm.cutOff(700, "x".repeat(1500), "x".repeat(1450), 512))
    }

    @Test fun aForgottenParagraphIsPutBack() {
        assertEquals("It holds eighty people.\n\nBest, Tom", Cleanup.withBreaks("It holds eighty people. New paragraph. Best, Tom", "It holds eighty people. Best, Tom"))
        assertEquals("Milk.\nEggs.", Cleanup.withBreaks("Milk. New line. Eggs.", "Milk. Eggs."))
        val good = "Hi Ruth,\n\nSee you."
        assertEquals(good, Cleanup.withBreaks("Hi Ruth. New paragraph. See you.", good))
        assertEquals("words changed, nothing to go by", "Hi. Bye.", Cleanup.withBreaks("Hi. New paragraph. See you.", "Hi. Bye."))
        assertEquals("I need a new line of work. Really.", Cleanup.withBreaks("I need a new line of work. Really.", "I need a new line of work. Really."))
    }

    /** The owner's Telegram draft, 2026-12-25: the break came, and "New line." stayed as a sentence. */
    @Test fun aCommandLeftInAsWordsBecomesItsBreak() {
        val raw = "That one appeared to work very well. New line. This one also appeared to work well."
        val clean = "That one appeared to work very well.\nThis one also appeared to work well."
        assertEquals(clean, Cleanup.withBreaks(raw, "That one appeared to work very well. New line. This one also appeared to work well."))
        assertEquals("with its break as well", clean, Cleanup.withBreaks(raw, "That one appeared to work very well. New line.\nThis one also appeared to work well."))
        assertEquals(clean, Cleanup.withBreaks(raw, "That one appeared to work very well.\nNew line. This one also appeared to work well."))
        assertEquals(clean, Cleanup.withBreaks(raw, clean))
        assertEquals("Hi Dana,\n\nThe plumber is coming.", Cleanup.withBreaks("Hi Dana, new paragraph, the plumber is coming.", "Hi Dana, new paragraph, the plumber is coming."))
        // Not when it is part of a sentence.
        for (text in listOf("We need a new line of products for spring.", "They opened it. New line of work, he said.", "Can you start a new paragraph after this?", "I drew a new line.")) {
            assertEquals(text, Cleanup.withBreaks(text, text))
        }
    }

    @Test fun aBreakAskedForAtTheEndOrTheStartIsKept() {
        assertEquals("That worked well.\n", Cleanup.withBreaks("That worked well. New line.", "That worked well. New line."))
        assertEquals("the model took the words out", "That worked well.\n", Cleanup.withBreaks("That worked well. New line.", "That worked well."))
        assertEquals("That worked well.\n\n", Cleanup.withBreaks("That worked well, new paragraph", "That worked well."))
        assertEquals("\nThis one too.", Cleanup.withBreaks("New line. This one too.", "This one too."))
        assertEquals("\nThis one too.", Cleanup.withBreaks("New line. This one too.", "New line. This one too."))
        assertEquals("Milk.\nEggs.\n", Cleanup.withBreaks("Milk. New line. Eggs. New line.", "Milk. Eggs."))
        assertEquals("each of several", "A.\nB.\nC.", Cleanup.withBreaks("A. New line. B. New line. C.", "A. B. C."))
        assertEquals("\n", Cleanup.onlyBreaks("New line."))
        assertEquals("\n\n", Cleanup.onlyBreaks(" new paragraph "))
        assertEquals("\n\n", Cleanup.onlyBreaks("New line. New paragraph."))
        assertEquals(null, Cleanup.onlyBreaks("New line of products."))
        assertEquals(null, Cleanup.onlyBreaks(""))
    }

    @Test fun newLineAloneNeedsNoModel() {
        val never = java.util.concurrent.CompletableFuture<CleanupEngine>()
        val result = cleanup.run("New line.", never, limitMs = 0)
        assertEquals("\n", result.text)
        assertEquals(Outcome.CLEANED, result.outcome)
        assertEquals("not in a search box", Outcome.TIMED_OUT, cleanup.run("New line.", never, CleanupHints(singleLine = true), limitMs = 0).outcome)
    }

    /** For the keyboard's record of outcomes (Phase 11, task 1). */
    @Test fun aResultSaysHowLongItWaitedForTheModelAndWhichRuleRefusedIt() {
        var now = 0L
        val timed = Cleanup({ "" }, limitMs = 3000, now = { now })
        val loading = object : CompletableFuture<CleanupEngine>() {
            override fun get(timeout: Long, unit: java.util.concurrent.TimeUnit): CleanupEngine {
                now += 2_100_000_000 // the load takes 2.1 s more
                return Fake { it.removePrefix("um ") }
            }
        }
        val result = timed.run("um hi there", loading)
        assertEquals(Outcome.CLEANED, result.outcome)
        assertEquals(2100, result.loadWaitMs)
        assertEquals(dev.flowtype.voice.client.VoiceProtocol.Refused.NOTHING, result.refused)
        assertEquals(dev.flowtype.voice.client.VoiceProtocol.Refused.MOSTLY_NEW, cleanup.run("what's the weather", ready(Fake { "It's sunny." })).refused)
        // Real time, so a busy computer may take a little longer.
        val waited = cleanup.run("um hi", CompletableFuture()).loadWaitMs
        assertTrue("all of the limit, not $waited", waited in cleanup.limitMs..cleanup.limitMs + 1_000)
    }

    @Test fun marksAndCapitalsAreWrittenBeforeTheModelAndKeptAfterIt() {
        var given = ""
        val engine = Fake { given = it; "Hello, how are you? This is urgent, next to the bank, I think." }
        val result = cleanup.run("Hello comma how are you question mark this is all caps urgent open bracket next to the bank close bracket I think", ready(engine))
        assertEquals("Hello, how are you? This is URGENT (next to the bank) I think", given)
        assertEquals("Hello, how are you? This is URGENT (next to the bank) I think.", result.text)
        assertEquals(Outcome.CLEANED, result.outcome)
    }

    /** The owner's pass, 2026-12-25. */
    @Test fun aMisheardCommaAndPluralBracketsPassTheGuard() {
        val same = { text: String -> cleanup.run(text, ready(Fake { it })) }
        assertEquals("Hello, how are you?", same("Hello, Kama. How are you? Question mark.").text)
        assertEquals("It's on the left (next to the bank), so you can't miss it.",
            same("It's on the left, open parentheses, next to the bank, close parentheses, so you can't miss it.").text)
    }

    @Test fun theModelsBoldAndShoutingDoNotReachTheField() {
        assertEquals("The title is in all caps.", cleanup.run("the title is in all caps", ready(Fake { "**The title is in all caps.**" })).text)
        val shouted = cleanup.run("The title should be in all caps and bold.", ready(Fake { "**THE TITLE SHOULD BE IN ALL CAPS AND BOLD.**" }))
        assertEquals(Outcome.DRIFTED, shouted.outcome)
        assertEquals("The title should be in all caps and bold.", shouted.text)
    }

    @Test fun aListWhoseCountingWordsTheModelLostKeepsTheTextAsGiven() {
        val raw = "Here's the plan. 1. Pick up the cake. 2. Decorate the room. 3. Hide before she gets home."
        val lost = cleanup.run(raw, ready(Fake { "Here's the plan. 1. Pick up the cake. Decorate the room. Hide before she gets home." }))
        assertEquals(raw, lost.text)
        assertEquals("Here's the plan:\n1. Pick up the cake.\n2. Decorate the room.\n3. Hide before she gets home.", AheadCleanup.join(raw, listOf(lost), singleLine = false).text)
    }

    @Test fun aListIsLaidOutOverAllThePieces() {
        val first = Cleanup.Result("I need to do three things today. First, call the bank.", Outcome.CLEANED)
        val second = Cleanup.Result("Second, email Sam about the invoice. Third, book the flight.", Outcome.UNCHANGED)
        val joined = AheadCleanup.join("raw", listOf(first, second), singleLine = false)
        assertEquals("I need to do three things today.\n1. Call the bank.\n2. Email Sam about the invoice.\n3. Book the flight.", joined.text)
        assertEquals(Outcome.CLEANED, joined.outcome)
        assertEquals("in a field of one line", "To buy: 1. Milk 2. Eggs", AheadCleanup.join("raw", listOf(Cleanup.Result("To buy. One, milk. Two, eggs.", Outcome.CLEANED)), singleLine = true).text)
    }
}
