package dev.flowtype.voice

import java.io.ByteArrayInputStream
import javax.sound.sampled.AudioSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FunAsrTest {
    @Test
    fun `the audio goes in as a file others can read`() {
        val file = AudioSystem.getAudioInputStream(ByteArrayInputStream(FunAsr.wav(floatArrayOf(0f, 1f, -1f, 2f))))
        assertEquals(16_000f, file.format.sampleRate)
        assertEquals(1, file.format.channels)
        assertEquals(16, file.format.sampleSizeInBits)
        val bytes = file.readBytes()
        val samples = (0 until 4).map { ((bytes[2 * it + 1].toInt() shl 8) or (bytes[2 * it].toInt() and 0xff)).toShort().toInt() }
        assertEquals("louder than full is cut, not wrapped around", listOf(0, 32767, -32767, 32767), samples)
    }

    @Test
    fun `speech of up to half a minute is heard whole`() {
        assertEquals(listOf(0), FunAsr.cuts(FloatArray(0)))
        assertEquals(listOf(0), FunAsr.cuts(FloatArray(30 * 16_000) { 0.5f }))
    }

    @Test
    fun `longer speech is cut in its pauses`() {
        val pauses = listOf(24, 45)
        val audio = FloatArray(70 * 16_000) { i -> if (pauses.any { i in it * 16_000 until it * 16_000 + 4_800 }) 0.001f else 0.5f }
        val cuts = FunAsr.cuts(audio)
        assertEquals(3, cuts.size)
        for ((cut, pause) in cuts.drop(1).zip(pauses)) assertTrue("$cut", cut in pause * 16_000 until pause * 16_000 + 4_800)
    }

    @Test
    fun `no piece is too long without a pause either`() {
        val starts = FunAsr.cuts(FloatArray(120 * 16_000) { 0.5f }) + 120 * 16_000
        for ((from, to) in starts.zipWithNext()) assertTrue(to - from in 1..30 * 16_000)
    }

    @Test
    fun `pieces join without spaces unless both sides are words`() {
        assertEquals("你好。再见。", FunAsr.join(listOf("你好。", "", "再见。")))
        assertEquals("用 Android phone 打字", FunAsr.join(listOf("用 Android", "phone 打字")))
        assertEquals("", FunAsr.join(listOf("", "")))
    }
}
