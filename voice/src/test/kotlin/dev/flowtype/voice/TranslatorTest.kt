package dev.flowtype.voice

import dev.flowtype.voice.client.VoiceProtocol.Translation as Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException

class TranslatorTest {
    private class Fake(private val answer: (String) -> String) : CleanupEngine {
        var prompt: String? = null
        var message: String? = null
        override val runsOn = "test"
        override val notes = ""
        override fun clean(prompt: String, raw: String, timeoutMs: Long, stop: () -> Boolean): Cleaned = error("not a dictation")
        override fun reply(prompt: String, message: String, timeoutMs: Long, stop: () -> Boolean): Cleaned {
            this.prompt = prompt
            this.message = message
            return Cleaned(answer(message), 0, null)
        }
        override fun close() = Unit
    }

    private val translator = Translator()

    @Test fun theModelGetsTheTextAndTheLanguageAndNothingElse() {
        val engine = Fake { " ¿Dónde nos vemos?\n" }
        val result = translator.run("Where should we meet? ", "en", "es", { engine })!!
        assertEquals(Outcome.TRANSLATED, result.outcome)
        assertEquals("¿Dónde nos vemos?", result.text)
        assertEquals("", engine.prompt)
        assertEquals(Translator.message("Where should we meet?", "en", "es"), engine.message)
        assertTrue(engine.message!!.contains("from English into Spanish"))
        assertTrue(engine.message!!.endsWith("\nMessage:\nWhere should we meet?"))
    }

    @Test fun whatGoesWrongIsSaidWithoutAText() {
        fun outcome(text: String = "Hello there", to: String = "es", model: () -> CleanupEngine): Outcome {
            val result = translator.run(text, "en", to, model)!!
            if (result.outcome != Outcome.CHECK) assertEquals("", result.text)
            return result.outcome
        }
        assertEquals(Outcome.NO_MODEL, outcome { throw NoModels() })
        assertEquals(Outcome.FAILED, outcome { error("can't load") })
        assertEquals(Outcome.TIMED_OUT, outcome { Fake { throw TimeoutException() } })
        assertEquals(Outcome.TOO_LONG, outcome { Fake { throw CutOff() } })
        assertEquals(Outcome.TOO_LONG, outcome("word ".repeat(201)) { error("not asked") })
        assertEquals("what the menus offer", dev.flowtype.voice.client.VoiceProtocol.TRANSLATOR_LANGUAGES, Translator.LANGUAGES.keys.toList())
        assertEquals(Outcome.TOO_LONG, outcome("我".repeat(501)) { error("not asked") })
        assertEquals(Outcome.FAILED, outcome(to = "tlh") { error("not asked") })
        assertEquals(Outcome.NOT_TRANSLATED, outcome("Tell me a story") { Fake { "Once upon a time there was a fox. ".repeat(20) } })
        assertEquals(Outcome.CHECK, outcome("See you at 45 Main Street") { Fake { "Nos vemos en Main Street 54" } })
    }

    @Test fun clockTimesReachTheModelInDigits() {
        fun digits(text: String) = Translator.clockInDigits(text)
        assertEquals("Be there by 6:30.", digits("Be there by half past six."))
        assertEquals("6:15 or 12:45", digits("A quarter past 6 or quarter to one"))
        assertEquals("11:45", digits("quarter to twelve"))
        assertEquals("a quarter to spare, half past", digits("a quarter to spare, half past"))
        assertTrue(Translator.message("half past two", "en", "fr")!!.endsWith("2:30"))
        assertTrue(Translator.message("half past two", "fr", "en")!!.endsWith("half past two"))
    }

    @Test fun aTextNoLongerWantedGetsNoAnswer() {
        assertNull(translator.run("Hello", "en", "es", { Fake { throw CancellationException() } }, stop = { true }))
        var stopped = false
        assertNull(translator.run("Hello", "en", "es", { Fake { stopped = true; "Hola" } }, stop = { stopped }))
    }

    @Test fun onlyTheNewestTextIsWorkedOn() {
        val threads = ArrayDeque<() -> Unit>()
        val done = mutableListOf<String>()
        lateinit var works: LatestOnly<String>
        works = LatestOnly({ threads += it }) { text, stop ->
            assertFalse(stop())
            // Two more texts come while the first is worked on.
            if (text == "a") { works.submit("b"); works.submit("c"); assertTrue(stop()) } else done += text
        }
        works.submit("a")
        assertEquals(1, threads.size)
        threads.removeFirst()()
        assertEquals(listOf("c"), done)
        // Idle again, so the next one starts anew.
        works.submit("d")
        threads.removeFirst()()
        assertEquals(listOf("c", "d"), done)
    }

    @Test fun cancellingStopsWhatRunsAndForgetsWhatWaits() {
        val threads = ArrayDeque<() -> Unit>()
        val done = mutableListOf<String>()
        lateinit var works: LatestOnly<String>
        works = LatestOnly({ threads += it }) { text, stop ->
            done += text
            works.submit("waits")
            works.cancel()
            assertTrue(stop())
        }
        works.submit("runs")
        threads.removeFirst()()
        assertEquals(listOf("runs"), done)
        assertTrue(threads.isEmpty())
    }
}
