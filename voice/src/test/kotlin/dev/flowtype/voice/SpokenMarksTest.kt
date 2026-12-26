package dev.flowtype.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenMarksTest {
    private fun same(text: String) = assertEquals(text, SpokenMarks.write(text))

    @Test fun marksSaidAloudAreWritten() {
        assertEquals("Hello, how are you?", SpokenMarks.write("Hello comma how are you question mark"))
        assertEquals("That is amazing!", SpokenMarks.write("That is amazing exclamation point"))
        assertEquals("No, I don't think so.", SpokenMarks.write("No comma I don't think so full stop"))
        assertEquals("We could go today; tomorrow works too.", SpokenMarks.write("We could go today semicolon tomorrow works too period"))
        assertEquals("I need three things: eggs, milk, and bread.", SpokenMarks.write("I need three things colon eggs comma milk comma and bread period"))
    }

    @Test fun theSpeechModelsOwnPunctuationAroundANameGoes() {
        assertEquals("Are you coming tonight?", SpokenMarks.write("Are you coming tonight. Question mark."))
        assertEquals("What time does it start?", SpokenMarks.write("What time does it start, question mark?"))
        assertEquals("Wait! Did you see that?", SpokenMarks.write("Wait. Exclamation mark. Did you see that? Question mark."))
        assertEquals("Thanks for everything! See you soon.", SpokenMarks.write("Thanks for everything exclamation point. See you soon."))
        assertEquals("a capital the speech model gave for its own full stop", "Hello, how are you?", SpokenMarks.write("Hello. Comma. How are you? Question mark."))
        assertEquals("a name keeps its capital", "Thanks, Maria is here.", SpokenMarks.write("Thanks. Comma. Maria is here."))
        assertEquals("So, I think so.", SpokenMarks.write("So. Comma. I think so."))
    }

    @Test fun whatFollowsAFullStopStartsWithACapital() {
        assertEquals("See you at five. Then we eat.", SpokenMarks.write("See you at five full stop then we eat full stop"))
        assertEquals("Is it done? Yes.", SpokenMarks.write("is it done question mark yes full stop".replaceFirstChar { it.uppercase() }))
    }

    @Test fun bracketsOnlyAsAPair() {
        assertEquals("It's on the left (next to the bank) so you can't miss it.",
            SpokenMarks.write("It's on the left open parenthesis next to the bank close parenthesis so you can't miss it."))
        assertEquals("Bring ID (a passport), please.", SpokenMarks.write("Bring ID open bracket a passport close bracket, please."))
        same("Leave the open bracket where it is.")
        same("Please close brackets you open.")
    }

    @Test fun bracketsTheModelTookAwayArePutBack() {
        val given = "It's on the left (next to the bank) so you can't miss it."
        assertEquals(given, SpokenMarks.keepBrackets(given, "It's on the left, next to the bank, so you can't miss it."))
        assertEquals(given, SpokenMarks.keepBrackets(given, given))
        assertEquals("the words went too: nothing to do", "It's on the left.", SpokenMarks.keepBrackets(given, "It's on the left."))
        assertEquals("No brackets.", SpokenMarks.keepBrackets("No brackets", "No brackets."))
    }

    @Test fun periodAndColonNeedASignThatMarksAreDictated() {
        assertEquals("set off by the speech model", "I'll be there at five. Don't wait up.", SpokenMarks.write("I'll be there at five. Period. Don't wait up."))
        assertEquals("the last word", "See you at five.", SpokenMarks.write("See you at five period"))
        assertEquals("another mark was said", "Dear team, thanks for the hard work.", SpokenMarks.write("Dear team comma thanks for the hard work period"))
        assertEquals("\"all caps\" was said", "This is all caps important.", SpokenMarks.write("This is all caps important period"))
        same("See you at five period then we eat")
        same("The list is colon separated")
    }

    @Test fun namesThatAreWordsStay() {
        same("It was a period of two weeks when nothing worked.")
        same("I always forget the Oxford comma.")
        same("There's still a big question mark over the budget.")
        same("She has third period math with Mr. Lee.")
        same("He was treated for colon cancer last year.")
        same("Put a comma after the name and a period at the end.")
        same("The trial period ends on Friday.")
        same("It was a long waiting period.")
        same("It was a tough period.")
        same("Send a question mark emoji.")
        same("Question mark.")
        same("Commas matter.")
    }

    @Test fun aNameAtTheStartBelongsToWhatCameBefore() {
        assertTrue(SpokenMarks.startsWithName("Question mark. And then"))
        assertTrue(SpokenMarks.startsWithName("period"))
        assertFalse(SpokenMarks.startsWithName("Periods are short."))
        assertFalse(SpokenMarks.startsWithName("The comma"))
    }

    /** The owner's pass, 2026-12-25. */
    @Test fun aMisheardCommaIsPutRightWhenMarksAreDictated() {
        assertEquals("Hello, how are you?", SpokenMarks.write(SpokenMarks.hear("Hello, Kama. How are you? Question mark.")))
        for (kept in listOf("Hello, Kama. How are you?", "Say hi to Kama for me.", "Thanks comma Kama exclamation point")) assertEquals(kept, SpokenMarks.hear(kept))
        assertEquals("a name in the user's list", "Hello Kama question mark", SpokenMarks.hear("Hello Kama question mark", listOf("Kama")))
    }

    @Test fun theSpeechModelsPluralBracketsCount() {
        assertEquals("It's on the left (next to the bank), so you can't miss it.",
            SpokenMarks.write("It's on the left, open parentheses, next to the bank, close parentheses, so you can't miss it."))
    }
}
