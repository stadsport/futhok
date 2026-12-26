package dev.flowtype.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class MelFrontEndTest {
    private val front = MelFrontEnd()

    @Test fun fftMatchesPlainDft() {
        val n = 512
        val x = DoubleArray(n) { sin(it * 0.37) + 0.5 * cos(it * 1.9) + (it % 7) * 0.01 }
        val re = x.copyOf(); val im = DoubleArray(n)
        front.fft(re, im)
        for (k in listOf(0, 1, 13, 255, 256, 400)) {
            var r = 0.0; var i = 0.0
            for (t in 0 until n) { r += x[t] * cos(2 * PI * k * t / n); i -= x[t] * sin(2 * PI * k * t / n) }
            assertEquals(r, re[k], 1e-9); assertEquals(i, im[k], 1e-9)
        }
    }

    @Test fun slaneyFiltersHaveUnitAreaAndRisingCentres() {
        val binHz = 16_000.0 / 512
        val centres = front.filters.map { f -> f.indices.maxBy { f[it] } }
        assertTrue(centres.zipWithNext().all { (a, b) -> a <= b })
        // Golden values from an independent numpy copy of librosa.filters.mel(16000, 512, 128, norm="slaney").
        assertEquals(listOf(0.01479f, 0.01359f), front.filters[5].filter { it > 0 }.map { Math.round(it * 1e5f) / 1e5f })
        assertEquals(0.031972, front.filters[100].sum().toDouble(), 2e-6)
        assertEquals(1.0, front.filters[100].sum() * binHz, 0.1) // about unit area in Hz
    }

    @Test fun toneLightsUpTheMatchingBand() {
        val audio = FloatArray(16_000) { (0.3 * sin(2 * PI * 1000 * it / 16_000)).toFloat() }
        val frames = 120
        val out = front.compute(audio, frames)
        val f = 50
        val loudest = (0 until 128).maxBy { out[it * frames + f] }
        val centreHz = front.filters[loudest].indices.maxBy { front.filters[loudest][it] } * 16_000.0 / 512
        assertEquals(1000.0, centreHz, 120.0)
    }

    @Test fun bandsAreNormalizedAndPaddingIsZero() {
        val audio = FloatArray(8_000) { (sin(it * 0.05) * (1 + it % 13) / 20).toFloat() }
        val frames = 100
        val out = front.compute(audio, frames)
        val valid = front.validFrames(audio.size)
        assertEquals(50, valid)
        for (m in listOf(0, 40, 127)) {
            val row = (0 until valid).map { out[m * frames + it].toDouble() }
            val mean = row.average()
            assertEquals(0.0, mean, 1e-4)
            assertEquals(1.0, sqrt(row.sumOf { (it - mean) * (it - mean) } / (valid - 1)), 1e-3)
            assertTrue((valid until frames).all { out[m * frames + it] == 0f })
        }
    }

    @Test fun silenceStaysFinite() {
        assertTrue(front.compute(FloatArray(4_000), 30).all { !it.isNaN() && abs(it) < 1e3 })
    }
}
