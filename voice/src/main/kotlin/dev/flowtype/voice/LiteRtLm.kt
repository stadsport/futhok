package dev.flowtype.voice

import android.content.Context
import android.os.SystemClock
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingConfig
import com.google.ai.edge.litertlm.SpeculativeDecodingMode
import com.google.ai.edge.litertlm.ThinkingConfig
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import com.google.ai.edge.litertlm.Backend as LmBackend

/**
 * Dictation cleanup with any .litertlm model on LiteRT-LM: greedy decoding, thinking off, and a
 * fresh conversation per text, so nothing carries over from one text to the next. The instructions
 * can be read ahead ([prepare]).
 */
internal class LiteRtLm(context: Context, backend: Backend, model: File, private val options: EngineOptions) : CleanupEngine {
    /** Guessing ahead gives the same kind of text in about half the time (docs/BENCHMARKS.md). */
    private var speculative = options.speculative && backend == Backend.GPU
    private val engine: Engine

    init {
        // Its own log could hold what was dictated; failures still reach us as exceptions.
        Engine.setNativeMinLogSeverity(LogSeverity.INFINITY)
        fun load() = Engine(
            EngineConfig(
                modelPath = withEnding(model, ".litertlm", VoiceEngines.cacheFolder(context)).path,
                backend = when (backend) {
                    Backend.CPU -> LmBackend.CPU(options.threads)
                    Backend.GPU -> LmBackend.GPU()
                    Backend.NPU -> error("no NPU build of the cleanup model")
                },
                maxNumTokens = options.contextTokens,
                cacheDir = if (options.cache) VoiceEngines.cacheFolder(context).path else null,
                speculativeDecodingConfig = speculation(),
            ),
        ).also {
            try {
                it.initialize()
            } catch (e: Throwable) {
                runCatching { it.close() }
                throw e
            }
        }
        engine = try {
            load()
        } catch (e: Exception) {
            if (!speculative) throw e
            // A model without a drafter still works the plain way.
            speculative = false
            load()
        }
    }

    override val runsOn = backend.name.lowercase()
    override val notes = (if (backend == Backend.CPU) "${options.threads} cpu threads, " else "") + "greedy, thinking off" + if (speculative) ", speculative" else ""

    private fun speculation() = if (speculative) SpeculativeDecodingConfig(SpeculativeDecodingMode.ON) else null

    /** A conversation that has read these instructions and nothing else. */
    private class Prepared(val prompt: String, val conversation: Conversation)

    private var prepared: Prepared? = null

    private fun conversation(prompt: String, readNow: Boolean) = engine.createConversation(
        ConversationConfig(
            systemInstruction = if (prompt.isEmpty()) null else Contents.of(prompt),
            samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 0),
            maxOutputToken = longest(prompt),
            thinkingConfig = ThinkingConfig(false),
            prefillPrefaceOnInit = readNow,
            speculativeDecodingConfig = speculation(),
        ),
    )

    private fun longest(prompt: String) = if (prompt.isEmpty()) options.maxTranslationTokens else options.maxOutputTokens

    @Synchronized
    override fun prepare(prompt: String) {
        if (!options.readAhead || prepared?.prompt == prompt) return
        forget()
        prepared = Prepared(prompt, conversation(prompt, readNow = true))
    }

    private fun forget() {
        prepared?.conversation?.close()
        prepared = null
    }

    /** One that has not seen any text yet; the caller closes it. */
    private fun open(prompt: String): Conversation {
        val ready = prepared?.takeIf { it.prompt == prompt } ?: return conversation(prompt, readNow = false)
        prepared = null
        return ready.conversation
    }

    override fun clean(prompt: String, raw: String, timeoutMs: Long, stop: () -> Boolean) =
        reply(prompt, if (options.wrapDictation) wrap(raw) else raw, timeoutMs, stop)

    @Synchronized
    override fun reply(prompt: String, message: String, timeoutMs: Long, stop: () -> Boolean): Cleaned {
        val start = SystemClock.elapsedRealtime()
        val reply = Reply(start)
        var used = 0
        open(prompt).use {
            val before = it.getTokenCount()
            it.sendMessageAsync(Contents.of(message), reply)
            while (!reply.done.await(CHECK_MS, TimeUnit.MILLISECONDS)) {
                val late = SystemClock.elapsedRealtime() - start >= timeoutMs
                if (!late && !stop()) continue
                it.cancelProcess()
                throw if (late) java.util.concurrent.TimeoutException("no reply within $timeoutMs ms") else java.util.concurrent.CancellationException()
            }
            used = it.getTokenCount() - before
        }
        reply.failure?.let { throw it }
        // Stopped at the limit, so the end is probably missing.
        if (cutOff(used, message, reply.text, longest(prompt))) throw CutOff()
        return Cleaned(reply.text.toString().trim(), reply.pieces, reply.firstMs)
    }

    /** Filled on LiteRT-LM's thread; read after [done]. */
    private class Reply(private val start: Long) : MessageCallback {
        val text = StringBuilder()
        val done = CountDownLatch(1)
        var pieces = 0
        var firstMs: Long? = null
        var failure: Throwable? = null

        override fun onMessage(message: Message) {
            if (firstMs == null) firstMs = SystemClock.elapsedRealtime() - start
            pieces++
            message.contents.contents.forEach { if (it is Content.Text) text.append(it.text) }
        }

        override fun onDone() = done.countDown()

        override fun onError(throwable: Throwable) {
            failure = throwable
            done.countDown()
        }
    }

    @Synchronized
    override fun close() {
        forget()
        engine.close()
    }

    companion object {
        /** How often a cleanup in progress looks whether it is still wanted. */
        private const val CHECK_MS = 20L

        /**
         * LiteRT-LM tells formats apart by the end of the file's name, but installed files are named
         * by their SHA-256 alone. For those, a link in [folder] has the right name.
         */
        fun withEnding(model: File, ending: String, folder: File): File {
            if (model.name.endsWith(ending)) return model
            val link = File(folder, model.name + ending).toPath()
            val target = model.absoluteFile.toPath()
            if (Files.isSymbolicLink(link) && Files.readSymbolicLink(link) == target) return link.toFile()
            Files.deleteIfExists(link)
            return Files.createSymbolicLink(link, target).toFile()
        }

        /**
         * Whether a reply probably ended at [limit] tokens. LiteRT-LM says "stop" either way, and with
         * guessing ahead the pieces it streams hold several tokens each, so the reply's part of the
         * [used] tokens, which count the sent text too, is taken from the lengths of both.
         */
        fun cutOff(used: Int, sent: CharSequence, reply: CharSequence, limit: Int) =
            used >= limit && used.toLong() * size(reply) >= 0.9 * limit * (size(sent) + size(reply))

        /** A Chinese character takes about as many tokens as three letters. */
        private fun size(text: CharSequence) = text.sumOf { if (Character.isIdeographic(it.code)) 3L else 1L }

        fun wrap(raw: String) = "<dictation>$raw</dictation>"
    }
}
