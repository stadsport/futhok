package dev.flowtype.bench

import android.content.Context
import dev.flowtype.voice.Backend
import dev.flowtype.voice.Cleaned
import dev.flowtype.voice.CleanupEngine
import dev.flowtype.voice.EngineOptions
import dev.flowtype.voice.SpeechEngine
import dev.flowtype.voice.SpeechTrim
import dev.flowtype.voice.Transcript
import dev.flowtype.voice.VoiceEngines
import java.io.File

/** Loads engines by the ids bench.py passes with --engine. The real ones are the app's own (:voice). */
object Engines {
    fun speech(id: String, context: Context, folder: String?, backend: String, options: Map<String, String>): SpeechEngine = when (id) {
        "null" -> NullSpeech()
        else -> VoiceEngines.speech(context, id, backend(backend), files(folder), parse(options))
    }

    fun cleanup(id: String, context: Context, folder: String?, backend: String, options: Map<String, String>): CleanupEngine = when (id) {
        "echo" -> EchoCleanup()
        "litertlm" -> VoiceEngines.cleanup(context, "litert-lm", backend(backend), files(folder), parse(options))
        else -> error("unknown cleanup engine: $id")
    }

    private fun backend(name: String) = Backend.valueOf(name.uppercase())

    private fun files(folder: String?): Map<String, File> =
        File(requireNotNull(folder) { "pass the model files" }).listFiles().orEmpty().associateBy { it.name }

    /** The app's speech tracker: returns the parts of a clip it would transcribe. */
    fun vad(context: Context): (FloatArray) -> FloatArray {
        val model = SpeechTrim.load(context)
        return { audio -> SpeechTrim.speech(model, audio) }
    }

    /** The --option values. An unknown one fails, so a typo can't pass for a result. */
    fun parse(options: Map<String, String>): EngineOptions {
        var out = EngineOptions(wrapDictation = false)
        for ((key, value) in options) out = when (key) {
            "threads" -> out.copy(threads = value.toInt())
            "cache" -> out.copy(cache = value != "off")
            "precision" -> out.copy(fullPrecision = value == "fp32")
            "stride" -> out.copy(strideMs = value.toLong())
            "maxTokens" -> out.copy(contextTokens = value.toInt())
            "maxOutput" -> out.copy(maxOutputTokens = value.toInt())
            "wrap" -> out.copy(wrapDictation = value == "dictation")
            "ahead" -> out.copy(readAhead = value == "on")
            "speculative" -> out.copy(speculative = value == "on")
            "pieces", "restMs" -> out // read by the cleanup run
            else -> error("unknown option: $key")
        }
        return out
    }
}

/** Returns nothing. Measures the harness itself: reading audio, timing, memory. */
private class NullSpeech : SpeechEngine {
    override val runsOn = "none"
    override val notes = "harness check"
    override fun transcribe(audio: FloatArray) = Transcript("")
    override fun close() = Unit
}

/** Returns the raw text unchanged: the score of doing no cleanup at all. */
private class EchoCleanup : CleanupEngine {
    override val runsOn = "none"
    override val notes = "no-cleanup baseline"
    override fun clean(prompt: String, raw: String, timeoutMs: Long, stop: () -> Boolean) = Cleaned(raw, 0, null)
    override fun reply(prompt: String, message: String, timeoutMs: Long, stop: () -> Boolean) = Cleaned(message, 0, null)
    override fun close() = Unit
}
