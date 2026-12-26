package dev.flowtype.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class SpokenDigitsTest {
    private fun same(text: String) = assertEquals(text, SpokenDigits.write(text))

    /** The four the model got wrong on the Fold7, 2026-12-25. */
    @Test fun phoneNumbersTheModelGotWrong() {
        assertEquals("My new number is 617-555-0142.", SpokenDigits.write("My new number is six one seven, five five five, oh one four two."))
        assertEquals("Call the office at 800-555-1212, extension four.", SpokenDigits.write("Call the office at eight hundred five five five one two one two, extension four."))
        assertEquals("it's now 206-555-0177. Text me", SpokenDigits.write("it's now two zero six five five five zero one seven seven. Text me"))
        assertEquals("at seven thirty, and my cell is 310-555-0123.", SpokenDigits.write("at seven thirty, and my cell is three one zero five five five zero one two three."))
    }

    @Test fun groupsPausesAndFillers() {
        assertEquals("So my number is 415-555-0198. And", SpokenDigits.write("So my number is four one five. Five five five. Zero one nine eight. And"))
        assertEquals("My number is 555-555-0142.", SpokenDigits.write("My number is five five five uh five five five zero one four two."))
        assertEquals("or call 555-0199.", SpokenDigits.write("or call five five five zero one nine nine."))
        assertEquals("The door code is 0074.", SpokenDigits.write("The door code is zero zero seven four."))
        assertEquals("the zip is 94103.", SpokenDigits.write("the zip is nine four one oh three."))
        assertEquals("Call 1-800-555-1212 now", SpokenDigits.write("Call one eight hundred five five five one two one two now"))
        assertEquals("partly in digits already", "It's 415-555-0198.", SpokenDigits.write("It's 415 five five five zero one nine eight."))
        assertEquals("FIVE of them", "Code 5512 works", SpokenDigits.write("Code Five five one two works"))
    }

    @Test fun whatIsNotAStringOfDigitsStays() {
        same("We need two tables for eight people at seven thirty.")
        same("Count with me: one, two, three, four, five.")
        same("One two three, go!")
        same("Call nine one one.")
        same("In 2024 2025 and 2026 we grew.")
        same("Oh one more thing.")
        same("I have two. Five of them are broken. Three four people came.")
        same("She is the one two doors down.")
        same("About eight hundred people came.")
        same("It costs three hundred and five dollars.")
        same("Chapter one. Two years later.")
        same("My number is 415-555-0198.")
        same("")
    }
}
