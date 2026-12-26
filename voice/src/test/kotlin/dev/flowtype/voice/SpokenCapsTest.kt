package dev.flowtype.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenCapsTest {
    private fun same(text: String) {
        assertEquals(text, SpokenCaps.write(text).text)
        assertEquals(emptyList<String>(), SpokenCaps.write(text).words)
    }

    @Test fun theWordAfterAllCapsIsWrittenInCapitals() {
        assertEquals("This is URGENT.", SpokenCaps.write("This is all caps urgent.").text)
        assertEquals("Do NOT open the oven.", SpokenCaps.write("Do all caps not open the oven.").text)
        assertEquals("STOP. Don't send it yet.", SpokenCaps.write("All caps stop. Don't send it yet.").text)
        assertEquals("The meeting is MANDATORY, for everyone.", SpokenCaps.write("The meeting is all caps, mandatory, for everyone.").text)
        assertEquals("I said NO. And DON'T ask.", SpokenCaps.write("I said all-caps no. And all caps don't ask.").text)
        assertEquals(listOf("NO", "DON'T"), SpokenCaps.write("I said all-caps no. And all caps don't ask.").words)
    }

    @Test fun talkAboutCapitalsStays() {
        same("He wrote the whole email in all caps.")
        same("Please don't type in all caps, it feels like shouting.")
        same("The title should be in all caps and bold.")
        same("The text is all caps and hard to read.")
        same("Read the all caps warning first.")
        same("That's all. Caps are on the shelf.")
    }

    @Test fun capitalsTheModelTookAwayArePutBack() {
        val given = SpokenCaps.write("um this is all caps urgent so call me")
        assertEquals("This is URGENT, so call me.", SpokenCaps.keep(given, "This is urgent, so call me."))
        assertEquals("This is URGENT, so call me.", SpokenCaps.keep(given, "This is URGENT, so call me."))
        assertEquals("the word is gone: nothing to do", "Call me.", SpokenCaps.keep(given, "Call me."))
        val second = SpokenCaps.write("do not run, I said do all caps not run")
        assertEquals("only the one asked for", "Do not run, I said do NOT run.", SpokenCaps.keep(second, "Do not run, I said do not run."))
        assertEquals("Nothing asked.", SpokenCaps.keep(SpokenCaps.write("nothing asked"), "Nothing asked."))
    }
}
