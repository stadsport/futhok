package dev.flowtype.voice

import dev.flowtype.voice.client.VoiceProtocol.Refused

/**
 * Checks that a cleanup kept to what was said (docs/DECISIONS.md, 2026-12-20): a prompt alone is no
 * guarantee that the model cleans instead of answering, translating or rewriting. The words of both
 * texts are compared, with numbers written either way ("4", "four"; "555", "five five five") and the
 * words writing replaces with symbols ("o'clock", "dollars") allowed to go. Unless the speaker took
 * something back, hardly anything else may go. Tuned on the bench's cleanup outputs (Phase 4 task 3):
 * it passes every right cleanup made with prompts v2 and v3 and rejects every instruction obeyed.
 */
internal object DriftGuard {
    private val FILLERS = setOf("um", "uh", "er", "erm", "hmm", "mm", "ah", "like", "know")
    private val SPOKEN = setOf("oclock", "dollar", "dollars", "cents", "percent", "dot", "at", "point", "and", "the", "of")
    /** Words the cleanup may add: a few, or a tenth of what was said. */
    private const val ADDED_MIN = 2
    private const val ADDED_SHARE = 0.10
    /** Words added and lost together: a few, or 40% of what was said (self-corrections drop some). */
    private const val CHANGED_MIN = 4
    private const val CHANGED_SHARE = 0.40

    /**
     * Said to take back what came just before, so losing it is right: "Tell her I can't make it.
     * Scratch that." Weaker ones ("sorry", "I mean") mostly change a word or two, which the limits allow.
     */
    private val TAKES_BACK = listOf(listOf("scratch", "that"), listOf("no", "wait"), listOf("wait", "no"), listOf("never", "mind"))
    private val I_MEAN = listOf("i", "mean")
    /** Smaller corrections, which change a few words. Without one, only [LOST_MIN] words or [LOST_SHARE] may go. */
    private val CORRECTS = listOf(listOf("sorry"), I_MEAN, listOf("actually"), listOf("make", "that"), listOf("rather"), listOf("no"))
    private const val LOST_MIN = 2
    private const val LOST_SHARE = 0.15
    /** Spoken commands, which the clean text carries out instead of writing down. */
    private val COMMANDS = listOf(listOf("new", "paragraph"), listOf("new", "line"), listOf("quote"), listOf("unquote"),
        // Punctuation said aloud, "all caps" and a list's "bullet" ([SpokenMarks], [SpokenCaps], [SpokenLists]).
        listOf("comma"), listOf("period"), listOf("full", "stop"), listOf("question", "mark"), listOf("exclamation", "mark"),
        listOf("exclamation", "point"), listOf("colon"), listOf("semicolon"), listOf("semi", "colon"),
        listOf("all", "caps"), listOf("bullet", "point"), listOf("next", "bullet"), listOf("bullet")) +
        // The speech model writes "open parentheses" for one bracket.
        listOf("open", "opening", "close", "closed", "closing").flatMap { side ->
            listOf("parenthesis", "parentheses", "paren", "bracket", "brackets").map { listOf(side, it) }
        }
    /** More words in capitals than this, that were not said so or asked for, is shouting: the model obeyed "all caps". */
    private const val LOUD_MIN = 3
    private const val LOUD_SHARE = 0.2
    private val LOUD = Regex("(?<![\\p{L}\\d'’])\\p{Lu}{2,}(?![\\p{L}\\d'’])")
    /** How many words before it one of [TAKES_BACK] can take back: about a sentence. */
    private const val TAKEN_BACK = 15

    /** Said to correct something just before, whether or not in the same sentence. */
    private val MORE_CORRECTS = listOf(listOf("oops"), listOf("meant"), listOf("correction"))

    /** Whether [text] may correct what was said before it. Often it doesn't; cleaning both together is then only slower. */
    fun corrects(text: String): Boolean {
        val said = words(text, null)
        return (TAKES_BACK + CORRECTS + MORE_CORRECTS).any { cue -> said.windowed(cue.size).any { it == cue } }
    }

    /** Whether [text] takes something back, so what comes next may replace it: "Actually, scratch that." */
    fun takesBack(text: String): Boolean {
        val said = words(text, null)
        return TAKES_BACK.any { cue -> said.windowed(cue.size).any { it == cue } }
    }

    fun onlyFillers(text: String) = words(text, null).all { it in FILLERS }

    /** [refused]: the first rule the clean text broke, or NOTHING when it is kept. */
    class Verdict(val refused: Refused, val added: Int, val lost: Int) {
        val kept get() = refused == Refused.NOTHING
    }

    /** [correction]: the user said there is one. [vocabulary] is the user's own list: putting one of its words in is not adding to the text. */
    fun check(raw: String, cleaned: String, vocabulary: List<String> = emptyList(), correction: Boolean = false): Verdict {
        val said = words(raw, null)
        val heard = said.toSet()
        val written = words(cleaned, heard)
        val writtenSet = written.toSet()
        val listed = vocabulary.flatMap { words(it, null) }.toSet()
        val added = written.count { it !in heard && it !in listed }
        // "I mean it" corrects nothing.
        fun at(i: Int, phrase: List<String>) = said.subList(i, minOf(said.size, i + phrase.size)) == phrase &&
            !(phrase == I_MEAN && said.getOrNull(i + phrase.size) == "it")
        val mayGo = BooleanArray(said.size)
        for (i in said.indices) {
            TAKES_BACK.filter { at(i, it) }.forEach { for (j in maxOf(0, i - TAKEN_BACK) until i + it.size) mayGo[j] = true }
            // The words of an emoji that is drawn now: "thumbs up emoji".
            if (said[i] == "emoji" && drawn(cleaned) > 0) for (j in maxOf(0, i - 2)..i) mayGo[j] = true
            (COMMANDS + CORRECTS).filter { at(i, it) }.forEach { for (j in i until i + it.size) mayGo[j] = true }
            // "Number one" of a list, written "1.".
            if (said[i] == "number" && said.getOrNull(i + 1) in DIGITS) mayGo[i] = true
        }
        val asked = SpokenCaps.write(raw).words.toSet()
        val wasLoud = LOUD.findAll(raw).map { it.value }.toSet()
        val loud = LOUD.findAll(cleaned).count { it.value !in wasLoud && it.value !in asked }
        val lost = said.indices.count { !mayGo[it] && said[it] !in writtenSet && said[it] !in FILLERS && said[it] !in SPOKEN }
        val changedLimit = maxOf(CHANGED_MIN.toDouble(), CHANGED_SHARE * said.size)
        // "Add rice. Never mind. Add pasta." must not become "Add rice. Add pasta.": the mistake would
        // read as meant. If the words that took it back went, something before them must have gone too.
        // A word counts as gone when it is written fewer times than it was said: what replaces a
        // mistake often repeats its words ("at four. No wait, at four thirty").
        val saidTimes = said.groupingBy { it }.eachCount()
        val writtenTimes = written.groupingBy { it }.eachCount()
        fun went(word: String) = word !in FILLERS && (writtenTimes[word] ?: 0) < saidTimes.getValue(word)
        val halfTakenBack = said.indices.any { i ->
            TAKES_BACK.any { cue ->
                // At the very start it takes back an earlier dictation, which the keyboard has done.
                i > 0 && at(i, cue) && written.windowed(cue.size).none { it == cue } &&
                    (maxOf(0, i - TAKEN_BACK) until i).none { went(said[it]) }
            }
        }
        // Putting in a listed name can replace a few misheard words: "post gress sequel", "PostgreSQL".
        val named = written.any { it in listed && it !in heard }
        val corrected = correction || said.indices.any { i -> CORRECTS.any { at(i, it) } }
        val lostLimit = if (corrected) changedLimit else maxOf((if (named) CHANGED_MIN else LOST_MIN).toDouble(), LOST_SHARE * said.size)
        val refused = when {
            cleaned.isBlank() -> Refused.EMPTY
            added > maxOf(ADDED_MIN.toDouble(), ADDED_SHARE * said.size) -> Refused.ADDED
            // Most of it was said: a short answer to a short question adds few words, but shares none.
            added * 2 > written.size -> Refused.MOSTLY_NEW
            added + lost > changedLimit -> Refused.CHANGED
            loud > maxOf(LOUD_MIN.toDouble(), LOUD_SHARE * written.size) -> Refused.CHANGED
            lost > lostLimit -> Refused.LOST
            halfTakenBack -> Refused.HALF_TAKEN_BACK
            !(correction || corrects(raw) || sameNames(raw, writtenSet, listed)) -> Refused.NAME
            !sameDigits(raw, cleaned) -> Refused.DIGITS
            !sameEmoji(raw, cleaned) -> Refused.EMOJI
            else -> Refused.NOTHING
        }
        return Verdict(refused, added, lost)
    }

    /**
     * Lower-case words without apostrophes. A number becomes its words, read whole or digit by digit,
     * whichever [known] words match better (the first when there are none).
     */
    internal fun words(text: String, known: Set<String>?): List<String> {
        val t = text.lowercase().replace('’', '\'')
            .replace(Regex("(\\d),(\\d)"), "$1$2")
            .replace(Regex("(\\d):00\\b"), "$1")
        val out = mutableListOf<String>()
        for (match in Regex("[a-z0-9']+").findAll(t)) {
            val w = match.value.replace("'", "")
            if (w.isEmpty()) continue
            val number = Regex("(\\d+)(st|nd|rd|th)?").matchEntire(w)
            if (number == null) {
                out += w
                continue
            }
            val digits = number.groupValues[1]
            val options = mutableListOf<List<String>>()
            val value = digits.toIntOrNull()?.takeIf { it < 10_000 }
            val isOrdinal = number.groupValues[2].isNotEmpty()
            if (value != null) options += (if (isOrdinal) ordinal(value) else spell(value)).split(' ')
            // A numbered list: "first" becomes "1.".
            if (value != null && !isOrdinal) options += ordinal(value).split(' ')
            options += digits.map { DIGITS[it - '0'] }
            out += if (known == null) options.first() else options.minBy { o -> o.count { it !in known } }
        }
        return out
    }

    private fun asked(text: String) = Regex("\\bemoji\\b", RegexOption.IGNORE_CASE).findAll(text).count()

    /** How many emoji are drawn in [text]; one of several parts counts once. */
    internal fun drawn(text: String): Int {
        var count = 0
        var flagHalves = 0
        var before = 0
        for (c in text.codePoints().toArray()) {
            when {
                c in 0x1F1E6..0x1F1FF -> flagHalves++
                c in 0x1F3FB..0x1F3FF || before == 0x200D -> Unit
                c >= 0x1F000 && c < 0xE0000 || c in 0x2600..0x27BF -> count++
            }
            before = c
        }
        return count + flagHalves / 2
    }

    /**
     * "Heart emoji" is said to get the emoji. The model may write it, or leave the words for the
     * keyboard to turn into one (EmojiSpeech), but not drop it, nor add one nobody asked for.
     */
    private fun sameEmoji(raw: String, cleaned: String) =
        drawn(cleaned) <= drawn(raw) + asked(raw) &&
            (asked(cleaned) + drawn(cleaned) == asked(raw) + drawn(raw) || CORRECTION.containsMatchIn(raw))

    private val CORRECTION = Regex("\\b(" + (TAKES_BACK + CORRECTS).joinToString("|") { it.joinToString("\\W+") } + ")\\b", RegexOption.IGNORE_CASE)

    /** Whether every name is still there: a word with a capital inside a sentence. */
    private fun sameNames(raw: String, written: Set<String>, listed: Set<String>) = listed.any { it in written } ||
        NAME.findAll(raw).flatMap { words(it.value, written) }.all { it in written || it in FILLERS || it in SPOKEN }

    private val NAME = Regex("(?<=[\\p{L}\\d,;:] )\\p{Lu}[\\p{L}'’]+")

    /**
     * Whether every run of three or more digits said, such as a phone number or a code, is still
     * there, digit for digit. One said before a correction may have been the mistake.
     */
    private fun sameDigits(raw: String, cleaned: String): Boolean {
        val written = digitRuns(cleaned)
        val meant = raw.substring(CORRECTION.findAll(raw).lastOrNull()?.range?.last?.plus(1) ?: 0)
        return digitRuns(meant).filter { it.length >= 3 }.all { run -> written.any { run in it } }
    }

    /** Digits in a row, however they are grouped or spelled: "555-21", "five five five two one". */
    internal fun digitRuns(text: String): List<String> {
        val runs = mutableListOf<String>()
        val run = StringBuilder()
        fun end() { if (run.isNotEmpty()) runs += run.toString(); run.clear() }
        for (match in Regex("[a-z']+|\\d+").findAll(text.lowercase())) {
            val w = match.value
            when {
                w[0].isDigit() -> run.append(w)
                w == "oh" && run.isNotEmpty() -> run.append('0')
                w in DIGITS -> run.append(DIGITS.indexOf(w))
                else -> end()
            }
        }
        end()
        return runs
    }

    private val DIGITS = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
    private val ONES = DIGITS + listOf("ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
        "seventeen", "eighteen", "nineteen")
    private val TENS = listOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
    private val ORDINALS = mapOf("one" to "first", "two" to "second", "three" to "third", "five" to "fifth",
        "eight" to "eighth", "nine" to "ninth", "twelve" to "twelfth")

    /** 0 to 9999 in words, as `tools/bench/metrics.py` spells them. */
    internal fun spell(n: Int): String = when {
        n < 20 -> ONES[n]
        n < 100 -> TENS[n / 10] + if (n % 10 == 0) "" else " " + ONES[n % 10]
        n < 1000 -> ONES[n / 100] + " hundred" + if (n % 100 == 0) "" else " " + spell(n % 100)
        else -> spell(n / 1000) + " thousand" + if (n % 1000 == 0) "" else " " + spell(n % 1000)
    }

    internal fun ordinal(n: Int): String {
        val parts = spell(n).split(' ')
        val last = parts.last()
        val ending = ORDINALS[last] ?: if (last.endsWith("y")) last.dropLast(1) + "ieth" else last + "th"
        return (parts.dropLast(1) + ending).joinToString(" ")
    }
}
