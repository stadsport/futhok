package dev.flowtype.voice

/**
 * Items counted off aloud ("First, call the bank. Second, email Sam.") laid out as a numbered list,
 * and items each begun with "bullet" as a bulleted one, by fixed rules (docs/phases/phase-11.md,
 * task 7). Done on the clean text of the whole dictation: the cleanup model keeps the counting
 * words and punctuates, and these rules do the layout, so a list looks the same every time.
 *
 * A list is two or more items counted in order from one, each counting word at the start of a
 * sentence or clause: "first", "second" (also "firstly", "first of all", and "finally" or "lastly"
 * for the last one); "number one", "number two"; "one", "two" when a pause follows ("One, milk.");
 * or "1.", "2." as the speech model sometimes writes them. "The first thing I noticed", "one dog,
 * two cats" and "One, two, three, go!" are not lists.
 *
 * Said without pauses, "one milk, two eggs, three bread" could be amounts. It is a list from three
 * items on, when an item after the first is no plural: nobody buys "three bread".
 */
internal object SpokenLists {
    private val COUNT = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")
    /** The start of the text or a line, or after a mark that ends a sentence or clause: not the colon of "10:30". */
    private const val START = "(?:^|(?<=[.?!,;:][ \\t])|(?<=\\n))[ \\t]*(?:and[ \\t]+)?"
    private const val PAUSE = "\\s*[,:.]+\\s*"
    private val ORDINAL = Regex(
        START + "(first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth)(?:ly)?(?:[ \\t]+of[ \\t]+all|[ \\t]+off)?" +
            "(?![\\p{L}\\d'’-])($PAUSE|\\s+)",
        RegexOption.IGNORE_CASE,
    )
    private val ORDINALS = listOf("first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth")
    /** After "first" with no pause: it is a word of the sentence. */
    private val NOT_COUNTING = setOf("thing", "things", "time", "times", "of", "one", "ones", "place", "half", "thought",
        "thoughts", "grade", "floor", "day", "week", "month", "year", "person", "class", "step", "and", "or", "to", "in",
        "is", "was")
    private val NUMBER = Regex("(?<![\\p{L}\\d'’-])(?:and[ \\t]+)?number[ \\t]+(${COUNT.joinToString("|")}|\\d{1,2})(?![\\p{L}\\d'’-])(?:$PAUSE|\\s+)", RegexOption.IGNORE_CASE)
    private val OWNED = setOf("a", "an", "the", "my", "your", "our", "their", "his", "her", "its", "phone", "room", "flight", "what", "which")
    private val COUNTED = Regex(START + "(${COUNT.joinToString("|")})(?![\\p{L}\\d'’-])$PAUSE", RegexOption.IGNORE_CASE)
    private val DIGIT = Regex(START + "(\\d{1,2})[.):]\\s+")
    private val LAST = Regex(START + "(?:lastly|finally)(?![\\p{L}\\d'’-])\\s*[,:]\\s*", RegexOption.IGNORE_CASE)
    private val BULLET = Regex(
        START + "(?:next[ \\t]+)?bullet(?:[ \\t]+point)?(?![\\p{L}\\d'’-])(?:$PAUSE|\\s+)|(?m:^)[ \\t]*[*•-][ \\t]+",
        RegexOption.IGNORE_CASE,
    )
    /** A number from one to ten that starts a clause, with no pause after it, and the rest of its clause. */
    private val UNPAUSED = Regex("(?:($START)|[ \\t]+and[ \\t]+)(${COUNT.joinToString("|")}|10|[1-9])[ \\t]+(?=\\p{L})((?:(?![ \\t]+and[ \\t]+(?:${COUNT.joinToString("|")}|10|[1-9])[ \\t])[^,.;:?!\\n])*)", RegexOption.IGNORE_CASE)
    /** After a number: it is a time, an amount or part of a larger number, not an item's. */
    private val NOT_AN_ITEM = COUNT.toSet() + setOf("of", "or", "to", "and", "more", "less", "by", "at", "in", "is", "was", "for", "hundred",
        "thousand", "million", "billion", "dozen", "percent", "point", "half", "oclock", "o'clock", "am", "pm", "a", "p",
        "oh", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty",
        "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
    /** Plurals without an "s". */
    private val PLURALS = setOf("people", "men", "women", "children", "kids", "feet", "teeth", "mice", "geese", "fish", "sheep", "deer", "dice")
    private val WORD = Regex("[\\p{L}\\d'’]+")
    /** The end of an item that was taken back. */
    private val TAKEN_BACK = Regex("\\b(?:no,? wait|wait,? no|sorry|I mean|actually|scratch that|no)[,.!]?\\s*$", RegexOption.IGNORE_CASE)
    /** A line the model laid out as a list's item. */
    private val LINE = Regex("^[ \\t]*(?:[*•-]|\\d{1,2}[.)])[ \\t]")
    private const val SHORT_WORDS = 4
    private const val HEADING_WORDS = 6

    /** A counting word in the text: where it is, and its number (0 for "finally"). */
    private class Marker(val range: IntRange, val number: Int)

    private fun counted(text: String): List<Marker> {
        val found = mutableListOf<Marker>()
        for (m in ORDINAL.findAll(text)) {
            val paused = m.groupValues[2].any { it in ",:." }
            val next = WORD.find(text, m.range.last + 1)?.value?.lowercase()
            if (paused || next !in NOT_COUNTING) found += Marker(m.range, ORDINALS.indexOf(m.groupValues[1].lowercase()) + 1)
        }
        for (m in NUMBER.findAll(text)) {
            val before = WORD.findAll(text.substring(0, m.range.first)).lastOrNull()?.value?.lowercase()
            if (before !in OWNED) found += Marker(m.range, number(m.groupValues[1]))
        }
        COUNTED.findAll(text).mapTo(found) { Marker(it.range, number(it.groupValues[1])) }
        // A list read out has no item 30: that is a time or an amount.
        DIGIT.findAll(text).filter { number(it.groupValues[1]) in 1..COUNT.size }.mapTo(found) { Marker(it.range, number(it.groupValues[1])) }
        LAST.findAll(text).mapTo(found) { Marker(it.range, 0) }
        return found.sortedBy { it.range.first }
    }

    private fun number(said: String) = said.toIntOrNull() ?: (COUNT.indexOf(said.lowercase()) + 1)

    /** Whether the model lost a counting word or a bullet that [given] had, which would break the list. */
    fun lost(given: String, cleaned: String): Boolean {
        val before = counted(given).map { it.number }.toSet()
        return !counted(cleaned).map { it.number }.toSet().containsAll(before) || BULLET.findAll(cleaned).count() < BULLET.findAll(given).count()
    }

    fun format(text: String): String {
        val core = text.trim('\n', ' ')
        val laid = numbered(core) ?: bulleted(core) ?: return text
        return text.takeWhile { it == '\n' } + laid + text.takeLastWhile { it == '\n' }
    }

    /** An item: where it starts in the text, counting word included, and where its own words start. */
    private class Item(val at: Int, val body: Int)

    private fun numbered(text: String): String? {
        val items = mutableListOf<Item>()
        var end = 0
        for (marker in counted(text)) {
            if (marker.range.first < end) continue
            val next = marker.number == items.size + 1
            val last = marker.number == 0 && items.size >= 2
            // "Three, sunglasses. No wait, three, sunscreen.": the number said again after taking the item back.
            val again = marker.number == items.size && items.isNotEmpty() && TAKEN_BACK.containsMatchIn(text.substring(items.last().body, marker.range.first))
            if (!next && !last && !again) continue
            val item = Item(if (again) items.removeAt(items.lastIndex).at else marker.range.first, marker.range.last + 1)
            items += item
            end = item.body
            if (last) break
        }
        if (items.size < 2) return unpaused(text)
        return lay(text, items) { "${it + 1}. " }
    }

    /** "One milk, two eggs, three bread". */
    private fun unpaused(text: String): String? {
        val items = mutableListOf<Item>()
        var counting = false
        for (m in UNPAUSED.findAll(text)) {
            if (number(m.groupValues[2]) != items.size + 1 || (items.isEmpty() && m.groups[1] == null)) continue
            // Up to an "and": the next item may follow it.
            val words = WORD.findAll(m.groupValues[3]).map { it.value.lowercase() }.takeWhile { it != "and" }.toList()
            if (words.isEmpty() || words.first() in NOT_AN_ITEM) return null
            if (items.isNotEmpty() && words.none { it in PLURALS || it.endsWith("s") && !it.endsWith("ss") }) counting = true
            items += Item(m.range.first, m.groups[3]!!.range.first)
        }
        return if (items.size < 3 || !counting) null else lay(text, items) { "${it + 1}. " }
    }

    private fun bulleted(text: String): String? {
        val items = BULLET.findAll(text).map { Item(it.range.first, it.range.last + 1) }.toList()
        return if (items.size < 2) null else lay(text, items) { "• " }
    }

    /** The pieces of a dictation as one text: a piece that ends in a list's line is followed by a new line. */
    fun join(pieces: List<String>): String = pieces.reduceOrNull { all, piece ->
        all + (if (LINE.containsMatchIn(all.substringAfterLast('\n')) && '\n' in all) "\n" else " ") + piece
    }.orEmpty()

    private fun lay(text: String, markers: List<Item>, label: (Int) -> String): String? {
        val bodies = markers.indices.mapTo(mutableListOf()) { i ->
            text.substring(markers[i].body, markers.getOrNull(i + 1)?.at ?: text.length).trim()
        }
        if (bodies.any { !it.any(Char::isLetterOrDigit) }) return null
        // When every item before it is one sentence, so is the last, and the rest follows the list.
        var after = ""
        if (bodies.dropLast(1).all { CleanupPieces.sentences(it).size == 1 }) {
            val sentences = CleanupPieces.sentences(bodies.last())
            bodies[bodies.lastIndex] = sentences.first()
            after = sentences.drop(1).joinToString(" ")
        }
        var items = bodies.map { body ->
            body.replace(Regex("^and\\s+", RegexOption.IGNORE_CASE), "").replace(Regex("(?:[,;]|\\s+and)+$", RegexOption.IGNORE_CASE), "")
                .trim().replaceFirstChar { it.uppercase() }
        }
        // Short items need no full stops; sentences get one each.
        val short = items.all { WORD.findAll(it).count() <= SHORT_WORDS && CleanupPieces.sentences(it).size == 1 }
        items = items.map { item ->
            when {
                short -> if (item.endsWith(".") && !item.endsWith("..")) item.dropLast(1) else item
                item.last() in ".?!…:)\"'”’" -> item
                else -> "$item."
            }
        }
        var intro = text.substring(0, markers[0].at).trim()
        val heading = CleanupPieces.sentences(intro).lastOrNull().orEmpty()
        when {
            intro.endsWith(",") -> intro = intro.dropLast(1) + ":"
            intro.endsWith(".") && !intro.endsWith("..") && WORD.findAll(heading).count() <= HEADING_WORDS -> intro = intro.dropLast(1) + ":"
        }
        val lines = listOf(intro) + items.mapIndexed { i, item -> label(i) + item } + after
        return lines.filter { it.isNotEmpty() }.joinToString("\n")
    }
}
