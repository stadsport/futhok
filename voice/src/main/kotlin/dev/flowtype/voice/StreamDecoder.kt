package dev.flowtype.voice


/** A speech model that hears audio in fixed, overlapping windows, so it can decode while audio arrives. */
internal interface WindowedSpeech {
    val windowMs: Long
    val strideMs: Long

    /** Decodes [window] (at most [windowMs] long), which starts [startMs] into the audio. Token times count from the audio's start. */
    fun decodeWindow(window: FloatArray, startMs: Long): List<WindowMerge.Token>

    /** The text of the windows starting at [starts]. */
    fun join(windows: List<List<WindowMerge.Token>>, starts: List<Long>): String
}

/** Audio the decoder reads: [size] samples, copied out a piece at a time. */
internal interface AudioSource {
    val size: Int
    fun copy(from: Int, into: FloatArray, count: Int)

    class Of(private val audio: FloatArray) : AudioSource {
        override val size get() = audio.size
        override fun copy(from: Int, into: FloatArray, count: Int) { audio.copyInto(into, 0, from, from + count) }
    }
}

/**
 * Decodes audio that keeps growing, in the windows whole-clip decoding would use, and remembers
 * each window's result with a fingerprint of the audio it heard. A later pass decodes again only
 * the windows whose audio changed, usually the last one or two, so the final pass gives exactly
 * the whole-clip text. Use it from one thread at a time.
 */
internal class StreamDecoder(private val engine: WindowedSpeech) {
    class Result(val text: String, val windowMs: List<Long>, val retried: Int, val windows: List<List<WindowMerge.Token>> = emptyList(), val starts: List<Long> = emptyList())

    private class Seen(val size: Int, val fingerprint: Long, val tokens: List<WindowMerge.Token>)

    private val seen = HashMap<Long, Seen>()
    private val buffer = FloatArray(samples(engine.windowMs))

    /** Model runs so far, for tests. */
    var decodes = 0
        private set

    /** Decodes [audio] as it is now. Returns null if [stop] says to give up, which it asks between windows. */
    fun pass(audio: AudioSource, stop: () -> Boolean = { false }): Result? {
        val size = audio.size
        val starts = WindowMerge.starts(size * 1000L / SpeechEngine.SAMPLE_RATE, engine.windowMs, engine.strideMs)
        val times = mutableListOf<Long>()
        var retried = 0
        val windows = ArrayList<List<WindowMerge.Token>>(starts.size)
        for (start in starts) {
            if (stop()) return null
            val began = System.nanoTime()
            var tokens = decodeAt(audio, size, start)
            // Some windows decode to nothing at all; starting a second earlier usually fixes it.
            if (tokens.isEmpty() && start > 0 && size - samples(start) > SpeechEngine.SAMPLE_RATE) {
                retried++
                tokens = decodeAt(audio, size, maxOf(0, start - RETRY_SHIFT_MS))
            }
            times += (System.nanoTime() - began) / 1_000_000
            windows += tokens
        }
        // Windows past the end, from a longer pass before, can't be used again.
        seen.keys.retainAll(starts.flatMap { listOf(it, maxOf(0, it - RETRY_SHIFT_MS)) }.toSet())
        return Result(engine.join(windows, starts), times, retried, windows, starts)
    }

    private fun decodeAt(audio: AudioSource, size: Int, startMs: Long): List<WindowMerge.Token> {
        val from = samples(startMs)
        val count = minOf(size - from, buffer.size)
        audio.copy(from, buffer, count)
        val window = buffer.copyOf(count)
        val fingerprint = fingerprint(window)
        seen[startMs]?.let { if (it.size == count && it.fingerprint == fingerprint) return it.tokens }
        decodes++
        val tokens = engine.decodeWindow(window, startMs)
        window.fill(0f)
        seen[startMs] = Seen(count, fingerprint, tokens)
        return tokens
    }

    companion object {
        const val RETRY_SHIFT_MS = 1000L

        fun samples(ms: Long) = (ms * SpeechEngine.SAMPLE_RATE / 1000).toInt()

        /** 64-bit FNV-1a over the samples' bits. */
        fun fingerprint(samples: FloatArray): Long {
            var h = -0x340d631b7bdddcdbL
            for (s in samples) {
                h = (h xor java.lang.Float.floatToRawIntBits(s).toLong()) * 0x100000001b3L
            }
            return h
        }
    }
}
