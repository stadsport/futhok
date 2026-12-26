package dev.flowtype.voice.client

import android.content.Context
import android.os.Bundle
import android.os.Message
import dev.flowtype.voice.client.VoiceProtocol.Translation

/**
 * The keyboard's side of the translator (docs/phases/phase-8.md). Main thread only. Only the newest
 * text counts: an answer to an earlier one is dropped. [onNoModel]: there is nothing here to translate with. [disconnect] when the translator closes.
 */
class TranslatorClient(context: Context, private val onNoModel: Runnable = Runnable {}, private val listener: Listener) {
    fun interface Listener {
        /** [text] is empty unless [outcome] has one to show. */
        fun onTranslated(text: String, outcome: Translation)
    }

    private val connection = VoiceConnection(context, 0, ::reply, ::died)
    private val latest = Latest()

    /** Has the model loaded, as a text may follow. */
    fun warm() {
        if (!connection.waiting) connection.send(Message.obtain(null, VoiceProtocol.WARM_TRANSLATOR))
    }

    fun translate(text: String, from: String, to: String) {
        connection.send(Message.obtain(null, VoiceProtocol.TRANSLATE, latest.ask(), 0).apply {
            data = Bundle().apply {
                putString(VoiceProtocol.KEY_TEXT, text)
                putString(VoiceProtocol.KEY_FROM, from)
                putString(VoiceProtocol.KEY_TO, to)
            }
        })
    }

    /** Forgets the text on the way, if any. */
    fun cancel() {
        if (latest.drop()) connection.send(Message.obtain(null, VoiceProtocol.STOP_TRANSLATING))
    }

    fun disconnect() {
        latest.drop()
        connection.close()
    }

    private fun reply(message: Message): Boolean {
        if (message.what == VoiceProtocol.NO_TRANSLATOR) {
            onNoModel.run()
        } else if (message.what == VoiceProtocol.TRANSLATED && latest.answered(message.arg1)) {
            listener.onTranslated(message.data?.getString(VoiceProtocol.KEY_TEXT).orEmpty(), Translation.entries[message.arg2])
        }
        return true
    }

    private fun died() {
        if (latest.drop()) listener.onTranslated("", Translation.FAILED)
    }
}

/** Which request is the newest, and whether it still waits for its answer. */
internal class Latest {
    private var number = 0
    private var waiting = false

    fun ask(): Int {
        waiting = true
        return ++number
    }

    /** Whether an answer to request [to] is still wanted. True once. */
    fun answered(to: Int): Boolean = waiting && to == number && drop()

    /** Wants no answer any more. Returns whether one was on the way. */
    fun drop(): Boolean = waiting.also { waiting = false }
}
