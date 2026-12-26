package dev.flowtype.voice

import android.Manifest
import android.app.KeyguardManager
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.PowerManager
import android.os.RemoteException
import android.os.SystemClock
import dev.flowtype.models.InstalledModel
import dev.flowtype.models.VoiceModels
import dev.flowtype.voice.client.CleanupFacts
import dev.flowtype.voice.client.VoiceProtocol
import dev.flowtype.voice.client.VoiceProtocol.Ended
import dev.flowtype.voice.client.VoiceProtocol.Problem
import dev.flowtype.voice.client.VoiceProtocol.State
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/**
 * Dictation in the ":voice" process (docs/phases/phase-3.md): the keyboard binds to it and sends
 * [VoiceProtocol] messages. It owns the microphone, so audio never leaves this process.
 *
 * A session also starts the service, so the models stay loaded for [IDLE_MS] after the keyboard
 * closes and disconnects. When both are freed the service stops itself: with nothing connected,
 * Android may then compact or end the process whenever it needs the memory (Phase 3, task 6).
 *
 * A session that asks for cleanup ([VoiceProtocol.KEY_CLEANUP]) loads the cleanup model while the
 * user speaks, sends the raw text, then the clean text ([Cleanup], Phase 4). The same model translates
 * for the keyboard's translator ([Translator], Phase 8); a dictation stops that.
 *
 * A language with a speech model of its own ([VoiceProtocol.OWN_SPEECH_MODEL]) uses that one instead, and
 * only one speech model stays loaded.
 */
internal class VoiceSessionService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val messenger = Messenger(Handler(Looper.getMainLooper(), ::receive))
    private var current: Running? = null

    private class Running(val number: Int, val session: VoiceSession, val cancelled: AtomicBoolean)

    override fun onCreate() {
        super.onCreate()
        VoiceProcess.require()
    }

    override fun onBind(intent: Intent): IBinder = messenger.binder

    /** Started only to keep the model warm; nothing to redo if Android ends the process. */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_NOT_STICKY

    /** Also when the keyboard's process dies: the microphone never outlives its user. */
    override fun onUnbind(intent: Intent): Boolean {
        cancel()
        return false
    }

    override fun onDestroy() {
        cancel()
        speech.values.forEach { it.close() }
        cleanWarm.close()
        super.onDestroy()
    }

    private fun receive(message: Message): Boolean {
        val to = message.replyTo ?: return true
        val number = message.arg1
        when (message.what) {
            VoiceProtocol.START -> start(number, to, message.data)
            VoiceProtocol.WARM -> warmUp(message.data?.getBoolean(VoiceProtocol.KEY_CLEANUP) == true, ownLanguage(message.data))
            VoiceProtocol.CLEAN -> clean(number, to, message.data)
            VoiceProtocol.TRANSLATE -> askTranslation(number, to, message.data)
            VoiceProtocol.STOP_TRANSLATING -> { afterDictation = null; translations.cancel() }
            VoiceProtocol.WARM_TRANSLATOR -> warmUp(cleanWarm, onNoModel = { send(to, Message.obtain(null, VoiceProtocol.NO_TRANSLATOR)) })
            VoiceProtocol.STOP -> current?.takeIf { it.number == number }?.session?.stop()
            VoiceProtocol.CANCEL -> if (current?.number == number) cancel()
        }
        return true
    }

    /** Loads the models as a finger goes down on the mic key; unused, they are freed as after a session. */
    private fun warmUp(cleanUp: Boolean, language: String?) {
        warmUp(speech.getValue(language)) { freeOtherSpeech(language) }
        if (cleanUp) warmUp(cleanWarm)
    }

    private fun warmUp(model: Warm<*>, onNoModel: () -> Unit = {}, first: () -> Unit = {}) {
        thread(name = "voice-warm") {
            first()
            // If it fails, what follows says so.
            runCatching { model.get() }
                .onSuccess { main.post { model.release() } }
                .onFailure { if (it is NoModels) onNoModel() }
        }
    }

    private class ToTranslate(val number: Int, val to: Messenger, val text: String, val from: String, val into: String)

    private val translator = Translator()
    private val translations = LatestOnly<ToTranslate>({ thread(name = "voice-translate", block = it) }, ::translate)

    /** Came while a dictation was still finishing. */
    private var afterDictation: ToTranslate? = null

    /** Translates a text the keyboard sends, once no dictation is running: that goes first. */
    private fun askTranslation(number: Int, to: Messenger, data: Bundle?) {
        val text = data?.getString(VoiceProtocol.KEY_TEXT) ?: return
        val asked = ToTranslate(number, to, text, data.getString(VoiceProtocol.KEY_FROM).orEmpty(), data.getString(VoiceProtocol.KEY_TO).orEmpty())
        if (current != null) afterDictation = asked else translations.submit(asked)
    }

    private fun translate(asked: ToTranslate, stop: () -> Boolean) {
        var loaded = false
        val result = translator.run(asked.text, asked.from, asked.into, {
            cleanWarm.get().engine.also {
                loaded = true
                main.post(::keepWarm)
            }
        }, stop)
        if (loaded) main.post { cleanWarm.release() }
        if (result != null) translated(asked.to, asked.number, result)
    }

    private fun translated(to: Messenger, number: Int, result: Translator.Result) {
        send(to, Message.obtain(null, VoiceProtocol.TRANSLATED, number, result.outcome.ordinal).apply {
            data = Bundle().apply { putString(VoiceProtocol.KEY_TEXT, result.text) }
        })
    }

    private fun send(to: Messenger, message: Message) {
        try {
            to.send(message)
        } catch (e: RemoteException) {
            // The keyboard went away.
        }
    }

    /** Started as well as bound, the service outlives the keyboard's connection until its models are freed. */
    private fun keepWarm() {
        try {
            startService(Intent(this, VoiceSessionService::class.java))
        } catch (e: IllegalStateException) {
            // Android refused a start from the background: the model is then freed when the
            // keyboard disconnects, which is all the start was for.
        }
    }

    private fun cancel() {
        afterDictation = null
        translations.cancel()
        current?.let {
            it.cancelled.set(true)
            it.session.cancel()
        }
        current = null
    }

    private fun vocabulary(data: Bundle?) = data?.getStringArrayList(VoiceProtocol.KEY_VOCABULARY).orEmpty()
        .let { Vocabulary(it, if (it.isEmpty()) emptySet() else commonWords) }

    /** Cleans text the keyboard sends: a dictation with the correction that followed it. */
    private fun clean(number: Int, to: Messenger, data: Bundle?) {
        cancel()
        val text = data?.getString(VoiceProtocol.KEY_TEXT) ?: return
        val vocabulary = vocabulary(data)
        val cleaning = Cleaning(Reply(to, number, vocabulary), vocabulary, data.getBoolean(VoiceProtocol.KEY_SINGLE_LINE), correction = true) { false }
        cleaning.cleanOnly(text)
    }

    private fun start(number: Int, to: Messenger, data: Bundle?) {
        cancel()
        val language = ownLanguage(data)
        // The user's own terms are matched by how English spells sounds.
        val vocabulary = if (language == null) vocabulary(data) else Vocabulary(emptyList(), emptySet())
        val reply = Reply(to, number, vocabulary)
        val clip = DebugClips.input(this, data?.getString(VoiceProtocol.KEY_DEBUG_CLIP))
        if (clip == null && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            return reply.error(Problem.NO_PERMISSION)
        }
        reply.state(State.LOADING)
        val input = try {
            clip ?: Microphone()
        } catch (e: Exception) {
            return reply.error(Problem.MICROPHONE_FAILED)
        }
        var lastCheck = 0L
        val cancelled = AtomicBoolean(false)
        val cleaning = if (data?.getBoolean(VoiceProtocol.KEY_CLEANUP) == true) Cleaning(reply, vocabulary, data.getBoolean(VoiceProtocol.KEY_SINGLE_LINE), cancelled = cancelled::get) else null
        val session = VoiceSession(input, cleaning ?: reply, SpeechTracker(SileroVad(vadWeights)::probability), check = {
            val now = SystemClock.elapsedRealtime()
            // Android doesn't always tell the keyboard it was hidden, as when folding locks the phone.
            if (now - lastCheck < LOCK_CHECK_MS) null
            else { lastCheck = now; if (lockedOrAsleep()) Ended.LOCKED else null }
        }, maxSamples = (if (language == null) VoiceSession.MAX_SECONDS else OWN_MODEL_SECONDS) * RATE)
        val running = Running(number, session, cancelled)
        current = running
        keepWarm()
        thread(name = "voice-session") {
            val model = speech.getValue(language)
            session.run({ freeOtherSpeech(language); model.get().engine }, model::release)
            cleaning?.finish()
            main.post {
                if (current === running) {
                    current = null
                    afterDictation?.let(translations::submit)
                    afterDictation = null
                }
            }
        }
    }

    /** The language of a session, if it has a speech model of its own. */
    private fun ownLanguage(data: Bundle?): String? = data?.getString(VoiceProtocol.KEY_LANGUAGE)?.takeIf { it in VoiceProtocol.OWN_SPEECH_MODEL }

    /** Two speech models and the cleanup model at once would take too much memory. Not for the main thread: it may wait for a load. */
    private fun freeOtherSpeech(language: String?) = speech.forEach { (other, model) -> if (other != language) model.closeIfUnused() }

    private fun lockedOrAsleep() =
        getSystemService(KeyguardManager::class.java).isKeyguardLocked || !getSystemService(PowerManager::class.java).isInteractive

    /** The installed speech model that works here, with its files held open while it is loaded. */
    private class LoadedSpeech(val engine: SpeechEngine, val lease: VoiceModels.Lease) : AutoCloseable {
        override fun close() {
            engine.close()
            lease.close()
        }
    }

    /** Read once per process, and only for someone with a vocabulary. */
    private val commonWords by lazy { Vocabulary.commonWords(this) }

    /** Read once per process; each session gets its own state. */
    private val vadWeights by lazy { SileroVad.Weights(assets.open(SileroVad.ASSET).use { it.readBytes() }) }

    /** By language; the bundle's own model is under null. */
    private val speech: Map<String?, Warm<LoadedSpeech>> =
        (listOf(null) + VoiceProtocol.OWN_SPEECH_MODEL).associateWith { speechWarm(if (it == null) "speech" else InstalledModel.speechFor(it)) }

    private fun speechWarm(role: String): Warm<LoadedSpeech> = Warm(IDLE_MS, load = {
        val lease = VoiceModels.open(this) ?: throw NoModels()
        try {
            val working = lease.working(role) ?: throw NoModels()
            val backend = Backend.valueOf(working.backend.uppercase())
            LoadedSpeech(VoiceEngines.speech(this, working.model.engine, backend, working.model.files), lease)
        } catch (e: Throwable) {
            lease.close()
            throw e
        }
    }, schedule = { delay, action ->
        val task = Runnable(action)
        main.postDelayed(task, delay)
        ({ main.removeCallbacks(task) })
    }, freed = ::freed, checkMs = MEMORY_CHECK_MS, short = ::shortOfMemory)

    /** The installed cleanup model that works here, with its files held open while it is loaded. */
    private class LoadedCleanup(val engine: CleanupEngine, val lease: VoiceModels.Lease) : AutoCloseable {
        override fun close() {
            engine.close()
            lease.close()
        }
    }

    private val cleanWarm: Warm<LoadedCleanup> = Warm(IDLE_MS, load = {
        val lease = VoiceModels.open(this) ?: throw NoModels()
        try {
            val working = lease.working("cleanup") ?: throw NoModels()
            val backend = Backend.valueOf(working.backend.uppercase())
            LoadedCleanup(VoiceEngines.cleanup(this, working.model.engine, backend, working.model.files), lease)
        } catch (e: Throwable) {
            lease.close()
            throw e
        }
    }, schedule = { delay, action ->
        val task = Runnable(action)
        main.postDelayed(task, delay)
        ({ main.removeCallbacks(task) })
    }, freed = ::freed, checkMs = MEMORY_CHECK_MS, short = ::shortOfMemory)

    /** Once neither model is loaded, the service has nothing to keep warm. */
    private fun freed() {
        if (cleanWarm.loaded || speech.values.any { it.loaded }) return
        // The models' buffers are garbage now; hand the Java heap back before going idle.
        System.gc()
        stopSelf()
    }

    /** Asked by a loaded model nobody is using: the phone needs the memory more than a quick next dictation does. */
    private fun shortOfMemory(): Boolean {
        val info = android.app.ActivityManager.MemoryInfo()
        getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(info)
        return shortOfMemory(info.availMem, info.threshold, info.lowMemory)
    }

    private val cleanup by lazy { Cleanup(CleanupPrompt.load(this)::text) }

    /**
     * A session's cleanup: loads the model as the session starts, cleans finished sentences while the
     * user speaks ([AheadCleanup]), then passes the raw text on and cleans what is left. [cancelled]
     * says the keyboard no longer wants it.
     */
    private inner class Cleaning(private val reply: Reply, private val vocabulary: Vocabulary, singleLine: Boolean, private val correction: Boolean = false, cancelled: () -> Boolean) : VoiceSession.Events by reply {
        /** For the keyboard's record: whether this dictation had to load the model. */
        private val cold = !cleanWarm.loaded
        private val loading = FutureTask { cleanWarm.get().engine }

        init {
            thread(name = "voice-clean-load") { loading.run() }
        }

        private val ahead = AheadCleanup(cleanup, loading, { CleanupHints(vocabulary.maybe(it), correction = correction) }, singleLine, cancelled, ::release)

        override fun partial(text: String) {
            reply.partial(text)
            ahead.partial(vocabulary.fix(text))
        }

        override fun final(text: String, ended: Ended) {
            if (text.isBlank()) return reply.final(text, ended)
            reply.final(text, ended, cleaning = true)
            ahead.finish(vocabulary.fix(text)) { reply.cleaned(it.text, it.outcome, it.facts?.copy(cold = cold)) }
        }

        fun cleanOnly(text: String) = ahead.finish(vocabulary.fix(text), whole = true) { reply.cleaned(it.text, it.outcome) }

        /** The session is over: gives the model back, once a final text is cleaned. */
        fun finish() = ahead.close()

        /** Waits for the load, which a slow cleanup may have given up on, then gives the model back. */
        private fun release() {
            try {
                loading.get()
                main.post { cleanWarm.release() }
            } catch (e: ExecutionException) {
                // Nothing was loaded.
            }
        }
    }

    /**
     * Sends a session's events to the keyboard, numbered so it can drop stale ones. The user's own
     * names and terms are spelled right on the way.
     */
    private class Reply(private val to: Messenger, private val number: Int, private val vocabulary: Vocabulary) : VoiceSession.Events {
        override fun state(state: State) = send(VoiceProtocol.STATE, state.ordinal)
        override fun partial(text: String) = send(VoiceProtocol.PARTIAL, 0, Bundle().apply { putString(VoiceProtocol.KEY_TEXT, vocabulary.fix(text)) })
        override fun level(level: Float) = send(VoiceProtocol.LEVEL, 0, Bundle().apply { putFloat(VoiceProtocol.KEY_LEVEL, level) })
        override fun final(text: String, ended: Ended) = final(text, ended, cleaning = false)
        fun final(text: String, ended: Ended, cleaning: Boolean) = send(VoiceProtocol.FINAL, ended.ordinal, Bundle().apply {
            putString(VoiceProtocol.KEY_TEXT, vocabulary.fix(text))
            if (cleaning) putBoolean(VoiceProtocol.KEY_CLEANING, true)
        })
        fun cleaned(text: String, outcome: VoiceProtocol.Cleanup, facts: CleanupFacts? = null) =
            send(VoiceProtocol.CLEANED, outcome.ordinal, Bundle().apply {
                putString(VoiceProtocol.KEY_TEXT, text)
                if (facts != null) putBundle(VoiceProtocol.KEY_FACTS, facts.toBundle())
            })
        override fun error(problem: Problem) = send(VoiceProtocol.ERROR, problem.ordinal)

        private fun send(what: Int, arg: Int, data: Bundle? = null) {
            try {
                to.send(Message.obtain(null, what, number, arg).apply { if (data != null) this.data = data })
            } catch (e: RemoteException) {
                // The keyboard went away; unbinding cancels the session.
            }
        }
    }

    /** The microphone, as Android hands it to speech recognisers. */
    private class Microphone : AudioInput {
        private val shorts = ShortArray(VoiceSession.CHUNK)
        private val record: AudioRecord

        init {
            val minBytes = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            check(minBytes > 0) { "unsupported audio format" }
            @Suppress("MissingPermission") // checked by the caller; a late revocation throws
            val made = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, maxOf(minBytes, RATE * 2))
            if (made.state != AudioRecord.STATE_INITIALIZED) {
                made.release()
                error("microphone unavailable")
            }
            record = made
            record.startRecording()
            if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                record.release()
                error("could not start recording")
            }
        }

        override fun read(into: FloatArray): Int {
            val count = record.read(shorts, 0, minOf(shorts.size, into.size))
            check(count >= 0) { "read failed" }
            for (i in 0 until count) into[i] = shorts[i] / 32768f
            shorts.fill(0)
            return count
        }

        override val silenced: Boolean get() = record.activeRecordingConfiguration?.isClientSilenced ?: false

        private var closed = false

        override fun close() {
            if (closed) return
            closed = true
            record.stop()
            record.release()
        }
    }

    internal companion object {
        const val RATE = SpeechEngine.SAMPLE_RATE
        const val LOCK_CHECK_MS = 250L
        /** More than the translator takes at once, and its text only comes at the end: up to about 3 s for each half minute. */
        const val OWN_MODEL_SECONDS = 2 * 60
        /** How long the model stays loaded after a session (docs/PLAN.md). */
        /** Ten minutes since Phase 11: the cleanup model takes longer to load than a short dictation lasts (docs/BENCHMARKS.md). */
        const val IDLE_MS = 10 * 60_000L
        /** How often an idle model looks whether the phone is short of memory. */
        const val MEMORY_CHECK_MS = 30_000L

        /**
         * Whether to give an idle model's memory back now: Android says memory is low, or less than
         * twice its own low mark is left. [available] and [lowMark] in bytes.
         */
        fun shortOfMemory(available: Long, lowMark: Long, low: Boolean) = low || available < 2 * lowMark
    }
}
