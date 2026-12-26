package dev.flowtype.voice

import dev.flowtype.voice.client.VoiceProtocol
import dev.flowtype.voice.client.VoiceProtocol.Ended
import dev.flowtype.voice.client.VoiceProtocol.Problem
import dev.flowtype.voice.client.VoiceProtocol.State
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import kotlin.concurrent.thread
import kotlin.math.log10
import kotlin.math.sqrt

/** Where a session's sound comes from: the microphone, or a clip in tests and debug builds. */
internal interface AudioInput : AutoCloseable {
    /** Fills [into] with 16 kHz samples from -1 to 1. Returns how many, or -1 when there are no more. */
    fun read(into: FloatArray): Int

    /** Whether Android has taken the microphone away from this app for now. */
    val silenced: Boolean get() = false
}

/** No speech model is installed, or none passed its self-test. */
internal class NoModels : Exception()

/**
 * One dictation: listens until it is stopped, then transcribes the speech it heard, leaving out
 * long silences ([SpeechTracker]). The audio stays in this object's memory and is overwritten when
 * the session ends; it is never written anywhere. The speech model loads while the user speaks.
 */
internal class VoiceSession(
    private val input: AudioInput,
    private val events: Events,
    private val tracker: SpeechTracker,
    /** Called every [CHUNK] samples: a reason to end now, such as the phone locking, or null. */
    private val check: () -> Ended? = { null },
    private val maxSamples: Int = MAX_SECONDS * SpeechEngine.SAMPLE_RATE,
) {
    interface Events {
        fun state(state: State)
        fun level(level: Float)
        /** The text so far, replacing the one before. */
        fun partial(text: String) {}
        fun final(text: String, ended: Ended)
        fun error(problem: Problem)
    }

    @Volatile private var ending: Ended? = null
    @Volatile private var cancelled = false

    /** Stop listening and transcribe what was heard. */
    fun stop(why: Ended = Ended.STOPPED) {
        if (ending == null) ending = why
    }

    /** Stop listening and forget it all. Nothing more is reported. */
    fun cancel() {
        cancelled = true
    }

    private val lock = Object()
    /** The recording so far, guarded by [lock], as is [tracker]. Only ever added to until the session ends. */
    private var audio = FloatArray(SpeechEngine.SAMPLE_RATE * 10)
    private var size = 0
    @Volatile private var listening = true

    /** Runs the session on this thread. [speech] gives the model, loading it if needed; [done] gives it back. */
    fun run(speech: () -> SpeechEngine, done: () -> Unit = {}) {
        val loading = FutureTask(speech)
        thread(name = "voice-load") { loading.run() }
        var streaming: Streaming? = null
        try {
            events.state(State.LISTENING)
            val chunk = FloatArray(CHUNK)
            var silencedSince = -1
            while (!cancelled && ending == null) {
                // A model that cannot load ends the session at once, instead of after the user has spoken.
                if (loading.isDone && streaming == null) {
                    failure(loading)?.let { return events.error(it) }
                    streaming = Streaming(loading.get())
                }
                val count = try {
                    input.read(chunk)
                } catch (e: Exception) {
                    return events.error(Problem.MICROPHONE_FAILED)
                }
                if (count < 0) {
                    stop(Ended.END_OF_CLIP)
                    break
                }
                keep(chunk, count)
                events.level(level(chunk, count))
                silencedSince = if (!input.silenced) -1 else if (silencedSince < 0) size else silencedSince
                when {
                    size >= maxSamples -> stop(Ended.TOO_LONG)
                    silencedSince >= 0 && size - silencedSince >= SILENCED_SAMPLES -> stop(Ended.SILENCED)
                    tracker.quietSamples >= NO_SPEECH_SAMPLES -> stop(Ended.NO_SPEECH)
                    else -> check()?.let(::stop)
                }
            }
            if (ending == Ended.STOPPED) lastMoment(chunk)
            input.close()
            streaming?.finish()
            if (cancelled) return
            val kept = tracker.kept(size)
            // Nothing said: no text, and no chance for the model to make some up.
            if (kept.isEmpty()) return events.final("", ending ?: Ended.STOPPED)
            events.state(State.TRANSCRIBING)
            val engine = try {
                loading.get()
            } catch (e: ExecutionException) {
                return events.error(if (e.cause is NoModels) Problem.NO_MODELS else Problem.MODEL_FAILED)
            }
            val text = try {
                if (engine is WindowedSpeech) {
                    // Reuses every window the partial texts already decoded.
                    (streaming?.decoder ?: StreamDecoder(engine)).pass(SpeechTracker.Kept(audio, kept))!!.text.trim()
                } else {
                    val speech = tracker.speech(audio, size)
                    try { engine.transcribe(speech).text.trim() } finally { speech.fill(0f) }
                }
            } catch (e: Exception) {
                return events.error(Problem.MODEL_FAILED)
            }
            if (!cancelled) events.final(text, ending ?: Ended.STOPPED)
        } finally {
            listening = false
            synchronized(lock) { lock.notifyAll() }
            streaming?.finish()
            input.close()
            audio.fill(0f)
            // Gives the model back once it has loaded, even if no one needed it.
            thread(name = "voice-release") {
                try {
                    loading.get()
                    done()
                } catch (e: ExecutionException) {
                    // Nothing was loaded.
                }
            }
        }
    }

    private fun keep(chunk: FloatArray, count: Int) = synchronized(lock) {
        if (size + count > audio.size) audio = audio.copyOf(maxOf(audio.size * 2, size + count))
        chunk.copyInto(audio, size, 0, count)
        size += count
        tracker.add(chunk, count)
        lock.notifyAll()
    }

    /**
     * People let go of the key as they say the last word, and the microphone hands sound over a little
     * late, so the end of that word is still to come: up to [TAIL] more, less if it has gone quiet.
     */
    private fun lastMoment(chunk: FloatArray) {
        var left = minOf(TAIL, maxSamples - size)
        while (left > 0 && !cancelled && tracker.quietSamples < TAIL) {
            // Whatever goes wrong now, what was heard before counts.
            val count = try { input.read(chunk) } catch (e: Exception) { return }
            if (count <= 0) return
            keep(chunk, count)
            left -= count
        }
    }

    /**
     * Partial text while the user speaks: whenever [STEP] more speech has arrived and the last pass
     * is done, decodes what has been kept so far. Only for models that decode in windows.
     */
    private inner class Streaming(engine: SpeechEngine) {
        val decoder = (engine as? WindowedSpeech)?.let(::StreamDecoder)
        private val worker = decoder?.let { d -> thread(name = "voice-stream") { stream(d) } }

        private fun open() = listening && !cancelled && ending == null

        private fun stream(decoder: StreamDecoder) {
            var decoded = 0
            var last = ""
            while (true) {
                val source = synchronized(lock) {
                    var next: SpeechTracker.Kept? = null
                    while (open()) {
                        if (tracker.heardSpeech) {
                            val kept = SpeechTracker.Kept(audio, tracker.kept(size))
                            val grown = kept.size - decoded
                            // Sooner while no words have come yet; and once more when the audio
                            // after the last speech is complete, so a stop then needs no decoding.
                            val due = grown >= (if (last.isEmpty()) FIRST_STEP else STEP) ||
                                (grown > 0 && tracker.quietSamples >= SpeechTracker.PAD + SileroVad.FRAME)
                            if (due) { next = kept; break }
                        }
                        lock.wait(100)
                    }
                    next
                } ?: return
                decoded = source.size
                val result = try {
                    decoder.pass(source) { !open() }
                } catch (e: Exception) {
                    return // the final pass tries again and reports it
                } ?: return
                val text = result.text.trim()
                if (text.isNotEmpty() && text != last && open()) {
                    last = text
                    events.partial(text)
                }
            }
        }

        /** Waits for the pass in progress to give up, at its next window. */
        fun finish() {
            listening = false
            synchronized(lock) { lock.notifyAll() }
            worker?.join()
        }
    }

    private fun failure(loading: FutureTask<SpeechEngine>): Problem? = try {
        loading.get()
        null
    } catch (e: ExecutionException) {
        if (e.cause is NoModels) Problem.NO_MODELS else Problem.MODEL_FAILED
    }

    companion object {
        /** A tenth of a second. */
        const val CHUNK = SpeechEngine.SAMPLE_RATE / 10
        const val MAX_SECONDS = 10 * 60
        /** How much is still listened to after the user stops: 0.2 s. */
        const val TAIL = 2 * CHUNK
        /** Android may take the microphone for a moment, as for a notification sound. */
        const val SILENCED_SAMPLES = 2 * SpeechEngine.SAMPLE_RATE
        /** New speech needed before another partial pass. */
        const val STEP = SpeechEngine.SAMPLE_RATE / 2
        const val FIRST_STEP = SpeechEngine.SAMPLE_RATE / 5
        const val NO_SPEECH_SAMPLES = VoiceProtocol.NO_SPEECH_SECONDS * SpeechEngine.SAMPLE_RATE

        /** From 0 for silence (-60 dB or less) to 1 for full scale. */
        fun level(samples: FloatArray, count: Int): Float {
            if (count <= 0) return 0f
            var sum = 0.0
            for (i in 0 until count) sum += samples[i] * samples[i]
            val rms = sqrt(sum / count)
            if (rms <= 0) return 0f
            return ((20 * log10(rms) + 60) / 60).toFloat().coerceIn(0f, 1f)
        }
    }
}

/**
 * A model kept loaded between sessions, and freed after [idleMs] without one, so a quick second
 * dictation does not wait. [schedule] runs an action after a delay and returns a way to call it off.
 * [freed] runs after an idle model was freed.
 */
internal class Warm<T : AutoCloseable>(
    private val idleMs: Long,
    private val load: () -> T,
    private val schedule: (Long, () -> Unit) -> () -> Unit,
    private val freed: () -> Unit = {},
    /** While idle it looks every [checkMs] whether the phone is [short] of memory, and frees the model at once if so. */
    private val checkMs: Long = idleMs,
    private val short: () -> Boolean = { false },
) {
    private var value: T? = null
    private var users = 0
    private var unload: (() -> Unit)? = null

    /** The loaded value, loading it if needed. Give it back with [release]. */
    fun get(): T = synchronized(this) {
        unload?.invoke()
        unload = null
        users++
        try {
            value ?: load().also { value = it }
        } catch (e: Throwable) {
            users--
            throw e
        }
    }

    fun release() = synchronized(this) {
        if (--users > 0) return
        idle(idleMs)
    }

    private fun idle(leftMs: Long) {
        val step = minOf(leftMs, checkMs)
        unload = schedule(step) {
            val closed = synchronized(this) {
                when {
                    users != 0 || value == null -> false
                    leftMs <= step || short() -> { close(); true }
                    else -> { idle(leftMs - step); false }
                }
            }
            if (closed) freed()
        }
    }

    /** Frees it now. */
    fun close() = synchronized(this) {
        unload?.invoke()
        unload = null
        value?.close()
        value = null
    }

    /** Frees it now if nobody is using it, without calling [freed]. */
    fun closeIfUnused() = synchronized(this) { if (users == 0) close() }

    val loaded: Boolean get() = synchronized(this) { value != null }
}
