package dev.flowtype.voice

import dev.flowtype.voice.client.CleanupFacts
import dev.flowtype.voice.client.VoiceProtocol.Cleanup as Outcome
import dev.flowtype.voice.client.VoiceProtocol.Refused
import java.util.concurrent.ExecutionException
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * Cleans a dictation's raw text with the cleanup model (docs/phases/phase-4.md, task 1). Whatever
 * goes wrong, the answer is the raw text: no model, a model that fails, one that takes longer than
 * [limitMs] in all (waiting for it to load included), or clean text that strays too far from what
 * was said ([DriftGuard]).
 */
internal class Cleanup(private val prompt: (CleanupHints) -> String, val limitMs: Long = LIMIT_MS, private val now: () -> Long = System::nanoTime) {
    /** [refused], [loadWaitMs] and [facts] only say how it went ([CleanupFacts]). */
    class Result(
        val text: String,
        val outcome: Outcome,
        val refused: Refused = Refused.NOTHING,
        /** How long this waited for the model to load. */
        val loadWaitMs: Long = 0,
        val facts: CleanupFacts? = null,
        /** What the model wrote, when the guard refused it. For the bench only: it never leaves this process. */
        val wrote: String? = null,
    )

    /** Has the model read the usual instructions, so the next text need not wait for that. */
    fun prepare(engine: CleanupEngine) = engine.prepare(prompt(CleanupHints.NONE))

    /** [model] is loading or loaded; it is used from this thread only while this runs. [stop] gives up early. */
    fun run(raw: String, model: Future<CleanupEngine>, hints: CleanupHints = CleanupHints.NONE, limitMs: Long = this.limitMs, stop: () -> Boolean = { false }): Result {
        val started = now()
        fun left() = limitMs - (now() - started) / 1_000_000
        // "New line." and nothing else needs no model.
        onlyBreaks(raw)?.let { breaks -> hints.fit(breaks).let { if (it.isNotEmpty()) return Result(it, Outcome.CLEANED) } }
        val engine = try {
            model.get(maxOf(0, left()), TimeUnit.MILLISECONDS)
        } catch (e: TimeoutException) {
            return Result(raw, Outcome.TIMED_OUT, loadWaitMs = limitMs - left())
        } catch (e: ExecutionException) {
            return Result(raw, if (e.cause is NoModels) Outcome.NO_MODEL else Outcome.FAILED)
        }
        val waited = limitMs - left()
        // Digits read out one by one, punctuation said aloud and "all caps" are written by rule: the
        // model loses digits, and leaves the commands as words.
        val heard = SpokenMarks.hear(raw, hints.maybe.map { it.term })
        val marked = SpokenMarks.write(SpokenDigits.write(heard))
        val given = SpokenCaps.write(marked)
        val cleaned = try {
            if (left() <= 0) return Result(raw, Outcome.TIMED_OUT, loadWaitMs = waited)
            val wrote = engine.clean(prompt(hints), given.text, left(), stop).text.trim()
            // A list needs its counting words: if the model lost one, the list keeps the text as given.
            val kept = if (SpokenLists.lost(given.text, wrote)) given.text else wrote
            hints.fit(SpokenCaps.keep(given, SpokenMarks.keepBrackets(marked, withBreaks(given.text, plain(raw, kept)))))
        } catch (e: TimeoutException) {
            return Result(raw, Outcome.TIMED_OUT, loadWaitMs = waited)
        } catch (e: Exception) {
            return Result(raw, Outcome.FAILED, loadWaitMs = waited)
        }
        if (cleaned == raw) return Result(raw, Outcome.UNCHANGED, loadWaitMs = waited)
        val refused = hints.refused(heard, cleaned)
        return if (refused != Refused.NOTHING) Result(raw, Outcome.DRIFTED, refused, waited, wrote = cleaned) else Result(cleaned, Outcome.CLEANED, loadWaitMs = waited)
    }

    companion object {
        /**
         * Past this, the raw text stays. The keyboard lets the raw text go after 3 s, so the user is
         * not held up, and still takes a clean text that comes later (docs/phases/phase-11.md, decision 2).
         */
        const val LIMIT_MS = 10_000L

        private val BREAK = Regex("(?:^|[.?!,]\\s+)new\\s+(paragraph|line)[.,!]?\\s+(?=(\\S+(?:\\s+\\S+){0,2}))", RegexOption.IGNORE_CASE)
        private val NEXT_COMMAND = Regex("\\bnew\\s+(?:paragraph|line)\\b.*", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

        private const val BEFORE_COMMAND = "(?:^|(?<=[.?!,…:;\\n]))\\s*"
        /** "New line." standing as a sentence of its own in the clean text: the model left the command's words in. */
        private val LEFT_IN = Regex(BEFORE_COMMAND + "new[ \\t]+(paragraph|line)(?:[.,!]+\\s*|\\s*$)", RegexOption.IGNORE_CASE)
        private val ASKED_LAST = Regex(BEFORE_COMMAND + "new\\s+(paragraph|line)[.,!]*\\s*$", RegexOption.IGNORE_CASE)
        private val ASKED_FIRST = Regex("^\\s*new\\s+(paragraph|line)[.,!]+\\s+\\S", RegexOption.IGNORE_CASE)
        private val ONLY_BREAKS = Regex("(?:\\s*new\\s+(?:paragraph|line)[.,!]*)+\\s*", RegexOption.IGNORE_CASE)

        /** Without the model's own bold: nobody dictates asterisks. */
        internal fun plain(raw: String, cleaned: String) = if ("**" in raw) cleaned else cleaned.replace("**", "")

        private fun breakFor(command: String) = if (command.lowercase() == "line") "\n" else "\n\n"

        /** The breaks, if [raw] is "new line" or "new paragraph" and nothing else. */
        internal fun onlyBreaks(raw: String): String? {
            if (!ONLY_BREAKS.matches(raw)) return null
            return if (raw.contains("paragraph", ignoreCase = true)) "\n\n" else "\n"
        }

        /**
         * The breaks the user asked for, by fixed rules, whatever the model did with them (the owner's
         * dictations, 2026-12-25: "New line." stayed as words, once with its break and once without).
         * A command's words left as a sentence of their own become the break; a break the model left
         * out is put back before the words that followed it; and one asked for at the very start or
         * end of a dictation is kept, so the next dictation starts on its own line.
         */
        internal fun withBreaks(raw: String, cleaned: String): String {
            var text = LEFT_IN.replace(cleaned) { breakFor(it.groupValues[1]) }
                .replace(Regex("[ \\t]*\\n[ \\t]*"), "\n").replace(Regex("\\n{3,}"), "\n\n")
            // What follows a break starts a line.
            text = Regex("(?<=\\n)\\p{Ll}").replace(text) { it.value.uppercase() }
            text = putBack(raw, text)
            ASKED_LAST.find(raw)?.let { if (!text.endsWith("\n")) text = text.trimEnd() + breakFor(it.groupValues[1]) }
            ASKED_FIRST.find(raw)?.let { if (!text.startsWith("\n")) text = breakFor(it.groupValues[1]) + text.trimStart() }
            return text
        }

        private fun putBack(raw: String, cleaned: String): String {
            val asked = BREAK.findAll(raw).toList()
            // Not the ones at its ends: those are not between words.
            if (asked.isEmpty() || Regex("\\n+").findAll(cleaned.trim()).count() >= asked.size) return cleaned
            var text = cleaned
            for (command in asked) {
                val next = Regex("[\\p{L}\\d']+").findAll(command.groupValues[2].replace(NEXT_COMMAND, "")).map { Regex.escape(it.value) }.toList()
                if (next.isEmpty()) continue
                // Only where a sentence or a greeting ends.
                val at = Regex("(?<=[.?!,])[ \\t]+(?=" + next.joinToString("\\W+") + "\\b)", RegexOption.IGNORE_CASE).findAll(text).lastOrNull() ?: continue
                text = text.replaceRange(at.range, if (command.groupValues[1].lowercase() == "line") "\n" else "\n\n")
            }
            return text
        }
    }
}
