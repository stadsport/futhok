package dev.flowtype.voice

/**
 * "All caps urgent" writes URGENT: the word after "all caps" in capital letters, by fixed rules
 * (docs/phases/phase-11.md, task 7). Done before the cleanup model sees the text, and checked after
 * it, because the model either left the command as words or put the whole text in capitals.
 *
 * "In all caps", "type it in all caps and bold" and "the all caps warning" talk about capitals and
 * stay as they are.
 */
internal object SpokenCaps {
    private val ASKED = Regex("(?<![\\p{L}\\d'’-])all[\\s-]*caps\\b[,:]?\\s+([\\p{L}][\\p{L}'’-]*)", RegexOption.IGNORE_CASE)
    private val WORD = Regex("[\\p{L}\\d'’]+")
    private val NOT_AFTER = setOf("in", "with", "using", "use", "type", "typing", "typed", "write", "writing", "written", "wrote",
        "of", "no", "like", "the", "a", "an")
    private val NOT_THE_WORD = setOf("and", "or", "but", "so", "because", "is", "are", "was", "were", "for", "to", "when", "if",
        "please", "text", "letters", "words", "lock", "mode", "on", "off", "it", "that", "this", "too", "again", "here",
        "there", "now", "then", "with", "in", "at")

    /** [text] with each word asked for in capitals written so, and those [words]. */
    class Written(val text: String, val words: List<String>)

    fun asks(text: String) = write(text).words.isNotEmpty()

    fun write(text: String): Written {
        val words = mutableListOf<String>()
        val written = ASKED.replace(text) { asked ->
            val before = WORD.findAll(text.substring(0, asked.range.first)).lastOrNull()?.value?.lowercase()
            val word = asked.groupValues[1]
            if (before in NOT_AFTER || word.lowercase() in NOT_THE_WORD) asked.value else word.uppercase().also { words += it }
        }
        return Written(written, words)
    }

    /** [cleaned] with the capitals of [given] put back where the model wrote the word small. */
    fun keep(given: Written, cleaned: String): String {
        var text = cleaned
        for (word in given.words.distinct()) {
            val same = Regex("(?<![\\p{L}\\d'’-])" + Regex.escape(word) + "(?![\\p{L}\\d'’-])", RegexOption.IGNORE_CASE)
            val now = same.findAll(text).toList()
            val then = same.findAll(given.text).toList()
            if (now.isEmpty() || now.size != then.size && now.size != 1) continue
            // The same ones as in the text the model was given, counted from the start.
            val loud = if (now.size == then.size) then.indices.filter { then[it].value == word } else listOf(0)
            for (i in loud.reversed()) text = text.replaceRange(now[i].range, word)
        }
        return text
    }
}
