package dev.flowtype.voice.client

import android.content.Context
import android.os.Bundle
import android.os.Message
import dev.flowtype.voice.client.VoiceProtocol.Cleanup
import dev.flowtype.voice.client.VoiceProtocol.Ended
import dev.flowtype.voice.client.VoiceProtocol.Problem
import dev.flowtype.voice.client.VoiceProtocol.State

/**
 * The keyboard's side of a voice session. Call it from the main thread; [Listener] is called there
 * too. One session at a time: a new [start] cancels the one before. Stay connected only while the
 * keyboard is shown: [disconnect] stops any session, since the voice process stops one whose
 * client goes away.
 */
class VoiceClient(context: Context, private val listener: Listener) {
    interface Listener {
        fun onState(state: State) {}
        fun onLevel(level: Float) {}
        fun onPartial(text: String) {}
        /** [cleaning]: an [onCleaned] follows. */
        fun onFinal(text: String, ended: Ended, cleaning: Boolean) = onFinal(text, ended)
        fun onFinal(text: String, ended: Ended) {}
        /** The session is over. [textSoFar] is the last partial text, if any arrived. */
        fun onError(problem: Problem, textSoFar: String)
        /** After [onFinal] with cleaning: the text to use, the raw text unless [outcome] is [Cleanup.CLEANED]. */
        fun onCleaned(text: String, outcome: Cleanup) {}
        /** [facts]: how it went, when the voice process says. */
        fun onCleaned(text: String, outcome: Cleanup, facts: CleanupFacts?) = onCleaned(text, outcome)
    }

    // The keyboard's right to use the microphone while it is shown passes to the voice process.
    private val connection = VoiceConnection(context, Context.BIND_INCLUDE_CAPABILITIES, ::reply, ::died)
    private val tracker = SessionTracker()

    val active: Boolean get() = tracker.active

    /** Starts listening. [extras] is for debug builds only ([VoiceProtocol.KEY_DEBUG_CLIP]). */
    fun start(extras: Bundle? = null) {
        val number = tracker.begin()
        connection.send(Message.obtain(null, VoiceProtocol.START, number, 0).apply { if (extras != null) data = extras })
    }

    /** Has the voice process load its models, without listening. A [start] right after it goes first. */
    fun warm(cleanUp: Boolean, language: String? = null) {
        if (tracker.active || connection.waiting) return
        connection.send(Message.obtain(null, VoiceProtocol.WARM).apply { data = Bundle().apply {
            putBoolean(VoiceProtocol.KEY_CLEANUP, cleanUp)
            putString(VoiceProtocol.KEY_LANGUAGE, language)
        } })
    }

    /** Has [text] cleaned without listening; [Listener.onCleaned] has the answer. */
    fun clean(text: String, extras: Bundle) {
        cancel()
        val number = tracker.beginCleaning(text)
        connection.send(Message.obtain(null, VoiceProtocol.CLEAN, number, 0).apply { data = extras.apply { putString(VoiceProtocol.KEY_TEXT, text) } })
    }

    fun stop() = tracker.number.takeIf { tracker.active }?.let { connection.send(Message.obtain(null, VoiceProtocol.STOP, it, 0)) }

    /** Stops listening and forgets the session, including a cleanup on the way. */
    fun cancel() {
        if (tracker.active) connection.send(Message.obtain(null, VoiceProtocol.CANCEL, tracker.number, 0))
        tracker.end()
    }

    /** Stops any session and lets the voice process go. */
    fun disconnect() {
        tracker.end()
        connection.close()
    }

    private fun died() {
        tracker.cleaningDied()?.let { listener.onCleaned(it, Cleanup.FAILED, null) }
        tracker.died()?.let { listener.onError(Problem.PROCESS_DIED, it) }
    }

    private fun reply(message: Message): Boolean {
        val cleaning = message.data?.getBoolean(VoiceProtocol.KEY_CLEANING) == true
        val event = tracker.accept(message.arg1, message.what, message.arg2, message.data?.getString(VoiceProtocol.KEY_TEXT), cleaning)
            ?: return true
        when (message.what) {
            VoiceProtocol.STATE -> listener.onState(State.entries[message.arg2])
            VoiceProtocol.LEVEL -> listener.onLevel(message.data.getFloat(VoiceProtocol.KEY_LEVEL))
            VoiceProtocol.PARTIAL -> listener.onPartial(event)
            VoiceProtocol.FINAL -> listener.onFinal(event, Ended.entries[message.arg2], cleaning)
            VoiceProtocol.ERROR -> listener.onError(Problem.entries[message.arg2], event)
            VoiceProtocol.CLEANED -> listener.onCleaned(event, Cleanup.entries[message.arg2], CleanupFacts.from(message.data?.getBundle(VoiceProtocol.KEY_FACTS)))
        }
        return true
    }
}

/**
 * Which session is current, and the text it has sent so far. Replies from an older session are
 * dropped, so a slow answer cannot land in the wrong place; that includes a cleanup that arrives
 * after a new session began.
 */
internal class SessionTracker {
    var number = 0
        private set
    var active = false
        private set
    private var soFar = ""
    /** The raw text of the current session while its cleanup is on the way, or null. */
    private var awaitingClean: String? = null

    fun begin(): Int {
        number++
        active = true
        soFar = ""
        awaitingClean = null
        return number
    }

    /** A session that only cleans [raw]. */
    fun beginCleaning(raw: String): Int = begin().also {
        active = false
        awaitingClean = raw
    }

    fun end() {
        active = false
        awaitingClean = null
    }

    /** The text for a reply to pass on, or null to drop it. Ends the session on a final text or error. */
    fun accept(session: Int, what: Int, arg: Int, text: String?, cleaning: Boolean = false): String? {
        if (session != number) return null
        if (what == VoiceProtocol.CLEANED) return awaitingClean?.let { text ?: it }.also { awaitingClean = null }
        if (!active) return null
        return when (what) {
            VoiceProtocol.PARTIAL -> (text ?: "").also { soFar = it }
            VoiceProtocol.FINAL -> (text ?: "").also { active = false; if (cleaning) awaitingClean = it }
            VoiceProtocol.ERROR -> soFar.also { active = false }
            else -> ""
        }
    }

    /** The raw text if a cleanup was on the way when the voice process died, or null. */
    fun cleaningDied(): String? = awaitingClean.also { awaitingClean = null }

    /** The text so far if a session was running when the voice process died, or null. */
    fun died(): String? {
        if (!active) return null
        active = false
        return soFar
    }
}
