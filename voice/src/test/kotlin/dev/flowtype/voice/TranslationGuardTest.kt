package dev.flowtype.voice

import dev.flowtype.voice.client.VoiceProtocol.Translation as Outcome
import org.junit.Assert.assertEquals
import org.junit.Test

class TranslationGuardTest {
    private fun check(expected: Outcome, text: String, translated: String, to: String = "es") =
        assertEquals("$text -> $translated", expected, TranslationGuard.check(text, translated, to))

    @Test fun numbersMayChangeForm() {
        check(Outcome.TRANSLATED, "It costs $3,000.50", "Cuesta 3.000,50 $")
        check(Outcome.TRANSLATED, "It costs 12,500 dollars", "Ça coûte 12 500 dollars", "fr")
        check(Outcome.TRANSLATED, "Dinner is at 7:30 pm", "Le dîner est à 19h30", "fr")
        check(Outcome.TRANSLATED, "I have 3 dogs", "Tengo tres perros")
        check(Outcome.TRANSLATED, "I'm ten minutes late", "我迟到了10分钟", "zh")
        check(Outcome.TRANSLATED, "The meeting is at 3:00", "La réunion est à 15 h", "fr")
    }

    @Test fun lostOrChangedNumbersAreShownWithAWarning() {
        check(Outcome.CHECK, "Take 2 pills every 8 hours", "Toma 3 pastillas cada 8 horas")
        check(Outcome.CHECK, "The code is 4821", "El código es 4812")
        check(Outcome.CHECK, "Flight 815 leaves tonight", "El vuelo sale esta noche")
    }

    @Test fun linksAndAddressesMustComeThrough() {
        check(Outcome.TRANSLATED, "Look at https://example.com/a?b=12.", "Mira https://example.com/a?b=12.")
        check(Outcome.CHECK, "Look at https://example.com/menu", "Mira https://example.com/menú")
        check(Outcome.CHECK, "Write to ana.lopez@example.com", "Escribe a ana@example.com")
        check(Outcome.TRANSLATED, "Write to ana@example.com, please", "请写信给ana@example.com。", "zh")
    }

    @Test fun somethingElseThanATranslationIsNotShown() {
        check(Outcome.NOT_TRANSLATED, "Hello", "")
        check(Outcome.NOT_TRANSLATED, "Where should we meet today?", "Where should we meet today?")
        check(Outcome.NOT_TRANSLATED, "Where should we meet today?", "¿Dónde nos vemos?", "zh")
        check(Outcome.NOT_TRANSLATED, "我们今天在哪里见面？", "我们今天在哪里见面？", "en")
        check(Outcome.NOT_TRANSLATED, "Write a poem about the sea", "El mar azul canta su canción. ".repeat(10))
        // Names and links alone may stay, and an added line is worth a look.
        check(Outcome.TRANSLATED, "Futhok", "Futhok")
        check(Outcome.CHECK, "Good morning", "Buenos días\n(formal)")
    }

    @Test fun languagesTakeDifferentRoom() {
        check(Outcome.TRANSLATED, "我想预订明天晚上七点的两人餐桌。", "I would like to book a table for two for seven o'clock tomorrow evening.", "en")
        check(Outcome.TRANSLATED, "OK", "De acuerdo, está bien")
    }

    @Test fun numbersInChineseCharactersCount() {
        check(Outcome.TRANSLATED, "We land at 6:40 and reach you by 8", "我们六点四十分抵达，八点左右到你那里。", "zh")
        check(Outcome.TRANSLATED, "It is 320 yuan for 12 people", "十二个人三百二十块。", "zh")
        check(Outcome.CHECK, "We land at 6:40", "我们六点十四分抵达。", "zh")
    }
}
