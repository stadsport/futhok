package dev.flowtype.bench

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayOutputStream

class WavTest {
    @Test fun roundTrip() {
        val samples = shortArrayOf(0, 16384, -16384, Short.MAX_VALUE, Short.MIN_VALUE)
        val bytes = ByteArrayOutputStream().also { Wav.write(it, samples, samples.size) }.toByteArray()
        assertArrayEquals(floatArrayOf(0f, 0.5f, -0.5f, 32767 / 32768f, -1f), Wav.parse(bytes), 0f)
    }

    @Test fun writesOnlyTheRecordedPart() {
        val bytes = ByteArrayOutputStream().also { Wav.write(it, shortArrayOf(1, 2, 3), 2) }.toByteArray()
        assertArrayEquals(floatArrayOf(1 / 32768f, 2 / 32768f), Wav.parse(bytes), 0f)
    }

    @Test fun rejectsOtherFormats() {
        val bytes = ByteArrayOutputStream().also { Wav.write(it, shortArrayOf(1), 1) }.toByteArray()
        bytes[24] = 0x44; bytes[25] = 0xAC.toByte() // 44.1 kHz
        assertThrows(IllegalArgumentException::class.java) { Wav.parse(bytes) }
    }

    @Test fun rejectsNonWav() {
        assertThrows(IllegalArgumentException::class.java) { Wav.parse(ByteArray(64)) }
    }
}
