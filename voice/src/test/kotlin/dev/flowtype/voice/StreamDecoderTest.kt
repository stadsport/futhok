package dev.flowtype.voice

import dev.flowtype.voice.client.VoiceProtocol.Ended
import dev.flowtype.voice.client.VoiceProtocol.Problem
import dev.flowtype.voice.client.VoiceProtocol.State
import java.util.Collections
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamDecoderTest {
    private val rate = SpeechEngine.SAMPLE_RATE

    /** "Hears" one word per quarter second: a number taken from the audio there. */
    private class Fake : WindowedSpeech, SpeechEngine {
        override val windowMs = 5000L
        override val strideMs = 2500L
        override val runsOn = "test"
        override val notes = ""
        override fun decodeWindow(window: FloatArray, startMs: Long): List<WindowMerge.Token> =
            (0 until window.size / 4000).map { WindowMerge.Token((window[it * 4000] * 1000).toInt(), startMs + it * 250) }
        override fun join(windows: List<List<WindowMerge.Token>>, starts: List<Long>) =
            WindowMerge.merge(windows, starts, windowMs, { true }).joinToString(" ")
        override fun transcribe(audio: FloatArray) = Transcript(StreamDecoder(this).pass(AudioSource.Of(audio))!!.text)
        override fun close() {}
    }

    private val audio = FloatArray(23 * rate) { ((it / 4000) % 997) / 1000f }

    @Test
    fun theLastPassGivesTheWholeClipTextAndOnlyDecodesWhatChanged() {
        val whole = StreamDecoder(Fake()).pass(AudioSource.Of(audio))!!.text
        val streaming = StreamDecoder(Fake())
        var size = rate / 2
        while (size < audio.size) {
            streaming.pass(AudioSource.Of(audio.copyOf(size)))
            size += rate / 2
        }
        val before = streaming.decodes
        assertEquals(whole, streaming.pass(AudioSource.Of(audio))!!.text)
        assertTrue("decoded ${streaming.decodes - before} windows at the end", streaming.decodes - before <= 2)
    }

    @Test
    fun givesUpBetweenWindowsWhenAsked() {
        var asked = 0
        assertNull(StreamDecoder(Fake()).pass(AudioSource.Of(audio)) { ++asked > 2 })
    }

    @Test
    fun keptStretchesReadLikeTheTrimmedCopy() {
        var p = 0f
        val tracker = SpeechTracker { p }
        val second = FloatArray(rate) { it / rate.toFloat() }
        for (pattern in listOf(0f, 1f, 0f, 0f, 1f, 1f, 0f)) { p = pattern; tracker.add(second, second.size) }
        val all = FloatArray(7 * rate) { (it % rate) / rate.toFloat() }
        val kept = SpeechTracker.Kept(all, tracker.kept(all.size))
        val trimmed = tracker.speech(all, all.size)
        assertEquals(trimmed.size, kept.size)
        for (from in listOf(0, 1234, kept.size / 2, kept.size - 100)) {
            val out = FloatArray(minOf(5000, kept.size - from))
            kept.copy(from, out, out.size)
            assertArrayEquals(trimmed.copyOfRange(from, from + out.size), out, 0f)
        }
    }

    private class Events : VoiceSession.Events {
        val partials: MutableList<String> = Collections.synchronizedList(mutableListOf())
        var final: String? = null
        override fun state(state: State) {}
        override fun level(level: Float) {}
        override fun partial(text: String) { partials += text }
        override fun final(text: String, ended: Ended) { final = text }
        override fun error(problem: Problem) { final = "error $problem" }
    }

    /** Plays [audio] about twenty times faster than real time. */
    private class Paced(private val audio: FloatArray) : AudioInput {
        var at = 0
        override fun read(into: FloatArray): Int {
            if (at >= audio.size) return -1
            Thread.sleep(5)
            val n = minOf(into.size, audio.size - at)
            audio.copyInto(into, 0, at, at + n)
            at += n
            return n
        }
        override fun close() {}
    }

    @Test
    fun aSessionSendsTextAsItGoesAndEndsWithTheWholeClipText() {
        val events = Events()
        VoiceSession(Paced(audio), events, SpeechTracker { 1f }).run({ Fake() })
        assertEquals(Fake().transcribe(audio).text, events.final)
        assertTrue("${events.partials.size} partial texts", events.partials.size >= 3)
        // Each one starts like the final text, give or take the last words.
        for (partial in events.partials) assertTrue(events.final!!.startsWith(partial.split(" ").dropLast(2).joinToString(" ")))
    }

    @Test
    fun nothingIsDecodedBeforeSpeech() {
        val events = Events()
        val decodes = intArrayOf(0)
        val engine = object : WindowedSpeech by Fake(), SpeechEngine by Fake() {
            override fun decodeWindow(window: FloatArray, startMs: Long): List<WindowMerge.Token> { decodes[0]++; return emptyList() }
        }
        VoiceSession(Paced(FloatArray(3 * rate)), events, SpeechTracker { 0f }).run({ engine })
        assertEquals("", events.final)
        assertEquals(0, decodes[0])
        assertTrue(events.partials.isEmpty())
    }
}
