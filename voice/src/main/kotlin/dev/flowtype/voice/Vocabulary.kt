package dev.flowtype.voice

import android.content.Context
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * The user's own names and terms, matched to what the speech model wrote by how they sound
 * (docs/phases/phase-4.md, task 7). The model spells a name it doesn't know as whatever is closest:
 * "Pattel", "Cooper Needs". Two cases:
 *
 * - What it wrote is not an ordinary word and sounds the same: [fix] puts the term in its place.
 * - It is made of ordinary words, or sounds a little different: it may have been meant as written,
 *   so [maybe] passes it to the cleanup model as a question, which the sentence answers.
 *
 * [entries] are "Term" or "Term" TAB "sounds like, or like this". Never logged.
 */
class Vocabulary(entries: List<String>, private val common: Set<String>) {
    /** [heard] in the text may be [term]. */
    data class Maybe(val heard: String, val term: String)

    private class Term(val text: String, val ways: List<Way>) {
        /** Empty for one with digits, such as "4K": its letters alone are not the term. */
        val letters = if (text.any(Char::isDigit)) "" else letters(text)
        val words = WORD.findAll(text).map { letters(it.value) }.toList()
    }

    /** One way to say a term, as sounds. */
    private class Way(val sounds: String, val words: Int) {
        val consonants = consonants(sounds)
        val long = sounds.length >= LONG
        /** The furthest that is still of interest. */
        val limit = (if (long) MAYBE else MAYBE_SHORT) * sounds.length + 0.001f
    }

    private val terms = entries.mapNotNull { entry ->
        val parts = entry.split('\t', limit = 2)
        val text = parts[0].trim()
        if (text.isEmpty()) return@mapNotNull null
        val said = parts.getOrElse(1) { "" }.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        val known = IRREGULAR[letters(text)].orEmpty()
        val ways = (said + known).map { way(it) } +
            // "SQL" is said "sequel" inside a name.
            way(text.replace("SQL", "Sequel"))
        Term(text, if (text.any(Char::isDigit) && said.isEmpty()) emptyList() else ways.filter { it.sounds.length >= 3 })
    }

    private class Word(val start: Int, val end: Int, val letters: String, val sounds: String, val ordinary: Boolean, val joins: Boolean) {
        val consonants = consonants(sounds)
    }
    private class Hit(val from: Int, val to: Int, val term: Term, val distance: Float, val sure: Boolean)

    /** [text] with every surely misheard term as the user spells it. */
    fun fix(text: String): String {
        if (terms.isEmpty()) return text
        // Nothing matches across punctuation, and while the user speaks only the last phrase changes.
        val out = StringBuilder(text.length)
        var start = 0
        for (i in 0..text.length) {
            if (i < text.length && !endsPhrase(text, i)) continue
            val phrase = text.substring(start, i)
            out.append(phrases.getOrPut(phrase) { fixPhrase(phrase) })
            if (i < text.length) out.append(text[i])
            start = i + 1
        }
        return out.toString()
    }

    /** Punctuation, but not the full stop of "Dr. Win". */
    private fun endsPhrase(text: String, i: Int) =
        text[i] in ".!?,;:\n" && !(text[i] == '.' && TITLE_END.containsMatchIn(text.substring(maxOf(0, i - 5), i)))

    private val phrases = ConcurrentHashMap<String, String>()

    private fun fixPhrase(text: String): String {
        val words = split(text)
        val out = StringBuilder(text)
        for (hit in hits(text, words).filter { it.sure }.sortedByDescending { it.from }) {
            out.replace(words[hit.from].start, words[hit.to].end, hit.term.text)
        }
        return out.toString()
    }

    /** Places in [text], already [fix]ed, that may be a term. */
    fun maybe(text: String): List<Maybe> {
        if (terms.isEmpty()) return emptyList()
        val words = split(text)
        return hits(text, words).filter { !it.sure }.sortedBy { it.from }
            .map { Maybe(text.substring(words[it.from].start, words[it.to].end), it.term.text) }
            .distinct().take(MOST_MAYBES)
    }

    private fun split(text: String): List<Word> {
        var last = 0
        return WORD.findAll(text).map {
            // "Shivon's": the name without its ending.
            val core = it.value.replace(ENDING, "")
            val letters = letters(core)
            // Words with a full stop or a comma between them are not one name.
            val joins = !BREAK.containsMatchIn(text.substring(last, it.range.first))
            last = it.range.first + core.length
            Word(it.range.first, last, letters, sounds(core), letters in common, joins)
        }.toList()
    }

    private fun hits(text: String, words: List<Word>): List<Hit> {
        val found = mutableListOf<Hit>()
        val right = mutableListOf<IntRange>()
        val said = StringBuilder()
        val spelled = StringBuilder()
        for (term in terms) {
            val longest = maxOf(term.words.size, term.ways.maxOfOrNull { it.words } ?: 1) + MORE_WORDS
            val longestSounds = (term.ways.maxOfOrNull { it.sounds.length } ?: 0) * 1.6f + 1
            for (from in words.indices) {
                said.setLength(0)
                spelled.setLength(0)
                var consonants = 0
                var ordinary = true
                for (to in from until minOf(words.size, from + longest)) {
                    val word = words[to]
                    if (to > from && !word.joins) break
                    said.append(word.sounds)
                    spelled.append(word.letters)
                    consonants += word.consonants
                    ordinary = ordinary && word.ordinary
                    if (term.letters.isNotEmpty() && spelled.contentEquals(term.letters)) {
                        // "fold" may be meant as the word, "kubernetes" can't.
                        if (text.substring(words[from].start, word.end) == term.text) right += from..to
                        else found += Hit(from, to, term, 0f, sure = !ordinary)
                        break
                    }
                    if (said.length > longestSounds && spelled.length > term.letters.length) break
                    for (way in term.ways) {
                        // Each consonant too many or too few costs at least this much.
                        if (abs(consonants - way.consonants) * LEAST_CONSONANT > way.limit) continue
                        val apart = distance(said, way.sounds, way.limit)
                        if (apart > way.limit) continue
                        val distance = apart / way.sounds.length
                        val sure = (!ordinary || isName(text, words, from, to)) && distance <= if (way.long) SURE else SURE_SHORT
                        val maybe = !ordinary || distance <= if (way.long) ORDINARY else 0f
                        if (sure || maybe) found += Hit(from, to, term, distance, sure)
                    }
                }
            }
        }
        // The closest first, then the longest; none over another, or over a term that is right already.
        val taken = right.flatMap { it }.toMutableSet()
        return found.sortedWith(compareBy({ it.distance }, { it.from - it.to })).filter { hit ->
            val range = hit.from..hit.to
            range.none { it in taken }.also { if (it) taken += range }
        }
    }

    /**
     * Whether ordinary words are written as a name: with capitals in the middle of a sentence, or
     * after a title. "Dr. Win" is not about winning.
     */
    private fun isName(text: String, words: List<Word>, from: Int, to: Int): Boolean {
        if ((from..to).any { !text[words[it].start].isUpperCase() }) return false
        val before = text.substring(0, words[from].start)
        return TITLE.containsMatchIn(before) || Regex("[a-z0-9] $").containsMatchIn(before)
    }

    private fun way(said: String): Way {
        val words = WORD.findAll(said).map { it.value }.toList()
        return Way(words.joinToString("") { sounds(it) }, words.size)
    }

    companion object {
        /** The ordinary words of the English dictionary (tools/dict/common_words.py). */
        fun commonWords(context: Context): Set<String> =
            context.assets.open("voice/common_words.txt").bufferedReader().useLines { it.toHashSet() }

        // Tuned on 43,000 words of news and everyday sentences with 50 terms (docs/phases/phase-4.md).
        private const val LONG = 7
        private const val SURE = 0.15f
        private const val SURE_SHORT = 0.08f
        private const val MAYBE = 0.25f
        private const val MAYBE_SHORT = 0.13f
        private const val ORDINARY = 0.2f
        /** How many more words than the term has it can be heard as: "graph on a" for Grafana. */
        private const val MORE_WORDS = 3
        private const val MOST_MAYBES = 5

        private val WORD = Regex("[A-Za-zÀ-ɏ][A-Za-zÀ-ɏ'’]*")
        private val BREAK = Regex("[.!?,;:\\n]")
        private val TITLE_END = Regex("\\b(Dr|Mr|Mrs|Ms|Mx|Prof)$")
        private val TITLE = Regex("\\b(Dr|Mr|Mrs|Ms|Mx|Prof)\\.? $")
        private val ENDING = Regex("['’]s$")
        private const val LEAST_CONSONANT = 0.5f

        private fun consonants(sounds: String) = sounds.count { it !in VOWELS }

        internal fun letters(text: String) = plain(text).filter { it in 'a'..'z' }

        private fun plain(text: String) = java.text.Normalizer.normalize(text.lowercase(), java.text.Normalizer.Form.NFD)

        /** Names whose English sound can't be read off their spelling. */
        private val IRREGULAR = mapOf(
            "siobhan" to listOf("shivon", "shivawn"), "niamh" to listOf("neve", "neev"), "nguyen" to listOf("win"),
            "saoirse" to listOf("seersha", "sersha"), "aoife" to listOf("eefa"), "caoimhe" to listOf("keeva", "kweeva"),
            "sean" to listOf("shawn"), "sinead" to listOf("shinade"), "eoin" to listOf("owen"), "cian" to listOf("keen", "keean"),
            "ciara" to listOf("keera"), "roisin" to listOf("rosheen"), "oisin" to listOf("osheen"), "maeve" to listOf("mave"),
            "joaquin" to listOf("wakeen", "walkeen"), "jorge" to listOf("horhay"), "xavier" to listOf("zavier"),
            "xiomara" to listOf("siomara"), "jesus" to listOf("hesus"), "jose" to listOf("hosay"), "guillermo" to listOf("geeyermo"),
            "ng" to listOf("ing"), "xi" to listOf("shee"), "zhang" to listOf("jang"), "xu" to listOf("shoo"),
            "hermione" to listOf("hermyonee"), "yvonne" to listOf("eevon"), "yves" to listOf("eve"),
            "wojciech" to listOf("voychek"), "bjorn" to listOf("byorn"), "nginx" to listOf("engine x"),
        )

        /**
         * How an English reader would say [word], roughly: one letter per sound, capitals for vowels
         * and for sh (S), ch (C) and th (T). The same rules read the term and what was heard, so
         * they only have to be consistent.
         */
        internal fun sounds(word: String): String {
            val w = letters(word)
            val out = StringBuilder()
            var i = 0
            fun at(s: String) = w.startsWith(s, i)
            while (i < w.length) {
                val c = w[i]
                if (i == 0 && SILENT_START.any { at(it) }) { i++; continue }
                if (c in "aeiou" || (c == 'y' && i > 0)) {
                    var end = i
                    while (end < w.length && w[end] in "aeiouy") end++
                    if (end < w.length && w[end] == 'w') end++
                    val group = w.substring(i, end)
                    // The e that isn't said: "graphite".
                    if (group == "e" && end == w.length && out.any { it in VOWELS }) break
                    out.append(LONG_VOWELS[group] ?: if (group.length > 1 && group.take(2) in TWO_VOWELS) {
                        (if (group[0] in "ie") "I" else "U") + group[1].uppercase()
                    } else group[0].uppercase())
                    i = end
                    continue
                }
                val pair = PAIRS.firstOrNull { at(it.first) }
                if (pair != null) {
                    out.append(if (pair.first == "gh" && i > 0) "" else pair.second)
                    i += pair.first.length
                    continue
                }
                when {
                    c == 'c' -> out.append(if (i + 1 < w.length && w[i + 1] in "eiy") 's' else 'k')
                    c == 'x' -> out.append("ks")
                    c == 'q' -> out.append('k')
                    c == 'h' && i + 1 < w.length && w[i + 1] !in "aeiouy" -> Unit
                    else -> out.append(c)
                }
                i++
                while (i < w.length && w[i] == c) i++
            }
            return out.toString().replace(Regex("(.)\\1+"), "$1")
        }

        private const val VOWELS = "AEIOU"
        private val SILENT_START = listOf("kn", "gn", "pn", "ps", "wr")
        private val TWO_VOWELS = setOf("ia", "io", "iu", "eo", "ua", "ue", "ui")
        private val LONG_VOWELS = mapOf("oo" to "U", "ou" to "U", "ew" to "U", "ee" to "I", "ea" to "I", "ie" to "I", "ei" to "I",
            "ey" to "I", "ay" to "E", "ai" to "E", "y" to "I", "oa" to "O", "ow" to "O", "aw" to "O", "au" to "O")
        private val PAIRS = listOf("tch" to "C", "sch" to "sk", "tion" to "SAn", "ch" to "C", "sh" to "S", "ph" to "f",
            "th" to "T", "ck" to "k", "gh" to "g", "qu" to "kw", "wh" to "w", "dg" to "j")
        /** Sounds the speech model mixes up easily. */
        private val CLOSE = listOf("pb", "td", "kg", "sz", "fv", "jC", "Ss", "Cs", "SC", "Tt", "Td", "Tf", "vw", "Sj", "zS", "lr")
        private val NEAR = listOf("mn", "gj")

        private fun swap(a: Char, b: Char): Float = when {
            a == b -> 0f
            a in VOWELS && b in VOWELS -> 0.3f
            a in VOWELS || b in VOWELS -> 1.2f
            CLOSE.any { a in it && b in it } -> 0.35f
            NEAR.any { a in it && b in it } -> 0.6f
            else -> 1f
        }

        private fun drop(a: Char) = if (a in VOWELS) 0.4f else if (a in "hyw") 0.5f else 1f

        /** How far apart two strings of [sounds] are; anything over [limit] once it is past that. */
        internal fun distance(a: CharSequence, b: CharSequence, limit: Float = Float.MAX_VALUE): Float {
            var row = FloatArray(b.length + 1)
            var next = FloatArray(b.length + 1)
            for (j in b.indices) row[j + 1] = row[j] + drop(b[j])
            for (i in a.indices) {
                val x = a[i]
                val dropX = drop(x)
                next[0] = row[0] + dropX
                var least = next[0]
                for (j in b.indices) {
                    val best = minOf(row[j] + swap(x, b[j]), row[j + 1] + dropX, next[j] + drop(b[j]))
                    next[j + 1] = best
                    if (best < least) least = best
                }
                if (least > limit) return least
                val done = row
                row = next
                next = done
            }
            return row[b.length]
        }
    }
}
