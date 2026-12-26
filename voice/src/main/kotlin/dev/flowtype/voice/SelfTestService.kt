package dev.flowtype.voice

import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import dev.flowtype.models.InstalledModel
import dev.flowtype.models.SelfTest
import kotlin.concurrent.thread

/** Runs the self-tests in the ":voice" process when [SelfTest]'s job asks, and answers when they are done. */
internal class SelfTestService : Service() {
    private val messenger = Messenger(Handler(Looper.getMainLooper()) { message -> message.replyTo?.let(::test); true })

    override fun onBind(intent: Intent): IBinder = messenger.binder

    private fun test(caller: Messenger) {
        VoiceProcess.require()
        synchronized(callers) {
            callers += caller
            if (callers.size > 1) return // under way; both are told when it ends
        }
        val context = applicationContext
        thread(name = "self-test") {
            val forced = ForcedOutcomes(context)
            SelfTest(context).run(forced.limitMs ?: LIMIT_MS) { model, backend ->
                forced.of(model, backend) ?: SelfTestCases.passes(context, model, backend)
            }
            val all = synchronized(callers) { callers.toList().also { callers.clear() } }
            for (one in all) {
                try {
                    one.send(Message.obtain())
                } catch (e: RemoteException) {
                    // Nobody is waiting any more.
                }
            }
        }
    }

    private companion object {
        /** Whoever waits for the tests now running in this process, across instances of the service. */
        val callers = mutableListOf<Messenger>()

        /** For loading and running one model. The slowest known, Gemma's first load on the Fold7's GPU, takes 12 s. */
        const val LIMIT_MS = 180_000L
    }
}

/** What the models are tested with: a public recording and a fixed sentence, never anything of the user's. */
internal object SelfTestCases {
    /** LibriSpeech 1221-135767-0005 (docs/BENCHMARKS.md). At 5.9 s, it also tests joining two windows. */
    const val HEARD = "it was the scarlet letter in another form the scarlet letter endowed with life"
    const val SAID = "um let's meet on tuesday no wait wednesday at uh three pm"
    const val CLEANED = "Let's meet on Wednesday at 3 PM."

    fun passes(context: Context, model: InstalledModel, backend: String): Boolean {
        val on = Backend.valueOf(backend.uppercase())
        // A model for another language gets the same clip: the one there is, for Chinese, knows English too.
        return when (if (model.language != null) "speech" else model.role) {
            "speech" -> VoiceEngines.speech(context, model.engine, on, model.files).use { close(it.transcribe(clip(context)).text, HEARD) }
            "cleanup" -> VoiceEngines.cleanup(context, model.engine, on, model.files).use { close(it.clean(CleanupPrompt.load(context).text(), SAID).text, CLEANED) }
            else -> error("unknown role")
        }
    }

    private fun clip(context: Context): FloatArray = context.assets.open("voice/self_test.pcm").use { pcm(it.readBytes()) }

    /** 16-bit little-endian samples, from -1 to 1. */
    fun pcm(bytes: ByteArray) = FloatArray(bytes.size / 2) { ((bytes[2 * it + 1].toInt() shl 8) or (bytes[2 * it].toInt() and 0xff)) / 32768f }

    /**
     * Whether a broken model is unlikely to have written this: at most a quarter of the words
     * differ. Small differences between phones are fine; quality is measured elsewhere.
     */
    fun close(text: String, expected: String): Boolean {
        val want = words(expected)
        return distance(words(text), want) <= want.size / 4
    }

    private fun words(text: String): List<String> =
        text.lowercase().replace("'", "").replace("’", "")
            .replace(Regex("(?<=\\d)(?=\\p{L})"), " ") // "3pm" is "3 pm"
            .split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** Words to add, drop or change to get from [a] to [b]. */
    private fun distance(a: List<String>, b: List<String>): Int {
        var row = IntArray(b.size + 1) { it }
        for (i in 1..a.size) {
            val next = IntArray(b.size + 1)
            next[0] = i
            for (j in 1..b.size) {
                next[j] = minOf(row[j] + 1, next[j - 1] + 1, row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            row = next
        }
        return row[b.size]
    }
}
