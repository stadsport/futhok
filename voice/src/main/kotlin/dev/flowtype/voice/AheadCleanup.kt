package dev.flowtype.voice

import dev.flowtype.voice.client.CleanupFacts
import dev.flowtype.voice.client.VoiceProtocol.Cleanup as Outcome
import dev.flowtype.voice.client.VoiceProtocol.Refused
import java.util.concurrent.Future
import kotlin.concurrent.thread

/**
 * Cleans a dictation piece by piece while the user is still talking, so that after the stop only the
 * end is left (Phase 4, task 5). Every partial text is cut into pieces ([CleanupPieces]); one that is
 * followed by more speech is cleaned and remembered with its exact raw text. The final text is cut
 * the same way: its first pieces are looked up, and the rest is cleaned in one go. A piece that the
 * speech model rewrote, or that a correction joined, simply isn't found, so nothing stale is used.
 *
 * Only on the GPU: on the CPU it would slow the speech model down. Everything lives in this object
 * and goes with the session.
 */
internal class AheadCleanup(
    private val cleanup: Cleanup,
    private val model: Future<CleanupEngine>,
    /** What the model may know about a text, except the field it goes into. */
    private val hints: (String) -> CleanupHints,
    private val singleLine: Boolean,
    private val cancelled: () -> Boolean,
    /** Runs when the model is no longer used. */
    private val done: () -> Unit,
    private val now: () -> Long = System::nanoTime,
) {
    private class Final(val text: String, val whole: Boolean, val at: Long, val reply: (Cleanup.Result) -> Unit) {
        val pieces = if (whole) listOf(text) else CleanupPieces.of(text)
    }

    private val lock = Object()
    private var latest = ""
    @Volatile private var final: Final? = null
    @Volatile private var closed = false
    private val cleaned = HashMap<String, Cleanup.Result>()
    private val tried = HashSet<String>()

    init {
        thread(name = "voice-clean") {
            try {
                work()
            } finally {
                cleaned.clear()
                done()
            }
        }
    }

    /** The text so far, spelled as the final text will be. */
    fun partial(text: String) = synchronized(lock) {
        latest = text
        lock.notifyAll()
    }

    /** The speech is over: cleans what is left and gives [reply] the result. [whole]: in one piece. */
    fun finish(text: String, whole: Boolean = false, reply: (Cleanup.Result) -> Unit) = synchronized(lock) {
        if (final == null) final = Final(text, whole, now(), reply)
        lock.notifyAll()
    }

    /** Nothing more to clean, unless a final text came. */
    fun close() = synchronized(lock) {
        closed = true
        lock.notifyAll()
    }

    private fun work() {
        var prepared = false
        while (true) {
            var piece: String? = null
            synchronized(lock) {
                while (final == null && !closed && !cancelled()) {
                    if (ready()) {
                        if (!prepared) break
                        piece = next(latest)
                        if (piece != null) break
                    }
                    lock.wait(WAIT_MS)
                }
            }
            if (cancelled()) return
            final?.let { return end(it) }
            if (closed) return
            val text = piece
            if (text != null) {
                tried += text
                keep(text, clean(text, AHEAD_LIMIT_MS))
            }
            if (final == null) runCatching { cleanup.prepare(model.get()) }
            prepared = true
        }
    }

    private fun ready() = model.isDone && runCatching { model.get().runsOn == "gpu" }.getOrDefault(false)

    /** The first piece not cleaned yet that has enough after it to be over. */
    private fun next(text: String): String? {
        val pieces = CleanupPieces.of(text)
        val at = pieces.indexOfFirst { it !in tried }
        if (at < 0 || at >= pieces.lastIndex) return null
        return pieces[at].takeIf { pieces.drop(at + 1).sumOf(CleanupPieces::words) >= SETTLED_WORDS }
    }

    /** Gives up on a piece the final text doesn't have, or once the time after the stop is up. */
    private fun clean(text: String, limitMs: Long) = cleanup.run(text, model, hints(text), limitMs) {
        cancelled() || (closed && final == null) || final?.let { text !in it.pieces && it.text != text || left(it) <= 0 } == true
    }

    private fun keep(text: String, result: Cleanup.Result) {
        if (result.outcome in USABLE) cleaned[text] = result
    }

    private fun left(final: Final) = cleanup.limitMs - (now() - final.at) / 1_000_000

    private fun end(final: Final) {
        val ahead = final.pieces.takeWhile { it in cleaned }
        val results = ahead.mapTo(mutableListOf()) { cleaned.getValue(it) }
        val rest = final.pieces.drop(ahead.size).joinToString(" ")
        if (rest.isNotEmpty()) {
            results += cleanup.run(rest, model, hints(rest), left(final), cancelled)
        }
        if (cancelled()) return
        val joined = join(final.text, results, singleLine)
        final.reply(Cleanup.Result(joined.text, joined.outcome, facts = CleanupFacts(
            words = CleanupPieces.words(final.text),
            cold = false, // the service knows
            loadWaitMs = results.sumOf { it.loadWaitMs }.toInt(),
            tookMs = ((now() - final.at) / 1_000_000).toInt(),
            pieces = final.pieces.size,
            ahead = ahead.size,
            outcomes = results.map { it.outcome },
            refused = results.firstOrNull { it.refused != Refused.NOTHING }?.refused ?: Refused.NOTHING,
            gpu = ready(),
        )))
    }

    companion object {
        /** How much must follow a piece before it counts as over. */
        const val SETTLED_WORDS = 3
        private const val AHEAD_LIMIT_MS = 10_000L
        private const val WAIT_MS = 50L
        private val USABLE = setOf(Outcome.CLEANED, Outcome.UNCHANGED, Outcome.DRIFTED)

        /** The pieces' results as one, fitted to the field. Pieces that kept their raw text don't spoil the others. */
        fun join(raw: String, results: List<Cleanup.Result>, singleLine: Boolean): Cleanup.Result {
            val outcome = results.map { it.outcome }.let { all ->
                if (Outcome.CLEANED in all) Outcome.CLEANED else all.firstOrNull { it != Outcome.UNCHANGED } ?: Outcome.UNCHANGED
            }
            if (outcome != Outcome.CLEANED && outcome != Outcome.UNCHANGED) return Cleanup.Result(raw, outcome)
            // A list is laid out here, on the whole text: its items may have been cleaned in different pieces.
            val text = CleanupHints(singleLine = singleLine).fit(SpokenLists.format(SpokenLists.join(results.map { it.text })))
            return if (text == raw) Cleanup.Result(raw, Outcome.UNCHANGED) else Cleanup.Result(text, Outcome.CLEANED)
        }
    }
}

/** For the bench: a text cleaned as if it had been spoken, with every finished piece done before the stop. */
class PiecewiseCleanup(private val engine: CleanupEngine, private val prompt: CleanupPrompt) {
    /** [lastMs]: the time from the stop to the clean text. [allMs]: all the model's work. */
    /** [model]: the text had the guard refused nothing. [refused]: the rules it refused pieces by. */
    class Result(val text: String, val outcome: String, val pieces: Int, val lastMs: Long, val allMs: Long, val model: String = text, val refused: List<String> = emptyList())

    fun run(raw: String, vocabulary: Vocabulary, singleLine: Boolean, correction: Boolean, whole: Boolean): Result {
        val cleanup = Cleanup(prompt::text)
        val model = java.util.concurrent.CompletableFuture.completedFuture(engine)
        val pieces = if (whole || correction) listOf(raw) else CleanupPieces.of(raw)
        var lastMs = 0L
        var allMs = 0L
        val results = pieces.map { piece ->
            cleanup.prepare(engine)
            val start = System.nanoTime()
            cleanup.run(piece, model, CleanupHints(vocabulary.maybe(piece), correction = correction), CleanupEngine.LONGEST_MS)
                .also { lastMs = (System.nanoTime() - start) / 1_000_000; allMs += lastMs }
        }
        val joined = AheadCleanup.join(raw, results, singleLine)
        val wrote = CleanupHints(singleLine = singleLine).fit(SpokenLists.format(SpokenLists.join(results.map { it.wrote ?: it.text })))
        val refused = results.filter { it.wrote != null }.map { it.refused.name.lowercase() }
        return Result(joined.text, joined.outcome.name.lowercase(), pieces.size, lastMs, allMs, wrote, refused)
    }
}
