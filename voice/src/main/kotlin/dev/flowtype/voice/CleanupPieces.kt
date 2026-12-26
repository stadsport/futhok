package dev.flowtype.voice

/**
 * Cuts a dictation into pieces that can be cleaned one by one while the user is still talking
 * (Phase 4, task 5). A piece is one or more whole sentences with at least [MIN_WORDS] words, and
 * whatever the model needs to see together stays together: a correction with the sentence it
 * corrects and with what replaces it, spoken commands with what surrounds them, a mark's name said after its sentence ("Question mark."), a quote, a number read out with pauses. Where
 * a text is cut depends only on the text up to there and the sentence after it, so a longer version
 * of the same text gives the same first pieces. Only "I said this, but I meant that" joins everything.
 */
internal object CleanupPieces {
    const val MIN_WORDS = 8
    /** "I said Friday but I meant Saturday" can reach back this far, about what the model cleans in time. */
    private const val REACH_WORDS = 80
    private val REACHES_BACK = Regex("\\bmeant\\b", RegexOption.IGNORE_CASE)

    private val END = Regex("[.?!…]+[\"'”’)]*\\s+")
    private val SHORT_FORM = Regex("(?:^|\\s)(?:mr|mrs|ms|dr|st|vs|etc|no|[a-z]|[ap]\\.m)\\.$", RegexOption.IGNORE_CASE)
    private val COMMAND = Regex("\\bnew\\W+(?:paragraph|line)\\b", RegexOption.IGNORE_CASE)
    private val COMMAND_LAST = Regex("\\bnew\\W+(?:paragraph|line)\\W*$", RegexOption.IGNORE_CASE)
    private val QUOTE = Regex("\\bquote\\b", RegexOption.IGNORE_CASE)
    private val UNQUOTE = Regex("\\b(?:unquote|end\\W+quote)\\b", RegexOption.IGNORE_CASE)

    fun words(text: String) = text.split(Regex("\\s+")).count { w -> w.any(Char::isLetterOrDigit) }

    fun sentences(text: String): List<String> {
        val out = mutableListOf<String>()
        var from = 0
        for (end in END.findAll(text)) {
            val next = text.getOrNull(end.range.last + 1) ?: break
            val sentence = text.substring(from, end.range.last + 1).trim()
            if (next.isLowerCase() || SHORT_FORM.containsMatchIn(sentence)) continue
            out += sentence
            from = end.range.last + 1
        }
        text.substring(from).trim().let { if (it.isNotEmpty()) out += it }
        return out
    }

    fun of(text: String): List<String> {
        val pieces = mutableListOf<String>()
        var last = ""
        for (sentence in sentences(text)) {
            if (REACHES_BACK.containsMatchIn(sentence) && pieces.sumOf(::words) + words(sentence) <= REACH_WORDS) {
                val all = pieces.joinToString(" ")
                pieces.clear()
                if (all.isNotEmpty()) pieces += all
            }
            val before = pieces.lastOrNull()
            if (before == null || (words(before) >= MIN_WORDS && !DriftGuard.takesBack(last) && !together(before, sentence))) pieces += sentence
            else pieces[pieces.lastIndex] = "$before $sentence"
            last = sentence
        }
        return pieces
    }

    private fun together(before: String, next: String) =
        DriftGuard.corrects(next) || DriftGuard.onlyFillers(next) ||
            COMMAND.containsMatchIn(next) || COMMAND_LAST.containsMatchIn(before) || SpokenMarks.startsWithName(next) ||
            QUOTE.findAll(before).count() > UNQUOTE.findAll(before).count() ||
            (before.trimEnd('.', '?', '!', ' ').lastOrNull()?.isDigit() == true && next.first().isDigit())
}
