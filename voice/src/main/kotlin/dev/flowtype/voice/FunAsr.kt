package dev.flowtype.voice

import android.content.Context
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.SamplerConfig
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import com.google.ai.edge.litertlm.Backend as LmBackend

/**
 * Fun-ASR-Nano on LiteRT-LM, for dictating Chinese into the translator (docs/BENCHMARKS.md). It hears at
 * most [MAX_SECONDS] at once, so longer speech is cut where it is quietest, and [backend] is for its language model: the audio
 * part runs only on the CPU. The instruction is in the model's file.
 */
internal class FunAsr(context: Context, backend: Backend, model: File, options: EngineOptions) : SpeechEngine {
    private val engine: Engine

    init {
        // Its own log could hold what was said; failures still reach us as exceptions.
        Engine.setNativeMinLogSeverity(LogSeverity.INFINITY)
        engine = Engine(
            EngineConfig(
                modelPath = LiteRtLm.withEnding(model, ".litertlm", VoiceEngines.cacheFolder(context)).path,
                backend = when (backend) {
                    Backend.CPU -> LmBackend.CPU(options.threads)
                    Backend.GPU -> LmBackend.GPU()
                    Backend.NPU -> error("no NPU build of this model")
                },
                audioBackend = LmBackend.CPU(options.threads),
                maxNumTokens = options.contextTokens,
                cacheDir = if (options.cache) VoiceEngines.cacheFolder(context).path else null,
            ),
        )
        try {
            engine.initialize()
        } catch (e: Throwable) {
            runCatching { engine.close() }
            throw e
        }
    }

    override val runsOn = backend.name.lowercase()
    override val notes = "audio on ${options.threads} cpu threads"

    override fun transcribe(audio: FloatArray): Transcript {
        val starts = cuts(audio)
        return Transcript(join(starts.mapIndexed { i, start -> hear(audio.copyOfRange(start, starts.getOrElse(i + 1) { audio.size })) }))
    }

    private fun hear(piece: FloatArray): String {
        val wav = wav(piece)
        piece.fill(0f)
        try {
            val config = ConversationConfig(samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 0), maxOutputToken = MAX_TOKENS)
            val reply = engine.createConversation(config).use { it.sendMessage(Contents.of(Content.AudioBytes(wav))) }
            return reply.contents.contents.filterIsInstance<Content.Text>().joinToString("") { it.text }.trim()
        } finally {
            wav.fill(0)
        }
    }

    override fun close() = engine.close()

    companion object {
        /** The model's window is 30.24 s; it doesn't hear what comes after. */
        const val MAX_SECONDS = 30
        private const val MAX_TOKENS = 512
        /** How far before the longest length a cut may be. */
        private const val LOOK_BACK_SECONDS = 10
        private const val FRAME = SpeechEngine.SAMPLE_RATE / 10

        /** Where each piece of [audio] starts: none is longer than [MAX_SECONDS], and each cut is in the quietest tenth of a second. */
        fun cuts(audio: FloatArray): List<Int> {
            val starts = mutableListOf(0)
            while (audio.size - starts.last() > MAX_SECONDS * SpeechEngine.SAMPLE_RATE) {
                val end = starts.last() + MAX_SECONDS * SpeechEngine.SAMPLE_RATE
                val quietest = (end - LOOK_BACK_SECONDS * SpeechEngine.SAMPLE_RATE..end - FRAME step FRAME).minBy { frame ->
                    var sum = 0.0
                    for (i in frame until frame + FRAME) sum += audio[i] * audio[i]
                    sum
                }
                starts += quietest + FRAME / 2
            }
            return starts
        }

        /** Chinese is written without spaces; other words, such as names, keep theirs. */
        fun join(pieces: List<String>): String = pieces.filter { it.isNotEmpty() }.fold("") { text, next ->
            val spaced = text.isNotEmpty() && text.last().code < WIDE && next.first().code < WIDE
            if (spaced) "$text $next" else text + next
        }

        /** Chinese characters and punctuation come after this one. */
        private const val WIDE = 0x2E80

        /** [audio] as a 16-bit mono WAV file, the form LiteRT-LM takes it in. */
        fun wav(audio: FloatArray): ByteArray {
            val data = audio.size * 2
            val out = ByteBuffer.allocate(44 + data).order(ByteOrder.LITTLE_ENDIAN)
            out.put("RIFF".toByteArray()).putInt(36 + data).put("WAVEfmt ".toByteArray()).putInt(16)
            out.putShort(1).putShort(1).putInt(SpeechEngine.SAMPLE_RATE).putInt(SpeechEngine.SAMPLE_RATE * 2).putShort(2).putShort(16)
            out.put("data".toByteArray()).putInt(data)
            for (s in audio) out.putShort((s.coerceIn(-1f, 1f) * 32767).toInt().toShort())
            return out.array()
        }
    }
}
