package dev.flowtype.voice

import android.content.Context
import java.io.File

/**
 * Debug builds only: a session can play a 16 kHz, 16-bit mono PCM file from the app's files folder
 * instead of using the microphone, in real time, for testing on phones and emulators.
 */
internal object DebugClips {
    fun input(context: Context, name: String?): AudioInput? {
        if (name == null || name.contains('/') || name.startsWith('.')) return null
        val file = File(context.filesDir, name).takeIf { it.isFile } ?: return null
        return Clip(SelfTestCases.pcm(file.readBytes()))
    }

    private class Clip(private val samples: FloatArray) : AudioInput {
        private var at = 0
        private val started = System.nanoTime()

        override fun read(into: FloatArray): Int {
            if (at >= samples.size) return -1
            val count = minOf(into.size, samples.size - at)
            samples.copyInto(into, 0, at, at + count)
            at += count
            // As fast as someone speaking.
            val due = started + at * 1_000_000_000L / SpeechEngine.SAMPLE_RATE
            val wait = (due - System.nanoTime()) / 1_000_000
            if (wait > 0) Thread.sleep(wait)
            return count
        }

        override fun close() = samples.fill(0f)
    }
}
