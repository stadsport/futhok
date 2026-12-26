package dev.flowtype.voice

/**
 * Joins the tokens of overlapping fixed-length windows. Each window owns the stretch of time
 * between the seams with its neighbours, normally the midpoints of their overlaps, and whole words
 * are assigned by the time their first token was heard, so a word is never split across windows.
 *
 * Three repairs, all seen with Parakeet TDT v3 on real audio:
 * - A window that returns nothing at all is ignored and its neighbours cover its time (some
 *   windows starting mid-word decode to all blanks). With a stride of half a window the
 *   neighbours meet, so no audio goes unheard.
 * - Words heard just before a seam in one window and just after it in the next are kept once:
 *   the later window goes on from the last word that both wrote.
 * - A window can skip a phrase it heard, most often after a short pause: it goes quiet for more
 *   than [GAP_MS] where its neighbour heard words. The seam then moves to the edge of that gap, so
 *   the neighbour's words fill it (Phase 3 task 7: phrases of up to 12 words went missing).
 *
 * Three more, from a phone number the owner dictated (Phase 11, 2026-12-25; of 13 ways to cut that
 * audio into windows, 9 gave a wrong number):
 * - The decoder can stick on one frame and write a word over and over ("five five five five five"
 *   in one 80 ms) until its limit moves it on. Such a run counts as the word said once.
 * - One window writes a number in digits ("415-555-0134", one long word) where its neighbour writes
 *   words ("four one five..."). A word that runs across the seam goes to one window whole, and the
 *   other gives none of that stretch. A long word is also not a silence: quiet means no pieces at
 *   all, not no new words.
 * - The same word either side of a seam is not always a repeat ("eight two two six"), and two
 *   windows' times for a word differ by up to a tenth of a second, as much as quick digits are
 *   apart. So the windows' words are lined up by their order ([align]), not by their times alone.
 */
internal object WindowMerge {
    data class Token(val id: Int, val timeMs: Long)

    /** A word of one window: its pieces, when it began, and when its last piece that is not only a mark began. */
    internal class Word(val ids: List<Int>, val start: Long, val end: Long, val last: Long)

    /** What one window heard. */
    internal class Heard(val start: Long, tokens: List<Token>, isWordStart: (Int) -> Boolean, isMark: (Int) -> Boolean = { false }) {
        /** Its words; pieces before the first word start finish the previous window's word and are [lead]. */
        val words: List<Word>
        val lead: List<Int>
        /** When each piece was heard. */
        val times: List<Long> = tokens.map { it.timeMs }
        val starts: List<Long>

        init {
            val first = tokens.indexOfFirst { isWordStart(it.id) }.let { if (it < 0) tokens.size else it }
            lead = tokens.take(first).map { it.id }
            val found = mutableListOf<Word>()
            var from = first
            for (i in first + 1..tokens.size) {
                if (i < tokens.size && !isWordStart(tokens[i].id)) continue
                val pieces = tokens.subList(from, i)
                found += Word(pieces.map { it.id }, pieces[0].timeMs, (pieces.lastOrNull { !isMark(it.id) } ?: pieces[0]).timeMs, pieces.last().timeMs)
                from = i
            }
            words = unstuck(found)
            starts = words.map { it.start }
        }
    }

    /** The same word in two windows is heard at most this far apart. */
    private const val REPEAT_MS = 500
    private const val GAP_MS = 1_000L
    /** How far past a window's last word before a gap its neighbour takes over. */
    private const val EDGE_MS = 250L
    /** Words the neighbour must have heard in the gap: one could be a stray. */
    private const val MIN_FILL = 2
    /** Pieces written at one moment before the decoder is taken to be stuck: it stops itself at ten. */
    private const val STUCK_PIECES = 6
    /** One frame of the decoder: how soon after being stuck it can write the word once more. */
    private const val FRAME_MS = 80L
    /** How far two windows' times for the same word differ, at most. */
    private const val JITTER_MS = 150L
    /** How long a piece lasts, roughly: the next word starts later than this after it. */
    private const val PIECE_MS = 100L
    /** A window's first words are less sure: how long after its start it is trusted with a word. */
    private const val SETTLE_MS = 300L

    /** Start times (ms) of windows of [windowMs] stepping by [strideMs] over [totalMs]. */
    fun starts(totalMs: Long, windowMs: Long, strideMs: Long): List<Long> {
        val out = mutableListOf(0L)
        while (out.last() + windowMs < totalMs) out += out.last() + strideMs
        return out
    }

    /** A word written again and again at one moment, and once more as the decoder gets going again, is one word. */
    internal fun unstuck(words: List<Word>): List<Word> {
        val out = mutableListOf<Word>()
        var i = 0
        while (i < words.size) {
            val w = words[i]
            var j = i + 1
            while (j < words.size && w.last == w.start && words[j].ids == w.ids && words[j].start == w.start && words[j].last == w.start) j++
            out += w
            if ((j - i) * w.ids.size >= STUCK_PIECES) {
                if (j < words.size && words[j].ids == w.ids && words[j].start - w.start <= FRAME_MS) j++
            } else {
                j = i + 1
            }
            i = j
        }
        return out
    }

    /**
     * Where window [a] hands over to the later window [b]: the middle of their overlap, unless one
     * of them went quiet there over speech the other heard, or a word runs across it.
     */
    internal fun seam(a: Heard, b: Heard, windowMs: Long): Long = whole(a, b, quiet(a, b, windowMs))

    private fun quiet(a: Heard, b: Heard, windowMs: Long): Long {
        val mid = (b.start + a.start + windowMs) / 2
        val aLast = a.times.lastOrNull { it < mid } ?: a.start
        val aNext = a.times.firstOrNull { it >= mid } ?: (a.start + windowMs)
        if (aNext - aLast > GAP_MS) {
            val edge = maxOf((a.starts.lastOrNull { it <= aLast } ?: a.start) + EDGE_MS, aLast + PIECE_MS)
            if (b.starts.count { it > edge && it < aNext } >= MIN_FILL) return edge
        }
        val bPrev = b.times.lastOrNull { it < mid } ?: b.start
        val bFirst = b.times.firstOrNull { it >= mid } ?: (b.start + windowMs)
        if (bFirst - bPrev > GAP_MS && a.starts.count { it > bPrev && it < bFirst - EDGE_MS } >= MIN_FILL) return bFirst - EDGE_MS
        return mid
    }

    /** Moves the seam [at] off a word that runs across it, so that one window gives all of that stretch. */
    private fun whole(a: Heard, b: Heard, at: Long): Long {
        // The later window takes it, from a little before it began: it wrote the word, or was listening well by then.
        b.words.firstOrNull { it.start < at && it.end >= at }?.let { return it.start - JITTER_MS }
        val inA = a.words.firstOrNull { it.start < at && it.end >= at } ?: return at
        if (inA.start - JITTER_MS >= b.start + SETTLE_MS) return inA.start - JITTER_MS
        // Otherwise the earlier window keeps its word, and the later one starts after it.
        return inA.end + PIECE_MS
    }

    fun merge(windows: List<List<Token>>, starts: List<Long>, windowMs: Long, isWordStart: (Int) -> Boolean, isMark: (Int) -> Boolean = { false }): List<Int> {
        val used = windows.indices.filter { windows[it].isNotEmpty() }.toMutableList()
        val heard = windows.indices.map { Heard(starts[it], windows[it], isWordStart, isMark) }
        var seams: List<Long>
        while (true) {
            seams = used.zipWithNext { a, b -> seam(heard[a], heard[b], windowMs) }
            // A window whose seams crossed owns no time: its neighbours cover it, as for an empty one.
            val squeezed = (1 until used.size - 1).firstOrNull { seams[it - 1] >= seams[it] } ?: break
            used.removeAt(squeezed)
        }
        if (used.isEmpty()) return emptyList()
        val out = heard[used[0]].lead.toMutableList() // a window's leading word pieces finish the previous window's word
        for ((n, w) in used.withIndex()) {
            val to = if (n == used.size - 1) Long.MAX_VALUE else seams[n]
            val mine = heard[w].words
            val fresh = if (n == 0) mine else {
                val before = heard[used[n - 1]].words
                val seam = seams[n - 1]
                val pairs = align(before, mine)
                // The last word the earlier window gives that this one heard too: this one goes on from there.
                val cut = pairs.lastOrNull { before[it.first].start < seam }
                if (cut == null) mine.filter { it.start >= seam } else {
                    // What the earlier window gives after that, this one wrote otherwise or not at all: not twice.
                    val given = before.drop(cut.first + 1).lastOrNull { it.start < seam }
                    val matched = pairs.map { it.second }.toSet()
                    mine.withIndex().drop(cut.second + 1)
                        .dropWhile { (j, word) -> given != null && j !in matched && word.start < given.end + PIECE_MS }
                        .map { it.value }
                }
            }
            out += fresh.filter { it.start < to }.flatMap { it.ids }
        }
        return out
    }

    /**
     * The words both windows wrote, in order: pairs of indices into [a] and [b], the most there can
     * be with each pair the same word heard within [REPEAT_MS] of each other, and of those the
     * pairs nearest in time. Times alone can't tell which "five" of "five five five" is which
     * (two windows' times differ by as much as quick words are apart); order and times together can.
     */
    internal fun align(a: List<Word>, b: List<Word>): List<Pair<Int, Int>> {
        // A pair counts for more than any sum of time differences, so the most pairs win first.
        fun pair(i: Int, j: Int): Long {
            val apart = kotlin.math.abs(a[i].start - b[j].start)
            return if (a[i].ids == b[j].ids && apart < REPEAT_MS) PAIR - apart else -1
        }
        val best = Array(a.size + 1) { LongArray(b.size + 1) }
        for (i in a.indices.reversed()) for (j in b.indices.reversed()) {
            val paired = pair(i, j).let { if (it < 0) -1 else it + best[i + 1][j + 1] }
            best[i][j] = maxOf(paired, best[i + 1][j], best[i][j + 1])
        }
        val pairs = mutableListOf<Pair<Int, Int>>()
        var i = 0
        var j = 0
        while (i < a.size && j < b.size) {
            val paired = pair(i, j)
            when {
                paired >= 0 && best[i][j] == paired + best[i + 1][j + 1] -> { pairs += i to j; i++; j++ }
                best[i][j] == best[i + 1][j] -> i++
                else -> j++
            }
        }
        return pairs
    }

    private const val PAIR = 1_000_000L
}
