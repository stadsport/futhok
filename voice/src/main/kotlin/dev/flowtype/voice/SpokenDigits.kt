package dev.flowtype.voice

/**
 * Numbers read out digit by digit ("four one five, five five five, oh one nine eight"), written in
 * digits by fixed rules before the cleanup model sees them. The model dropped or moved a digit in
 * four of ten such texts (docs/BENCHMARKS.md, 2026-12-25), the drift guard then rightly refused its
 * answer, and the whole dictation stayed as said: what the owner saw as "no cleanup".
 *
 * Only what is clearly a string of digits: four or more, at least one of them spelled out, in groups
 * of two or more where the speaker paused. "One, two, three, four" and "two tables for eight" stay.
 */
internal object SpokenDigits {
    private val WORDS = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
    private const val DIGIT = "(?:zero|oh|one|two|three|four|five|six|seven|eight|nine|\\d+)"
    private const val FILLER = "(?:u+m+|u+h+|er|erm)"
    /** Between two digits: a space, or a pause (comma, full stop, dash), with any "um" said there. */
    private const val GAP = "(?:\\s*[,.–-]?\\s+(?:$FILLER[,.]?\\s+)*)"
    /** "Eight hundred" opens a phone number. */
    private const val HUNDRED = "(?:(?:one|two|three|four|five|six|seven|eight|nine)\\s+hundred$GAP)"
    private val RUN = Regex("(?<![\\p{L}\\d'-])(?:(?:one$GAP)?$HUNDRED)?(?!oh\\b)$DIGIT(?:$GAP$DIGIT)+(?![\\p{L}\\d'-])", RegexOption.IGNORE_CASE)
    private val ITEM = Regex("hundred|$DIGIT|$FILLER|[,.–-]", RegexOption.IGNORE_CASE)

    fun write(text: String): String = RUN.replace(text) { digits(it.value) ?: it.value }

    private fun digits(run: String): String? {
        val groups = mutableListOf(StringBuilder())
        var spelled = false
        var stops = false
        for (item in ITEM.findAll(run).map { it.value.lowercase() }) {
            when {
                item == "hundred" -> groups.last().append("00")
                item == "." -> { stops = true; groups += StringBuilder() }
                item.length == 1 && !item[0].isLetterOrDigit() -> groups += StringBuilder()
                item[0].isDigit() -> groups.last().append(item)
                item == "oh" -> { spelled = true; groups.last().append('0') }
                item in WORDS -> { spelled = true; groups.last().append(WORDS.indexOf(item)) }
                // A filler: nothing.
            }
        }
        val said = groups.filter { it.isNotEmpty() }
        val all = said.joinToString("")
        if (!spelled || all.length < 4 || said.any { it.length < 2 }) return null
        // Across full stops only for what is a phone number by its length.
        if (stops && all.length !in setOf(7, 10, 11)) return null
        return when {
            all.length == 10 -> "${all.take(3)}-${all.substring(3, 6)}-${all.drop(6)}"
            all.length == 11 && all[0] == '1' -> "1-${all.substring(1, 4)}-${all.substring(4, 7)}-${all.drop(7)}"
            all.length == 7 -> "${all.take(3)}-${all.drop(3)}"
            else -> all
        }
    }
}
