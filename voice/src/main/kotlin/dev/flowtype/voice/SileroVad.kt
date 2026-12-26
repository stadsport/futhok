package dev.flowtype.voice

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Silero VAD v5 (MIT), the official model's 16 kHz network run in plain Kotlin: a fixed spectrum,
 * four small convolutions, one LSTM cell. About a million multiply-adds per 32 ms frame, so it needs
 * no runtime. The weights come from the official release by tools/vad/vad.py (docs/VAD.md), which
 * also checks that this code gives the official model's answers.
 */
internal class SileroVad(private val w: Weights) {
    /** The weights, read once and shared by every session. */
    class Weights(bytes: ByteArray) {
        internal val basis: FloatArray
        internal val conv: List<Pair<FloatArray, FloatArray>>
        internal val wIh: FloatArray
        internal val wHh: FloatArray
        internal val bias: FloatArray
        internal val out: FloatArray
        internal val outBias: Float

        init {
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            require(bytes.size > 8 && String(bytes, 0, 5, Charsets.US_ASCII) == "FTVAD" && bytes[6].toInt() == 1) { "not a FlowType VAD file" }
            buffer.position(8)
            fun next(size: Int): FloatArray {
                require(buffer.int == size) { "unexpected tensor size" }
                return FloatArray(size).also { buffer.asFloatBuffer().get(it); buffer.position(buffer.position() + size * 4) }
            }
            basis = next(258 * 256)
            conv = SHAPES.map { (cout, cin) -> next(cout * cin * 3) to next(cout) }
            wIh = next(512 * 128)
            wHh = next(512 * 128)
            bias = next(512).also { ih -> next(512).forEachIndexed { i, v -> ih[i] += v } }
            out = next(128)
            outBias = next(1)[0]
            require(!buffer.hasRemaining()) { "trailing bytes" }
        }
    }

    private val input = FloatArray(CONTEXT + FRAME + CONTEXT)
    private val h = FloatArray(HIDDEN)
    private val c = FloatArray(HIDDEN)
    private val gates = FloatArray(4 * HIDDEN)
    private val spectrum = FloatArray(129 * 4)
    private val a = FloatArray(128 * 4)
    private val b = FloatArray(128 * 4)

    fun reset() {
        input.fill(0f)
        h.fill(0f)
        c.fill(0f)
    }

    /** The chance that [frame] (512 samples, 32 ms at 16 kHz, from -1 to 1) is speech. */
    fun probability(frame: FloatArray): Float {
        require(frame.size == FRAME)
        // The last 64 samples of the frame before, the frame, then 64 samples mirrored at the end.
        input.copyInto(input, 0, FRAME, FRAME + CONTEXT)
        frame.copyInto(input, CONTEXT)
        val end = CONTEXT + FRAME
        for (j in 0 until CONTEXT) input[end + j] = input[end - 2 - j]

        // Magnitude spectrum: 129 bins over 4 windows of 256 samples, 128 apart.
        for (t in 0 until 4) {
            val at = t * 128
            for (k in 0 until 129) {
                val re = dot(w.basis, k * 256, input, at, 256)
                val im = dot(w.basis, (k + 129) * 256, input, at, 256)
                spectrum[k * 4 + t] = sqrt(re * re + im * im)
            }
        }
        var length = 4
        var from = spectrum
        var to = a
        for ((layer, stride) in STRIDES.withIndex()) {
            val (cout, cin) = SHAPES[layer]
            length = conv(from, cin, length, w.conv[layer], cout, stride, to)
            from = to
            to = if (to === a) b else a
        }
        // The encoder ends with 128 values, one time step.
        val x = from
        for (g in 0 until 4 * HIDDEN) gates[g] = w.bias[g] + dot(w.wIh, g * HIDDEN, x, 0, HIDDEN) + dot(w.wHh, g * HIDDEN, h, 0, HIDDEN)
        var logit = w.outBias
        for (i in 0 until HIDDEN) {
            val cell = sigmoid(gates[HIDDEN + i]) * c[i] + sigmoid(gates[i]) * tanh(gates[2 * HIDDEN + i])
            c[i] = cell
            h[i] = sigmoid(gates[3 * HIDDEN + i]) * tanh(cell)
            logit += w.out[i] * max(h[i], 0f)
        }
        return sigmoid(logit)
    }

    /** A convolution with kernel 3 and padding 1, then ReLU. [input] is [cin][length]. Returns the new length. */
    private fun conv(input: FloatArray, cin: Int, length: Int, weights: Pair<FloatArray, FloatArray>, cout: Int, stride: Int, out: FloatArray): Int {
        val (kernel, bias) = weights
        val outLength = (length + 2 - 3) / stride + 1
        for (o in 0 until cout) for (t in 0 until outLength) {
            var sum = bias[o]
            val start = t * stride - 1
            for (i in 0 until cin) {
                val k = (o * cin + i) * 3
                val row = i * length
                for (j in 0 until 3) {
                    val at = start + j
                    if (at in 0 until length) sum += kernel[k + j] * input[row + at]
                }
            }
            out[o * outLength + t] = max(sum, 0f)
        }
        return outLength
    }

    private fun dot(a: FloatArray, aFrom: Int, b: FloatArray, bFrom: Int, n: Int): Float {
        var sum = 0f
        for (i in 0 until n) sum += a[aFrom + i] * b[bFrom + i]
        return sum
    }

    private fun sigmoid(x: Float) = 1f / (1f + exp(-x))

    companion object {
        const val FRAME = 512
        const val CONTEXT = 64
        private const val HIDDEN = 128
        /** (out, in) channels of the four convolutions. */
        private val SHAPES = listOf(128 to 129, 64 to 128, 64 to 64, 128 to 64)
        private val STRIDES = listOf(1, 2, 2, 1)
        const val ASSET = "voice/silero_vad_v5.bin"
    }
}

/**
 * Follows speech through a session, frame by frame: where it starts and stops, how long it has
 * been quiet, and which parts of the recording to transcribe. Thresholds follow Silero's own
 * defaults: speech starts at 0.5 and ends after [END_FRAMES] below 0.35.
 */
internal class SpeechTracker(private val vad: (FloatArray) -> Float) {
    private val frame = FloatArray(SileroVad.FRAME)
    private var filled = 0
    /** Samples seen. */
    var samples = 0
        private set
    private var inSpeech = false
    private var speechStart = 0
    private var quietFrames = 0
    private var lastSpeech = -1
    private val ranges = mutableListOf<IntRange>()

    /** Where the first speech began and the last ended, in samples, or -1 before any. */
    val firstSpeech: Int get() = ranges.firstOrNull()?.first ?: if (inSpeech) speechStart else -1
    val lastSpeechEnd: Int get() = lastSpeech

    /** Whether any speech has been heard yet. */
    val heardSpeech: Boolean get() = ranges.isNotEmpty() || (inSpeech && samples - speechStart >= MIN_SPEECH)

    /** Samples since the last speech, or since the start if there was none. */
    val quietSamples: Int get() = if (inSpeech) 0 else samples - (lastSpeech.takeIf { it >= 0 } ?: 0)

    fun add(audio: FloatArray, count: Int) {
        var at = 0
        while (at < count) {
            val n = minOf(count - at, frame.size - filled)
            audio.copyInto(frame, filled, at, at + n)
            filled += n
            at += n
            if (filled == frame.size) {
                filled = 0
                step(vad(frame))
            }
        }
    }

    private fun step(p: Float) {
        val end = samples + SileroVad.FRAME
        if (!inSpeech) {
            if (p >= THRESHOLD) {
                inSpeech = true
                speechStart = samples
                quietFrames = 0
            }
        } else if (p < THRESHOLD - 0.15f) {
            if (++quietFrames >= END_FRAMES) close(samples - (END_FRAMES - 1) * SileroVad.FRAME)
        } else {
            quietFrames = 0
        }
        if (inSpeech && quietFrames == 0) lastSpeech = end
        samples = end
    }

    private fun close(at: Int) {
        inSpeech = false
        if (at - speechStart >= MIN_SPEECH) ranges += speechStart until at
    }

    /**
     * The parts of [audio] to transcribe: speech with [PAD] on each side, joined, so long silences
     * shrink to at most twice the padding. Empty if no speech was heard.
     */
    fun speech(audio: FloatArray, size: Int): FloatArray {
        val kept = kept(size)
        val out = FloatArray(kept.sumOf { it.last - it.first + 1 })
        var at = 0
        for (r in kept) {
            audio.copyInto(out, at, r.first, r.last + 1)
            at += r.last - r.first + 1
        }
        return out
    }

    /** The stretches of the first [size] samples that [speech] keeps. */
    fun kept(size: Int): List<IntRange> {
        val all = ranges.toMutableList()
        if (inSpeech && samples - speechStart >= MIN_SPEECH) all += speechStart until size
        val kept = mutableListOf<IntRange>()
        for (r in all) {
            val padded = maxOf(0, r.first - PAD) until minOf(size, r.last + 1 + PAD)
            val last = kept.lastOrNull()
            if (last != null && padded.first <= last.last + 1) kept[kept.size - 1] = last.first..maxOf(last.last, padded.last)
            else kept += padded
        }
        return kept
    }

    /** [audio] with only the [kept] stretches, read in place. */
    class Kept(private val audio: FloatArray, private val kept: List<IntRange>) : AudioSource {
        override val size = kept.sumOf { it.last - it.first + 1 }

        override fun copy(from: Int, into: FloatArray, count: Int) {
            var skip = from
            var at = 0
            for (r in kept) {
                val length = r.last - r.first + 1
                if (skip >= length) { skip -= length; continue }
                val n = minOf(length - skip, count - at)
                audio.copyInto(into, at, r.first + skip, r.first + skip + n)
                at += n
                skip = 0
                if (at == count) return
            }
        }
    }

    companion object {
        const val THRESHOLD = 0.5f
        /** About 0.3 s below the lower threshold ends a stretch of speech. */
        const val END_FRAMES = 10
        /** Shorter bursts, like a click or a cough, are not speech. */
        const val MIN_SPEECH = SpeechEngine.SAMPLE_RATE * 15 / 100
        /** Kept on each side of speech, so word edges are not cut. */
        const val PAD = SpeechEngine.SAMPLE_RATE * 6 / 10
    }
}

/** For the bench (docs/BENCHMARKS.md): what a dictation session would transcribe of a recording. */
object SpeechTrim {
    class Model internal constructor(internal val weights: SileroVad.Weights)

    fun load(context: android.content.Context) = Model(SileroVad.Weights(context.assets.open(SileroVad.ASSET).use { it.readBytes() }))

    fun speech(model: Model, audio: FloatArray): FloatArray {
        val tracker = SpeechTracker(SileroVad(model.weights)::probability)
        tracker.add(audio, audio.size)
        return tracker.speech(audio, audio.size)
    }
}

/**
 * For the bench (docs/BENCHMARKS.md): plays a recording through a dictation session in real time,
 * as if spoken into the microphone, with [tailMs] of silence before the stop. Times count from when
 * the speech was played.
 */
object SessionReplay {
    class Result(
        val text: String,
        /** From the start of speech to the first partial text, or null if none came. */
        val firstPartialMs: Long?,
        /** From the end of speech to the final text. */
        val finalMs: Long,
        /** From the stop to the final text. */
        val afterStopMs: Long,
        val partials: Int,
        /** Speech sent to the model, in ms. */
        val keptMs: Long,
    )

    fun run(engine: SpeechEngine, vad: SpeechTrim.Model, audio: FloatArray, tailMs: Long): Result {
        val rate = SpeechEngine.SAMPLE_RATE
        val all = audio.copyOf(audio.size + (tailMs * rate / 1000).toInt())
        val started = System.nanoTime()
        fun now() = (System.nanoTime() - started) / 1_000_000
        var firstPartial: Long? = null
        var partials = 0
        var final: String? = null
        var finalAt = 0L
        var failed: String? = null
        val input = object : AudioInput {
            var at = 0
            override fun read(into: FloatArray): Int {
                if (at >= all.size) return -1
                val n = minOf(into.size, all.size - at)
                all.copyInto(into, 0, at, at + n)
                at += n
                val wait = at * 1000L / rate - now()
                if (wait > 0) Thread.sleep(wait)
                return n
            }
            override fun close() {}
        }
        val events = object : VoiceSession.Events {
            override fun state(state: dev.flowtype.voice.client.VoiceProtocol.State) {}
            override fun level(level: Float) {}
            override fun partial(text: String) {
                partials++
                if (firstPartial == null) firstPartial = now()
            }
            override fun final(text: String, ended: dev.flowtype.voice.client.VoiceProtocol.Ended) { final = text; finalAt = now() }
            override fun error(problem: dev.flowtype.voice.client.VoiceProtocol.Problem) { failed = problem.name }
        }
        val tracker = SpeechTracker(SileroVad(vad.weights)::probability)
        VoiceSession(input, events, tracker).run({ engine })
        check(failed == null) { "session failed: $failed" }
        val stopAt = all.size * 1000L / rate
        val speechStart = tracker.firstSpeech.takeIf { it >= 0 }?.let { it * 1000L / rate }
        val speechEnd = tracker.lastSpeechEnd.takeIf { it >= 0 }?.let { it * 1000L / rate } ?: stopAt
        return Result(
            text = final ?: "",
            firstPartialMs = firstPartial?.let { it - (speechStart ?: 0) },
            finalMs = finalAt - speechEnd,
            afterStopMs = finalAt - stopAt,
            partials = partials,
            keptMs = SpeechTracker.Kept(all, tracker.kept(all.size)).size * 1000L / rate,
        )
    }
}
