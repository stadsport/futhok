package dev.flowtype.spike.mic

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Keeps running numbers about a recording. Never holds on to the audio itself. */
class CaptureStats(private val sampleRate: Int) {
    var samples = 0L
        private set
    var levelDb = SILENCE_DB
        private set
    var longestZeroMs = 0L
        private set
    var longestGapMs = 0L
        private set

    private var zeroSamples = 0L
    private var lastReadMs = -1L

    /** Android delivers all-zero samples, not an error, when it blocks an app's microphone. */
    fun add(buffer: ShortArray, count: Int, nowMs: Long) {
        if (count <= 0) return
        var sum = 0.0
        for (i in 0 until count) {
            val sample = buffer[i].toDouble()
            sum += sample * sample
        }
        val rms = sqrt(sum / count)
        levelDb = if (rms == 0.0) SILENCE_DB else max(SILENCE_DB, (20 * log10(rms / FULL_SCALE)).roundToInt())

        zeroSamples = if (rms == 0.0) zeroSamples + count else 0
        longestZeroMs = max(longestZeroMs, zeroSamples * 1000 / sampleRate)

        if (lastReadMs >= 0) longestGapMs = max(longestGapMs, nowMs - lastReadMs)
        lastReadMs = nowMs
        samples += count
    }

    companion object {
        const val SILENCE_DB = -96
        private const val FULL_SCALE = 32768.0
    }
}
