// The TDT greedy decoding loop below is adapted from Google's LiteRT speech recognition sample
// (github.com/google-ai-edge/litert-samples, samples/litert/speech_recognition: TdtDecoder.kt and
// BucketedTdtRunner.kt), Copyright 2026 Google LLC, Apache License 2.0.
package dev.flowtype.voice

import java.io.File

/**
 * NVIDIA Parakeet TDT 0.6B v3 as converted by litert-community: one .tflite with `encode`,
 * `decode` and stateful `decode_1` signatures over 5 s windows. Audio is cut into overlapping
 * windows and the words are joined by time ([WindowMerge]).
 */
internal class Parakeet(private val runtime: LiteRt, files: Map<String, File>, private val options: EngineOptions) : SpeechEngine, WindowedSpeech {
    private val model = runtime.load(
        // The NPU build is a separate, bigger file.
        files.filterKeys { it.endsWith("_Qualcomm_SM8750.tflite") }.values.singleOrNull() ?: files.only("_i8_stateful.tflite"),
    )
    private val tokenizer = Tokenizer.load(files.only("tokenizer.json"))
    private val front = MelFrontEnd()

    private val encodeIn = runtime.inputs(model, ENCODE)
    private val encodeOut = runtime.outputs(model, ENCODE)
    private val decodeIn = runtime.inputs(model, DECODE)
    private val decodeOut = runtime.outputs(model, DECODE)
    // The NPU build has no one-token form.
    private val nextIn = runCatching { runtime.inputs(model, DECODE_1) }.getOrNull()
    private val nextOut = nextIn?.let { runtime.outputs(model, DECODE_1) }
    private val maxFrames = model.getInputTensorType("args_0", DECODE).numElements() / ENCODER_DIM
    private val stepsPerDecode = model.getInputTensorType("args_1", DECODE).numElements()
    private val logitsPerStep = model.getOutputTensorType("output_0", DECODE).numElements() / stepsPerDecode / maxFrames
    private val stateSize = model.getInputTensorType("args_2", DECODE).numElements()

    override val runsOn = runtime.describe(model)
    override val notes = "${runtime.threads} cpu threads, ${WINDOW_MS / 1000} s windows every ${options.strideMs / 1000.0} s, short windows padded with silence"

    override val windowMs = WINDOW_MS
    override val strideMs = options.strideMs

    /** The same passes a dictation session makes, all at once. */
    override fun transcribe(audio: FloatArray): Transcript {
        val result = StreamDecoder(this).pass(AudioSource.Of(audio))!!
        return Transcript(result.text, firstPartialMs = result.windowMs.first(), finalMs = result.windowMs.last(), retriedWindows = result.retried,
            windows = result.starts.zip(result.windows) { s, w -> s to w.map { it.id to it.timeMs } })
    }

    override fun decodeWindow(window: FloatArray, startMs: Long): List<WindowMerge.Token> =
        window(window).map { (id, frame) -> WindowMerge.Token(id, startMs + frame * FRAME_MS) }

    override fun join(windows: List<List<WindowMerge.Token>>, starts: List<Long>): String =
        tokenizer.decode(WindowMerge.merge(windows, starts, WINDOW_MS, tokenizer::isWordStart, tokenizer::isMark))

    /** Greedy TDT decoding of one window; returns (token id, encoder frame). */
    private fun window(samples: FloatArray): List<Pair<Int, Int>> {
        // Fill a short window with silence before the front end, so the model hears a quiet ending
        // instead of features that stop abruptly (1.2% against 6.0% word errors on clean clips).
        encodeIn[0].writeFloat(front.compute(samples.copyOf(WINDOW_SAMPLES), MEL_FRAMES))
        model.run(encodeIn, encodeOut, ENCODE)
        val validFrames = framesToRead(front.validFrames(samples.size), maxFrames)
        val tokens = mutableListOf<Pair<Int, Int>>()
        // decode: [encoded audio, token ids, h, c] -> [logits, h, c]; decode_1 is its one-token form.
        val states = listOf(listOf(decodeIn[2], decodeIn[3]), listOf(decodeOut[1], decodeOut[2]))
        var current = 0
        val zero = FloatArray(stateSize)
        states[current].forEach { it.writeFloat(zero) }
        var signature = DECODE
        var width = stepsPerDecode
        var idsBuffer = decodeIn[1]
        var ids = IntArray(width).also { it[0] = BLANK }
        var logitsBuffer = decodeOut[0]
        var slot = 0
        var frame = 0
        var onThisFrame = 0
        while (frame < validFrames) {
            idsBuffer.writeInt(ids)
            model.run(encodeOut + idsBuffer + states[current], listOf(logitsBuffer) + states[1 - current], signature)
            val logits = logitsBuffer.readFloat()
            val base = (frame * width + slot) * logitsPerStep
            val durations = base + logitsPerStep - DURATIONS
            val token = argmax(logits, base, durations) - base
            var advance = argmax(logits, durations, base + logitsPerStep) - durations
            if (token != BLANK) {
                tokens += token to frame
                if (width > 1) {
                    slot++
                    if (slot >= width) {
                        val next = nextIn ?: break
                        signature = DECODE_1
                        width = 1
                        slot = 0
                        ids = IntArray(1)
                        idsBuffer = next[1]
                        logitsBuffer = nextOut!![0]
                    }
                }
                ids[slot] = token
                if (width == 1) current = 1 - current
            }
            if (advance == 0 && (token == BLANK || ++onThisFrame >= MAX_TOKENS_PER_FRAME)) advance = 1
            if (advance > 0) onThisFrame = 0
            frame += advance
        }
        return tokens
    }

    override fun close() = runtime.close()

    internal companion object {
        /**
         * The encoder frames to decode for [heard] frames of sound (8 to one of the encoder's). The model
         * writes the end of a word up to half a second after hearing it, so this reads on into the silence
         * after the sound: stopping with it left "smell" at "sm" (the owner's recording, 2026-12-25).
         */
        fun framesToRead(heard: Int, most: Int) = minOf(most, (heard + 7) / 8 + LATE_FRAMES)

        const val ENCODE = "encode"
        const val DECODE = "decode"
        const val DECODE_1 = "decode_1"
        const val WINDOW_MS = 5000L
        const val WINDOW_SAMPLES = 80_000
        const val MEL_FRAMES = 500
        const val FRAME_MS = 80L
        /** 0.48 s. */
        const val LATE_FRAMES = 6
        const val ENCODER_DIM = 1024
        const val BLANK = 8192
        const val DURATIONS = 5
        const val MAX_TOKENS_PER_FRAME = 10
    }
}
