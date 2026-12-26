package dev.flowtype.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CleanupPiecesTest {
    private val long = "I talked to the landlord about the kitchen sink."
    private val other = "The plumber can come by on Thursday morning at nine."

    private fun pieces(vararg texts: String) = assertEquals(texts.toList(), CleanupPieces.of(texts.joinToString(" ")))
    private fun together(vararg texts: String) = assertEquals(listOf(texts.joinToString(" ")), CleanupPieces.of(texts.joinToString(" ")))

    @Test fun longSentencesAreCutShortOnesJoin() {
        pieces(long, other)
        pieces("Hi Sam. $long", other)
        pieces(long, "Thanks. $other")
        together("Yes.", "Sure.", "See you.")
    }

    @Test fun correctionsStayWithWhatTheyCorrect() {
        for (next in listOf("No wait, the bathroom one.", "Scratch that.", "Sorry, the bathroom sink.", "Actually, make that the shower.",
            "I meant the bathroom.", "Never mind.", "Oops, the bathroom.", "Um.")) together(long, next)
    }

    @Test fun whatReplacesSomethingTakenBackStaysToo() {
        together("Tell her I can't make it.", "Actually, scratch that.", "Tell her I'll be ten minutes late.")
        pieces("$long Never mind. The bathroom one is worse than that.", other)
    }

    @Test fun aCorrectionCanReachBackToTheStart() {
        together(long, other, "Oh, and I said Thursday but I meant Friday.")
        val many = List(10) { "$long $other" }.joinToString(" ")
        assertTrue("but not through a very long text", CleanupPieces.of("$many I meant Friday.").size > 1)
    }

    @Test fun commandsQuotesAndNumbersStayWhole() {
        together(long, "New paragraph.", other)
        together("$long New line", "And the rest of it.")
        together("She said, quote, I will be there by nine o'clock.", "Do not be late.", "Unquote.")
        together("You can reach me at the office on 555.", "0199 is the end of it.")
    }

    @Test fun shortFormsAreNotEnds() {
        assertEquals(listOf("Ask Dr. Lee at 5 p.m. today.", "Then call."), CleanupPieces.sentences("Ask Dr. Lee at 5 p.m. today. Then call."))
        assertEquals(listOf("It costs 4.50 at example.com today."), CleanupPieces.sentences("It costs 4.50 at example.com today."))
    }

    @Test fun moreSpeechNeverChangesPiecesAlreadyFollowedByASentence() {
        val all = listOf(long, other, "Hi there.", "No wait, not him.", "I will bring the salad and some bread for everyone.", "New paragraph.", "See you there on Sunday with all the kids.", "Bye.")
        for (n in 2..all.size) {
            val before = CleanupPieces.of(all.take(n - 1).joinToString(" ")).dropLast(1)
            assertEquals(before, CleanupPieces.of(all.take(n).joinToString(" ")).take(before.size))
        }
    }

    @Test fun nothingIsLost() {
        val text = "$long $other Hi. No. New paragraph. $long"
        assertEquals(text, CleanupPieces.of(text).joinToString(" "))
        assertTrue(CleanupPieces.of("").isEmpty())
    }

    @Test fun aMarksNameSaidAfterItsSentenceStaysWithIt() {
        val pieces = CleanupPieces.of("Are you really coming to the dinner tonight with us. Question mark. I need to know by five so I can book.")
        assertEquals("Are you really coming to the dinner tonight with us. Question mark.", pieces.first().substringBefore(" I need"))
    }
}
