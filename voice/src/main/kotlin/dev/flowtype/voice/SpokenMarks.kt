package dev.flowtype.voice

/**
 * Punctuation said aloud ("hello comma how are you question mark"), written as the mark by fixed
 * rules before the cleanup model sees the text (docs/phases/phase-11.md, task 7). The model left
 * most of these as words, and the drift guard refused the rest for the words that went.
 *
 * Only where the name is clearly meant as a mark. "A period of two weeks", "the Oxford comma",
 * "a big question mark over it" and "colon cancer" stay: a name after "a", "the" or "my", or after
 * or before a word it often goes with, is a word. "Period" and "colon" are words more often than
 * the others, so they also need a sign that marks are being dictated: the speech model set the
 * name off as a sentence of its own ("at five. Period."), another mark or "all caps" was said in
 * the same text, or the text ends with it. What these rules leave is the model's to judge.
 */
internal object SpokenMarks {
    private class Mark(val name: String, val sign: Char, val weak: Boolean = false)

    private val MARKS = listOf(
        Mark("comma", ','),
        Mark("full\\s+stop", '.'),
        Mark("question\\s+mark", '?'),
        Mark("exclamation\\s+(?:mark|point)", '!'),
        Mark("semi[\\s-]?colon", ';'),
        Mark("open(?:ing)?\\s+(?:paren(?:thesis|theses)?|brackets?)", '('),
        Mark("clos(?:e|ed|ing)\\s+(?:paren(?:thesis|theses)?|brackets?)", ')'),
        Mark("period", '.', weak = true),
        Mark("colon", ':', weak = true),
    )
    private const val NOT_A_WORD = "[\\p{L}\\d'’-]"
    /** Punctuation the speech model put before the name, the name, and punctuation after it. */
    private val SAID = Regex(
        "([,.;:?!]*)(\\s*)(?<!$NOT_A_WORD)(?:" + MARKS.joinToString("|") { "(${it.name})" } + ")(?!$NOT_A_WORD)([,.;:?!]*)",
        RegexOption.IGNORE_CASE,
    )
    private val STARTS = Regex("^\\W*(?:" + MARKS.joinToString("|") { it.name } + ")(?!$NOT_A_WORD)", RegexOption.IGNORE_CASE)
    private val WORD = Regex("[\\p{L}\\d'’]+")

    private val OWNED = setOf("a", "an", "the", "my", "your", "our", "their", "its")
    /** Before the name: it is talked about, not dictated. */
    private val BEFORE = OWNED + setOf("of", "with", "without", "use", "used", "using", "add", "added", "put", "insert", "type",
        "typed", "say", "said", "word", "called", "oxford", "serial", "big", "real", "huge", "little", "missing", "extra",
        "single", "trailing", "leading", "final", "inverted")
    private val AFTER = setOf("emoji", "key", "symbol", "sign", "character", "button", "splice", "of", "cancer", "cleanse",
        "health", "surgery", "screening", "drama", "pain")
    /** Before "period": a kind of period. */
    private val BEFORE_WEAK = setOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "last", "next",
        "trial", "grace", "waiting", "class", "time", "same", "long", "short", "whole", "entire", "free", "lunch", "rest",
        "cooling", "billing", "pay", "notice", "probation", "this", "that", "what", "which", "per", "each", "every", "any",
        "some", "one", "his", "her")
    /** Words the speech model may have given a capital only because it took the name for a sentence's end. */
    private val SMALL = setOf("how", "what", "when", "where", "why", "who", "which", "the", "a", "an", "and", "but", "or", "so",
        "then", "thanks", "thank", "please", "we", "you", "he", "she", "it", "they", "this", "that", "these", "those", "there",
        "here", "is", "are", "was", "were", "do", "does", "did", "can", "could", "will", "would", "should", "if", "as", "at",
        "in", "on", "for", "to", "with", "my", "your", "our", "his", "her", "their", "not", "no", "yes", "also", "just",
        "let's", "tomorrow", "today", "tonight", "see", "have", "has", "had")

    /** Whether [text] begins with a mark's name, which then belongs to what came before it. */
    fun startsWithName(text: String) = STARTS.containsMatchIn(text)

    /** How the speech model has written "comma" (the owner's pass, 2026-12-25: "Hello, Kama. How are you?"). */
    private val MISHEARD = Regex("(?<!$NOT_A_WORD)kamm?a(?!$NOT_A_WORD)(?!\\s+sutra)", RegexOption.IGNORE_CASE)

    /**
     * [text] with a misheard "comma" put right. It is also a name, so only when another mark was said
     * in the same text, no comma was heard as one, and the name is not in the user's own list.
     */
    fun hear(text: String, vocabulary: List<String> = emptyList()): String = when {
        !MISHEARD.containsMatchIn(text) || Regex("\\bcomma\\b", RegexOption.IGNORE_CASE).containsMatchIn(text) -> text
        vocabulary.any { MISHEARD.containsMatchIn(it) } || write(text) == text -> text
        else -> MISHEARD.replace(text, "comma")
    }

    fun write(text: String): String {
        val said = SAID.findAll(text).map(::Name).toList()
        if (said.isEmpty()) return text
        val opens = said.filter { it.mark.sign == '(' }
        val closes = said.filter { it.mark.sign == ')' }
        for (name in said) {
            val before = WORD.findAll(text.substring(0, name.match.range.first)).map { it.value.lowercase() }.toList().takeLast(3)
            val after = WORD.find(text, name.match.range.last + 1)?.value?.lowercase()
            name.clear = when (name.mark.sign) {
                // Brackets only as a pair.
                '(' -> closes.any { it.match.range.first > name.match.range.first }
                ')' -> opens.any { it.match.range.first < name.match.range.first }
                else -> before.isNotEmpty() && before.last() !in BEFORE && after !in AFTER
            }
            if (name.mark.weak && name.clear) {
                val setOff = name.match.groupValues[1].isNotEmpty()
                val last = text.substring(name.match.range.last + 1).isBlank()
                name.clear = before.last() !in BEFORE_WEAK && (setOff || (last && before.none { it in OWNED }))
                name.unsure = !name.clear && before.last() !in BEFORE_WEAK
            }
        }
        // Marks are being dictated: "period" and "colon" count too.
        if (said.any { it.clear } || SpokenCaps.asks(text)) said.filter { it.unsure }.forEach { it.clear = true }

        val out = StringBuilder()
        var from = 0
        var lower = false
        var upper = false
        fun take(piece: String) {
            var s = piece
            if (out.isNotEmpty() && s.isNotEmpty()) {
                val word = WORD.find(s)?.takeIf { s.substring(0, it.range.first).isBlank() }?.value
                if (upper && word != null) s = s.replaceFirst(word, word.replaceFirstChar { it.uppercase() })
                if (lower && word != null && word.lowercase() in SMALL) s = s.replaceFirst(word, word.replaceFirstChar { it.lowercase() })
            }
            out.append(s)
        }
        for (name in said.filter { it.clear }) {
            val range = name.match.range
            take(text.substring(from, range.first))
            from = range.last + 1
            val sign = name.mark.sign
            val rest = text.substring(from).trimStart()
            while (out.isNotEmpty() && out.last().isWhitespace()) out.setLength(out.length - 1)
            when (sign) {
                '(' -> out.append(" (")
                // What the speech model put after a closing bracket stays: "(a passport), please".
                ')' -> out.append(sign).append(name.match.groupValues.last()).append(if (rest.isEmpty()) "" else " ")
                else -> { out.append(sign); if (rest.isNotEmpty()) out.append(' ') }
            }
            from = text.length - rest.length
            upper = sign in ".?!"
            // A capital after a comma that the speech model put there for its own full stop.
            lower = sign in ",;:" && (name.match.groupValues[1] + name.match.groupValues.last()).any { it in ".?!" }
        }
        take(text.substring(from))
        return out.toString()
    }

    /**
     * [cleaned] with the brackets of [given], the text the model was given, put back where the model
     * took them away and left the words between them.
     */
    fun keepBrackets(given: String, cleaned: String): String {
        if ('(' in cleaned) return cleaned
        var text = cleaned
        for (inside in Regex("\\(([^()]+)\\)").findAll(given).map { it.groupValues[1] }) {
            val words = WORD.findAll(inside).map { Regex.escape(it.value) }.toList()
            if (words.isEmpty()) continue
            // With the commas the model set them off with instead.
            val there = Regex(",?\\s*\\b(" + words.joinToString("\\W+") + ")\\b(,?)", RegexOption.IGNORE_CASE).find(text) ?: continue
            text = text.replaceRange(there.range, " (" + there.groupValues[1] + ")")
        }
        return text
    }

    private class Name(val match: MatchResult) {
        val mark = MARKS[(2 until 2 + MARKS.size).first { match.groups[it + 1] != null } - 2]
        var clear = false
        var unsure = false
    }
}
