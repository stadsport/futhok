package dev.flowtype.voice

import dev.flowtype.voice.client.VoiceProtocol.Translation as Outcome

/**
 * What code can tell about a translation without knowing the languages: whether links, addresses and
 * numbers came through, and whether it is a translation at all. A wrong word gets past it, so the
 * user always sees a translation before it is inserted. Tuned on the benchmark's outputs (docs/BENCHMARKS.md).
 */
internal object TranslationGuard {
    private val LINK = Regex("""(?:https?://|www\.)[^\s，。、）]+|[\w.+-]+@[\w-]+(?:\.[\w-]+)+""")
    private val THOUSANDS = Regex("""(?<=\d)[.,'\u00A0\u202F ](?=\d{3}(?!\d))""")
    private val DIGITS = Regex("""[0-9]+""")
    private const val CHINESE_DIGITS = "一二三四五六七八九"
    private val CHINESE = Regex("[零${CHINESE_DIGITS}两十百]+")
    /** Numbers up to this are often written as words, and hours as 3 or as 15. */
    private const val SMALL = 12
    private const val FEW_WORDS = 4
    /** A Chinese character says about as much as this many letters. */
    private const val HAN_LETTERS = 4
    private const val LONGER = 2.5
    private const val SHORT = 30

    fun check(text: String, translated: String, to: String): Outcome = when {
        !isTranslation(text.trim(), translated.trim(), to) -> Outcome.NOT_TRANSLATED
        links(text).any { it !in translated } || !numbersKept(text, translated) || lines(translated) > lines(text) -> Outcome.CHECK
        else -> Outcome.TRANSLATED
    }

    private fun isTranslation(text: String, translated: String, to: String): Boolean {
        if (translated.isEmpty()) return false
        if (length(translated) > LONGER * maxOf(length(text), SHORT)) return false
        // A name or a link alone may stay as it is.
        val words = LINK.replace(text, " ").split(Regex("\\s+")).count { w -> w.any(Char::isLetter) }
        if (words >= FEW_WORDS && translated == text) return false
        val han = translated.count(::isHan)
        return if (to == "zh") words < FEW_WORDS || han > 0 else han * 2 <= translated.count(Char::isLetter)
    }

    private fun numbersKept(text: String, translated: String): Boolean {
        val before = numbers(text)
        val after = numbers(translated)
        val written = chineseNumbers(translated)
        val lost = before.filter { n -> after.none { same(n, it) } && written.none { same(n, it) } }
        val added = after.filter { n -> before.none { same(n, it) } }
        // "ten" may become 10 and 3 may become "tres", but a number in place of another is wrong.
        return lost.isEmpty() || (added.isEmpty() && lost.all { it <= SMALL })
    }

    private fun same(a: Long, b: Long) = a == b || (minOf(a, b) in 1..SMALL && maxOf(a, b) in SMALL..24 && maxOf(a, b) - minOf(a, b) == 12L)

    /** Whole numbers in a text without its links; "3,000", "3.000" and "3 000" are one, "3:30" is two, zeros don't count. */
    private fun numbers(text: String): Set<Long> =
        DIGITS.findAll(THOUSANDS.replace(LINK.replace(text, " "), "")).mapNotNull { it.value.toLongOrNull() }.filter { it != 0L }.toSet()

    /** Numbers up to 999 in Chinese characters: 6:40 often becomes 六点四十分. */
    private fun chineseNumbers(text: String): Set<Long> = CHINESE.findAll(text).map { found ->
        var sum = 0L
        var digit = 0L
        for (c in found.value) when (c) {
            '百' -> { sum += maxOf(digit, 1) * 100; digit = 0 }
            '十' -> { sum += maxOf(digit, 1) * 10; digit = 0 }
            '零' -> digit = 0
            '两' -> digit = 2
            else -> digit = CHINESE_DIGITS.indexOf(c) + 1L
        }
        sum + digit
    }.toSet()

    private fun links(text: String) = LINK.findAll(text).map { it.value.trimEnd('.', ',', '!', '?', ')', ';', ':') }

    private fun lines(text: String) = text.trim().count { it == '\n' }
    private fun length(text: String) = text.sumOf { if (isHan(it)) HAN_LETTERS else 1 }
    private fun isHan(c: Char) = Character.UnicodeScript.of(c.code) == Character.UnicodeScript.HAN
}
