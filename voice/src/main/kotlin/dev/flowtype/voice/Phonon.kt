// The TDT greedy decoding loop below is adapted from Google's LiteRT speech recognition sample
// (github.com/google-ai-edge/litert-samples, samples/litert/speech_recognition: TdtDecoder.kt and
// BucketedTdtRunner.kt), Copyright 2026 Google LLC, Apache License 2.0.
package dev.flowtype.voice

import com.google.ai.edge.litert.CompiledModel
import java.io.File

/**
 * Phonon-2.5 English (a Parakeet-architecture model) as converted by litert-community: a mel
 * front end per window length, one encoder with a signature per length, and a small decoder.
 * Each clip goes to the shortest window that holds it, out of the lengths whose front end is in the files.
 */
internal class Phonon(private val runtime: LiteRt, files: Map<String, File>) : SpeechEngine {
    private inner class Window(val seconds: String, val mel: CompiledModel) {
        val samples = mel.getInputTensorType("audio", SERVE).numElements()
        val melIn = listOf("audio", "n_valid").associateWith { runtime.input(mel, it, SERVE) }
        val melOut = listOf("features", "frame_mask", "mel_mask").associateWith { runtime.output(mel, it, SERVE) }
        val encodeIn = listOf("features", "mel_mask").associateWith { runtime.input(encoder, it, "enc$seconds") }
        val encodeOut = mapOf("enc" to runtime.output(encoder, "enc", "enc$seconds"))
    }

    private val encoder = runtime.load(files.filterKeys { it.endsWith("_encoder_f16.tflite") }.values.singleOrNull() ?: files.only("_encoder_i8.tflite"))
    private val windows = windowLengths(files.keys).map { Window(it, runtime.load(files.only("_mel_${it}s.tflite"), onAccelerator = false)) }
    private val decoder = runtime.load(files.only("_decoder_i8.tflite"), onAccelerator = false)
    private val tokenizer = Tokenizer.load(files.only("tokenizer.json"))

    private val tokenIn = runtime.input(decoder, "token", PREDICT)
    private val predicted = runtime.output(decoder, "dec_out", PREDICT)
    private val frameIn = runtime.input(decoder, "enc_frame", JOINT)
    private val logitsOut = runtime.output(decoder, "logits", JOINT)
    private val states = listOf(
        listOf("c", "h").map { runtime.input(decoder, it, PREDICT) },
        listOf("c_out", "h_out").map { runtime.output(decoder, it, PREDICT) },
    )
    private var current = 0

    override val runsOn = runtime.describe(encoder)
    override val notes = "${runtime.threads} cpu threads, windows ${windows.joinToString("/") { it.seconds }} s"

    /** Decodes the whole utterance at once, so its final text waits for all of it. */
    override fun transcribe(audio: FloatArray): Transcript {
        val ids = mutableListOf<Int>()
        var from = 0
        do { // clips longer than the longest window are cut into pieces
            val window = windows.firstOrNull { audio.size - from <= it.samples } ?: windows.last()
            val n = minOf(window.samples, audio.size - from)
            ids += decode(window, audio.copyOfRange(from, from + n))
            from += n
        } while (from < audio.size)
        return Transcript(tokenizer.decode(ids))
    }

    private fun predict(id: Int) {
        tokenIn.writeInt(intArrayOf(id))
        val (c, h) = states[current]
        val (nextC, nextH) = states[1 - current]
        decoder.run(mapOf("c" to c, "h" to h, "token" to tokenIn), mapOf("c_out" to nextC, "dec_out" to predicted, "h_out" to nextH), PREDICT)
        current = 1 - current
    }

    private fun decode(window: Window, samples: FloatArray): List<Int> {
        if (samples.size < MIN_SAMPLES) return emptyList()
        window.melIn.getValue("audio").writeFloat(samples.copyOf(window.samples))
        window.melIn.getValue("n_valid").writeInt(intArrayOf(samples.size))
        window.mel.run(window.melIn, window.melOut, SERVE)
        for ((name, buffer) in window.encodeIn) buffer.writeFloat(window.melOut.getValue(name).readFloat())
        encoder.run(window.encodeIn, window.encodeOut, "enc${window.seconds}")
        val encoded = window.encodeOut.getValue("enc").readFloat()
        val validFrames = window.melOut.getValue("frame_mask").readFloat().sum().toInt()
        val out = mutableListOf<Int>()
        states[current].forEach { it.writeFloat(FloatArray(STATE_SIZE)) }
        predict(BLANK)
        var frame = 0
        var steps = 0
        var onThisFrame = 0
        while (frame < validFrames && steps++ < MAX_STEPS) {
            frameIn.writeFloat(encoded.copyOfRange(frame * DIM, (frame + 1) * DIM))
            decoder.run(mapOf("dec_out" to predicted, "enc_frame" to frameIn), mapOf("logits" to logitsOut), JOINT)
            val logits = logitsOut.readFloat()
            val id = argmax(logits, 0, VOCAB)
            var advance = argmax(logits, VOCAB, VOCAB + DURATIONS) - VOCAB
            if (id == BLANK) {
                if (advance == 0) advance = 1
            } else {
                if (id == STOP) break
                out += id
                predict(id)
            }
            if (advance == 0 && ++onThisFrame >= MAX_TOKENS_PER_FRAME) advance = 1
            if (advance > 0) onThisFrame = 0
            frame += advance
        }
        return out
    }

    override fun close() = runtime.close()

    companion object {
        private const val SERVE = "serving_default"
        private const val PREDICT = "predict"
        private const val JOINT = "joint"
        private const val MIN_SAMPLES = 320
        private const val DIM = 640
        private const val STATE_SIZE = 2 * 640
        private const val VOCAB = 8193
        private const val DURATIONS = 5
        private const val BLANK = 8192
        private const val STOP = 3
        private const val MAX_STEPS = 3750
        private const val MAX_TOKENS_PER_FRAME = 10
        private val MEL = Regex("_mel_([0-9.]+)s\\.tflite$")

        /** The window lengths, in seconds as the files spell them, shortest first. */
        fun windowLengths(names: Collection<String>): List<String> =
            names.mapNotNull { MEL.find(it)?.groupValues?.get(1) }.sortedBy { it.toDouble() }.ifEmpty { error("no front end") }
    }
}
