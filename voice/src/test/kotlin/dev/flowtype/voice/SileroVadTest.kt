package dev.flowtype.voice

import dev.flowtype.voice.client.VoiceProtocol.Ended
import dev.flowtype.voice.client.VoiceProtocol.Problem
import dev.flowtype.voice.client.VoiceProtocol.State
import java.io.File
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SileroVadTest {
    private val weights = SileroVad.Weights(File("src/main/assets/${SileroVad.ASSET}").readBytes())
    private val clip = SelfTestCases.pcm(File("src/main/assets/voice/self_test.pcm").readBytes())

    private fun probabilities(audio: FloatArray): List<Float> {
        val vad = SileroVad(weights)
        return (0..audio.size - SileroVad.FRAME step SileroVad.FRAME).map { vad.probability(audio.copyOfRange(it, it + SileroVad.FRAME)) }
    }

    @Test
    fun givesTheOfficialModelsAnswersFrameByFrame() {
        // The official model's probabilities on the same clip, from tools/vad/vad.py reference.
        val official = File("src/test/data/silero_self_test.txt").readLines().map { it.toFloat() }
        val mine = probabilities(clip)
        assertEquals(official.size, mine.size)
        val worst = official.indices.maxOf { abs(official[it] - mine[it]) }
        assertTrue("largest difference $worst", worst < 1e-4f)
        assertTrue(official.indices.all { (official[it] > 0.5f) == (mine[it] > 0.5f) })
    }

    private fun noise(seconds: Int, seed: Long): FloatArray {
        val random = Random(seed)
        var pink = 0.0
        return FloatArray(seconds * SpeechEngine.SAMPLE_RATE) {
            pink = 0.98 * pink + 0.02 * random.nextGaussian() * 10
            (0.05 * pink.coerceIn(-1.0, 1.0)).toFloat()
        }
    }

    private fun hum(seconds: Int) = FloatArray(seconds * SpeechEngine.SAMPLE_RATE) {
        (0.02 * sin(2 * PI * 60 * it / SpeechEngine.SAMPLE_RATE) + 0.01 * sin(2 * PI * 120 * it / SpeechEngine.SAMPLE_RATE)).toFloat()
    }

    @Test
    fun silenceAndNoiseAreNotSpeech() {
        for ((name, audio) in listOf("silence" to FloatArray(5 * SpeechEngine.SAMPLE_RATE), "noise" to noise(5, 1), "hum" to hum(5))) {
            val tracker = SpeechTracker(SileroVad(weights)::probability)
            tracker.add(audio, audio.size)
            assertTrue(name, !tracker.heardSpeech)
            assertEquals(name, 0, tracker.speech(audio, audio.size).size)
        }
    }

    private class Events : VoiceSession.Events {
        val log = mutableListOf<String>()
        override fun state(state: State) { log += "state $state" }
        override fun level(level: Float) {}
        override fun final(text: String, ended: Ended) { log += "final '$text' $ended" }
        override fun error(problem: Problem) { log += "error $problem" }
    }

    private class Play(private val audio: FloatArray, private val endless: Boolean = false) : AudioInput {
        var at = 0
        override fun read(into: FloatArray): Int {
            if (at >= audio.size && !endless) return -1
            for (i in into.indices) into[i] = if (at + i < audio.size) audio[at + i] else 0f
            val n = if (endless) into.size else minOf(into.size, audio.size - at)
            at += n
            return n
        }
        override fun close() {}
    }

    private class Heard : SpeechEngine {
        var audio: FloatArray? = null
        override val runsOn = "test"
        override val notes = ""
        override fun transcribe(audio: FloatArray) = Transcript("words").also { this.audio = audio.copyOf() }
        override fun close() {}
    }

    @Test
    fun silenceOrNoiseAloneGivesNoTextAndNeverRunsTheModel() {
        for (audio in listOf(FloatArray(4 * SpeechEngine.SAMPLE_RATE), noise(4, 2))) {
            val events = Events()
            val engine = Heard()
            VoiceSession(Play(audio), events, SpeechTracker(SileroVad(weights)::probability)).run({ engine })
            assertEquals("final '' END_OF_CLIP", events.log.last())
            assertNull(engine.audio)
        }
    }

    @Test
    fun longSilencesAreLeftOut() {
        val rate = SpeechEngine.SAMPLE_RATE
        val audio = FloatArray(4 * rate) + clip + FloatArray(6 * rate) + clip + FloatArray(4 * rate)
        val engine = Heard()
        VoiceSession(Play(audio), Events(), SpeechTracker(SileroVad(weights)::probability)).run({ engine })
        val heard = engine.audio!!.size
        // Both clips, with little more than the padding around them.
        assertTrue("heard $heard of ${audio.size}", heard >= 2 * clip.size - rate / 2 && heard <= 2 * clip.size + 2 * rate)
    }

    @Test
    fun stopsAfterThirtySecondsWithoutSpeech() {
        val events = Events()
        val input = Play(clip, endless = true)
        VoiceSession(input, events, SpeechTracker(SileroVad(weights)::probability)).run({ Heard() })
        assertEquals("final 'words' NO_SPEECH", events.log.last())
        val seconds = input.at.toFloat() / SpeechEngine.SAMPLE_RATE
        val clipSeconds = clip.size.toFloat() / SpeechEngine.SAMPLE_RATE
        assertTrue("stopped at $seconds s", seconds in (clipSeconds + 29.5f)..(clipSeconds + 31f))
    }

    @Test
    fun aClickIsNotSpeech() {
        var calls = 0
        val clicky = SpeechTracker { calls++; if (calls in 3..4) 0.9f else 0f }
        val audio = FloatArray(SpeechEngine.SAMPLE_RATE)
        clicky.add(audio, audio.size)
        assertTrue(!clicky.heardSpeech)
        assertEquals(0, clicky.speech(audio, audio.size).size)
    }

    @Test
    fun countsQuietTimeFromTheLastSpeech() {
        var p = 0.9f
        val tracker = SpeechTracker { p }
        val second = FloatArray(SpeechEngine.SAMPLE_RATE)
        tracker.add(second, second.size)
        assertEquals(0, tracker.quietSamples)
        p = 0f
        tracker.add(second, second.size)
        tracker.add(second, second.size)
        val quiet = tracker.quietSamples
        assertTrue("$quiet", abs(quiet - 2 * SpeechEngine.SAMPLE_RATE) <= 2 * SileroVad.FRAME)
    }
}
