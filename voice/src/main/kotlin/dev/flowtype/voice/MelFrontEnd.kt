package dev.flowtype.voice

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * NVIDIA NeMo's log-mel front end, as Parakeet models expect it: pre-emphasis 0.97, 25 ms Hann
 * window in a 512-point FFT, 10 ms hop, 128 Slaney mel bands 0-8 kHz, log, then each band
 * normalized over the clip. Output is band-major: [mels][frames], padded with zeros to [frames].
 */
internal class MelFrontEnd(
    private val nMels: Int = 128,
    private val nFft: Int = 512,
    private val winLength: Int = 400,
    private val hop: Int = 160,
    private val preemphasis: Float = 0.97f,
    sampleRate: Int = 16_000,
) {
    private val bins = nFft / 2 + 1
    private val window = FloatArray(nFft).also { w ->
        val offset = (nFft - winLength) / 2 // torch.stft centres a shorter window inside n_fft
        for (i in 0 until winLength) w[offset + i] = (0.5 - 0.5 * cos(2 * PI * i / (winLength - 1))).toFloat()
    }
    internal val filters: Array<FloatArray> = slaneyFilters(sampleRate, nFft, nMels)
    private val cosTable = DoubleArray(nFft / 2) { cos(2 * PI * it / nFft) }
    private val sinTable = DoubleArray(nFft / 2) { -sin(2 * PI * it / nFft) }

    /** Number of frames NeMo counts as valid for [samples] samples. */
    fun validFrames(samples: Int) = samples / hop

    fun compute(audio: FloatArray, frames: Int): FloatArray {
        val valid = minOf(validFrames(audio.size), frames)
        val out = FloatArray(nMels * frames)
        if (valid == 0) return out
        val x = FloatArray(audio.size)
        for (i in audio.indices) x[i] = if (i == 0) audio[0] else audio[i] - preemphasis * audio[i - 1]
        val logMel = Array(nMels) { FloatArray(valid) }
        val re = DoubleArray(nFft); val im = DoubleArray(nFft); val power = DoubleArray(bins)
        val pad = nFft / 2 // center=True, zero padding
        for (f in 0 until valid) {
            val start = f * hop - pad
            for (i in 0 until nFft) {
                val j = start + i
                re[i] = if (j in x.indices) (x[j] * window[i]).toDouble() else 0.0
                im[i] = 0.0
            }
            fft(re, im)
            for (k in 0 until bins) power[k] = re[k] * re[k] + im[k] * im[k]
            for (m in 0 until nMels) {
                var sum = 0.0
                val filter = filters[m]
                for (k in 0 until bins) if (filter[k] != 0f) sum += filter[k] * power[k]
                logMel[m][f] = ln(sum + LOG_GUARD).toFloat()
            }
        }
        for (m in 0 until nMels) {
            val row = logMel[m]
            val mean = row.average()
            val std = sqrt(row.sumOf { (it - mean).pow(2) } / max(1, valid - 1)) + 1e-5
            for (f in 0 until valid) out[m * frames + f] = ((row[f] - mean) / std).toFloat()
        }
        return out
    }

    /** In-place radix-2 FFT. */
    internal fun fft(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var t = re[i]; re[i] = re[j]; re[j] = t; t = im[i]; im[i] = im[j]; im[j] = t }
        }
        var len = 2
        while (len <= n) {
            val step = n / len
            for (i in 0 until n step len) for (k in 0 until len / 2) {
                val wr = cosTable[k * step]; val wi = sinTable[k * step]
                val a = i + k; val b = a + len / 2
                val tr = re[b] * wr - im[b] * wi; val ti = re[b] * wi + im[b] * wr
                re[b] = re[a] - tr; im[b] = im[a] - ti; re[a] += tr; im[a] += ti
            }
            len = len shl 1
        }
    }

    private companion object {
        val LOG_GUARD = 2.0.pow(-24)

        // librosa.filters.mel(sr, n_fft, n_mels, fmin=0, fmax=sr/2, htk=False, norm="slaney")
        fun hzToMel(hz: Double): Double =
            if (hz < 1000) hz / (200.0 / 3) else 15 + ln(hz / 1000) / (ln(6.4) / 27)

        fun melToHz(mel: Double): Double =
            if (mel < 15) mel * (200.0 / 3) else 1000 * kotlin.math.exp((ln(6.4) / 27) * (mel - 15))

        fun slaneyFilters(sr: Int, nFft: Int, nMels: Int): Array<FloatArray> {
            val bins = nFft / 2 + 1
            val fft = DoubleArray(bins) { it * sr.toDouble() / nFft }
            val lo = hzToMel(0.0); val hi = hzToMel(sr / 2.0)
            val points = DoubleArray(nMels + 2) { melToHz(lo + (hi - lo) * it / (nMels + 1)) }
            return Array(nMels) { m ->
                val (left, centre, right) = Triple(points[m], points[m + 1], points[m + 2])
                val norm = 2.0 / (right - left)
                FloatArray(bins) { k ->
                    val up = (fft[k] - left) / (centre - left)
                    val down = (right - fft[k]) / (right - centre)
                    (max(0.0, minOf(up, down)) * norm).toFloat()
                }
            }
        }

    }
}
