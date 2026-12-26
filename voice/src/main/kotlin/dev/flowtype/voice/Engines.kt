package dev.flowtype.voice

import android.content.Context
import java.io.File

/** Where a model runs. */
enum class Backend { CPU, GPU, NPU }

/** Settings the app leaves at their defaults; the benchmark varies them (docs/BENCHMARKS.md). */
data class EngineOptions(
    val threads: Int = 4,
    /** Keep prepared weights and GPU programs in the app's cache folder, for faster later loads. */
    val cache: Boolean = true,
    /** Full instead of half precision on the GPU (LiteRT only). */
    val fullPrecision: Boolean = false,
    /** Parakeet: time between the starts of its 5 s windows. */
    val strideMs: Long = 2500,
    /** Cleanup: room for the prompt, the text and the reply, in tokens. */
    val contextTokens: Int = 2048,
    val maxOutputTokens: Int = 512,
    /** Longest reply to a message without instructions: 1,000 Chinese characters need about 750 in English. */
    val maxTranslationTokens: Int = 1024,
    /** Cleanup: send the text inside <dictation> tags, as [CleanupPrompt] expects. */
    val wrapDictation: Boolean = true,
    /** Cleanup: read the instructions before the text comes, when asked to. */
    val readAhead: Boolean = true,
    /** Cleanup on the GPU: guess several tokens at a time with the model's own drafter, if it has one. */
    val speculative: Boolean = true,
)

data class Transcript(
    val text: String,
    /** Time to decode the first window: the wait for the first partial text. */
    val firstPartialMs: Long? = null,
    /** Time to decode the last window: the wait for the final text once speech ends. */
    val finalMs: Long? = null,
    /** Windows that heard nothing and were tried again a little earlier. */
    val retriedWindows: Int = 0,
    /** For the bench's `windows=dump`: each window's start (ms) and its tokens as (id, ms). */
    val windows: List<Pair<Long, List<Pair<Int, Long>>>> = emptyList(),
)

/** A loaded speech-to-text model. Use it from one thread at a time. */
interface SpeechEngine : AutoCloseable {
    /** What it runs on, as far as the runtime reports it. */
    val runsOn: String
    val notes: String

    /** [audio] is 16 kHz mono, from -1 to 1. */
    fun transcribe(audio: FloatArray): Transcript

    companion object {
        const val SAMPLE_RATE = 16_000
    }
}

data class Cleaned(
    val text: String,
    /** About one per streamed piece; LiteRT-LM gives no exact count here. */
    val outputTokens: Int,
    val firstTokenMs: Long?,
)

/** The end of a reply is probably missing. */
class CutOff : IllegalStateException("the reply was cut off")

/** A loaded model that cleans dictated text, and translates. Use it from one thread at a time. */
interface CleanupEngine : AutoCloseable {
    val runsOn: String
    val notes: String

    /** Cleans [raw], with nothing remembered from earlier texts. Throws if it takes over [timeoutMs] or once [stop] says so. */
    fun clean(prompt: String, raw: String, timeoutMs: Long = LONGEST_MS, stop: () -> Boolean = { false }): Cleaned

    /** Answers [message], sent as it is, following [prompt] (empty for none); otherwise as [clean]. Throws [CutOff] if the reply reached its longest length. */
    fun reply(prompt: String, message: String, timeoutMs: Long = LONGEST_MS, stop: () -> Boolean = { false }): Cleaned

    /** Reads [prompt] in the background, so the next text cleaned with it starts sooner. */
    fun prepare(prompt: String) = Unit

    companion object {
        /** For benchmarks: long enough for any text, short enough to notice a model that hangs. */
        const val LONGEST_MS = 120_000L
    }
}

/**
 * Loads models. [engine] is the name the model list uses (docs/MODELS.md); [files] are a model's
 * files by the names in that list, wherever they are stored. Loading takes from under a second to
 * about 12 s and throws if the model cannot run; what was loaded by then is freed.
 */
object VoiceEngines {
    fun speech(context: Context, engine: String, backend: Backend, files: Map<String, File>, options: EngineOptions = EngineOptions()): SpeechEngine =
        when (engine) {
            "parakeet" -> LiteRt.use(context, backend, options) { Parakeet(it, files, options) }
            "phonon" -> LiteRt.use(context, backend, options) { Phonon(it, files) }
            "fun-asr" -> FunAsr(context, backend, files.only(".litertlm"), options)
            else -> error("unknown speech engine")
        }

    fun cleanup(context: Context, engine: String, backend: Backend, files: Map<String, File>, options: EngineOptions = EngineOptions()): CleanupEngine =
        when (engine) {
            "litert-lm" -> LiteRtLm(context, backend, files.only(".litertlm"), options)
            else -> error("unknown cleanup engine")
        }

    /** :models deletes what is here for files that are no longer installed. */
    const val CACHE_FOLDER = "voice"

    internal fun cacheFolder(context: Context) = File(context.cacheDir, CACHE_FOLDER).apply { mkdirs() }
}

/** What a cleanup may know about where its text goes, besides the text itself. */
class CleanupHints(
    /** Words in the text that may be one of the user's own names and terms ([Vocabulary]). */
    val maybe: List<Vocabulary.Maybe> = emptyList(),
    /** The text goes into a search box or another field of one line. */
    val singleLine: Boolean = false,
    /** The user said the text ends with a correction of what comes before it ("Apply as edit"). */
    val correction: Boolean = false,
) {
    /** Fits clean text to its field. Done here, not by the model: it is a fixed rule. */
    fun fit(text: String): String {
        if (!singleLine) return text
        val line = text.trim().replace(Regex("\\s*\\n\\s*"), " ")
        return if (line.endsWith(".") && !line.endsWith("..")) line.dropLast(1) else line
    }

    /** Whether [cleaned] kept to what was said ([DriftGuard]); if not, the raw text is used instead. */
    fun keeps(raw: String, cleaned: String): Boolean = refused(raw, cleaned) == dev.flowtype.voice.client.VoiceProtocol.Refused.NOTHING

    /** The rule of the guard that [cleaned] broke, if any. */
    fun refused(raw: String, cleaned: String) = DriftGuard.check(raw, cleaned, maybe.map { it.term }, correction).refused

    companion object {
        val NONE = CleanupHints()
    }
}

/**
 * The fixed instructions for the cleanup model, scored in docs/BENCHMARKS.md. A line "[vocabulary]"
 * starts a part that is only sent when something in the text may be one of the user's terms, with
 * those places in place of {maybe}.
 */
class CleanupPrompt(text: String) {
    private val parts = text.split(Regex("(?m)^\\[vocabulary]\\n"), limit = 2)

    fun text(hints: CleanupHints = CleanupHints.NONE): String {
        val vocabulary = parts.getOrNull(1)?.takeIf { hints.maybe.isNotEmpty() }?.trim()
            ?.replace("{maybe}", hints.maybe.joinToString("\n") { "- \"${it.heard}\" may be ${it.term}" })
        return listOfNotNull(parts[0].trim(), vocabulary).joinToString("\n\n")
    }

    companion object {
        fun load(context: Context) = CleanupPrompt(context.assets.open("voice/cleanup_prompt.txt").use { it.readBytes().toString(Charsets.UTF_8) })
    }
}

/** The one file whose name ends in [suffix]. */
internal fun Map<String, File>.only(suffix: String): File =
    filterKeys { it.endsWith(suffix) }.values.singleOrNull() ?: error("need exactly one *$suffix")
