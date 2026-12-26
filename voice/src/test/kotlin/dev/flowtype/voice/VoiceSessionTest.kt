package dev.flowtype.voice

import dev.flowtype.voice.client.VoiceProtocol.Ended
import dev.flowtype.voice.client.VoiceProtocol.Problem
import dev.flowtype.voice.client.VoiceProtocol.State
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceSessionTest {
    /** The self-test's public recording, the same bytes the app ships. */
    private val clip = SelfTestCases.pcm(File("src/main/assets/voice/self_test.pcm").readBytes())

    /** Plays samples as fast as asked, then ends, or keeps giving silence when [endless]. */
    private class Samples(private val samples: FloatArray, private val endless: Boolean = false) : AudioInput {
        var at = 0
        var closed = false
        var silence = false
        override fun read(into: FloatArray): Int {
            if (at >= samples.size) return if (endless) into.size.also { into.fill(0f); at += it } else -1
            val count = minOf(into.size, samples.size - at)
            samples.copyInto(into, 0, at, at + count)
            at += count
            return count
        }
        override val silenced get() = silence
        override fun close() { closed = true }
    }

    /** Remembers what it was given and answers with how much it heard. */
    private class Engine : SpeechEngine {
        var heard: FloatArray? = null
        var closed = false
        override val runsOn = "test"
        override val notes = ""
        override fun transcribe(audio: FloatArray): Transcript {
            heard = audio.copyOf()
            return Transcript(" ${audio.size} samples ")
        }
        override fun close() { closed = true }
    }

    private class Events : VoiceSession.Events {
        val log = mutableListOf<String>()
        override fun state(state: State) { log += "state $state" }
        override fun level(level: Float) {}
        override fun final(text: String, ended: Ended) { log += "final $text $ended" }
        override fun error(problem: Problem) { log += "error $problem" }
    }

    /** Every frame is speech, so the whole recording is transcribed. */
    private fun always() = SpeechTracker { 1f }

    @Test
    fun transcribesEverythingItHeard() {
        val engine = Engine()
        val events = Events()
        val input = Samples(clip)
        VoiceSession(input, events, always()).run({ engine })
        assertEquals(listOf("state LISTENING", "state TRANSCRIBING", "final ${clip.size} samples END_OF_CLIP"), events.log)
        assertArrayEquals(clip, engine.heard, 0f)
        assertTrue(input.closed)
    }

    @Test
    fun stopsWhenAsked() {
        val events = Events()
        val input = Samples(FloatArray(0), endless = true)
        val session = VoiceSession(input, events, always(), check = { if (input.at >= 3 * VoiceSession.CHUNK) Ended.LOCKED else null })
        session.run({ Engine() })
        assertEquals("final ${3 * VoiceSession.CHUNK} samples LOCKED", events.log.last())
    }

    /** The owner's recording, 2026-12-25: "smell" became "sm" when the key was let go on the word. */
    @Test
    fun theLastWordIsHeardOutAfterStopping() {
        fun stopped(speech: (Int) -> Boolean, cancel: Boolean = false): Pair<List<String>, Int> {
            val events = Events()
            lateinit var session: VoiceSession
            var frame = 0
            val input = Samples(FloatArray(0), endless = true)
            session = VoiceSession(input, events, SpeechTracker { if (speech(frame++ * SileroVad.FRAME)) 1f else 0f }, check = {
                if (input.at >= 10 * VoiceSession.CHUNK) { session.stop(); if (cancel) session.cancel() }
                null
            })
            session.run({ Engine() })
            assertTrue(input.closed)
            return events.log to input.at
        }
        val (still, heard) = stopped({ true })
        assertEquals("still speaking", 10 * VoiceSession.CHUNK + VoiceSession.TAIL, heard)
        assertEquals("final $heard samples STOPPED", still.last())
        assertEquals("long quiet: at once", 10 * VoiceSession.CHUNK, stopped({ it < 3 * VoiceSession.CHUNK }).second)
        assertEquals("cancelled: at once", 10 * VoiceSession.CHUNK, stopped({ true }, cancel = true).second)
    }

    @Test
    fun cancellingReportsNothing() {
        val events = Events()
        lateinit var session: VoiceSession
        val input = Samples(FloatArray(0), endless = true)
        session = VoiceSession(input, events, always(), check = { session.cancel(); null })
        session.run({ Engine() })
        assertEquals(listOf("state LISTENING"), events.log)
        assertTrue(input.closed)
    }

    @Test
    fun aBriefSilencingIsFineALongOneEndsIt() {
        val events = Events()
        val input = Samples(FloatArray(0), endless = true)
        val chunks = VoiceSession.SILENCED_SAMPLES / VoiceSession.CHUNK
        val session = VoiceSession(input, events, always(), check = {
            input.silence = input.at in (5 * VoiceSession.CHUNK)..(8 * VoiceSession.CHUNK) || input.at > 20 * VoiceSession.CHUNK
            null
        })
        session.run({ Engine() })
        // Noticed on the read after it begins, at 22 chunks.
        assertEquals("final ${(22 + chunks) * VoiceSession.CHUNK} samples SILENCED", events.log.last())
    }

    @Test
    fun hasALongestLength() {
        val events = Events()
        VoiceSession(Samples(FloatArray(0), endless = true), events, always(), maxSamples = 10 * VoiceSession.CHUNK).run({ Engine() })
        assertEquals("final ${10 * VoiceSession.CHUNK} samples TOO_LONG", events.log.last())
    }

    @Test
    fun noModelsEndsTheSessionAtOnce() {
        val events = Events()
        val input = Samples(FloatArray(0), endless = true)
        VoiceSession(input, events, always()).run({ throw NoModels() })
        assertEquals("error NO_MODELS", events.log.last())
        assertTrue(input.closed)
    }

    @Test
    fun aModelThatFailsIsReported() {
        val events = Events()
        VoiceSession(Samples(clip), events, always()).run({ object : SpeechEngine by Engine() {
            override fun transcribe(audio: FloatArray): Transcript = error("broken")
        } })
        assertEquals("error MODEL_FAILED", events.log.last())
    }

    @Test
    fun aBrokenMicrophoneIsReported() {
        val events = Events()
        val input = object : AudioInput {
            override fun read(into: FloatArray): Int = error("gone")
            override fun close() {}
        }
        VoiceSession(input, events, always()).run({ Engine() })
        assertEquals("error MICROPHONE_FAILED", events.log.last())
    }

    @Test
    fun givesTheModelBackOnceDone() {
        val released = CountDownLatch(1)
        VoiceSession(Samples(clip), Events(), always()).run({ Engine() }, done = { released.countDown() })
        assertTrue(released.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun levelGoesFromSilenceToLoud() {
        assertEquals(0f, VoiceSession.level(FloatArray(100), 100), 0f)
        assertEquals(1f, VoiceSession.level(FloatArray(100) { 1f }, 100), 0.001f)
        assertEquals(0.5f, VoiceSession.level(FloatArray(100) { 0.001f * 31.62f }, 100), 0.01f)
    }

    @Test
    fun warmKeepsTheModelForAWhile() {
        var loads = 0
        var closes = 0
        var freed = 0
        val pending = mutableListOf<() -> Unit>()
        val warm = Warm(120_000, load = { loads++; AutoCloseable { closes++ } }, schedule = { _, action ->
            pending += action
            ({ pending.remove(action); Unit })
        }, freed = { freed++ })
        warm.get()
        warm.release()
        warm.get()
        assertEquals("a second session reuses it", 1, loads)
        assertTrue("and calls off the unload", pending.isEmpty())
        warm.release()
        assertEquals("not while in use", 0, freed)
        pending.single()()
        assertEquals(1, closes)
        assertFalse(warm.loaded)
        assertEquals("the service hears of it, to stop itself", 1, freed)
        warm.close()
        assertEquals("an explicit close is not an idle unload", 1, freed)
        warm.get()
        assertEquals(2, loads)
    }

    @Test
    fun warmDoesNotKeepAFailedLoad() {
        val warm = Warm<AutoCloseable>(1, load = { throw NoModels() }, schedule = { _, _ -> {} })
        repeat(2) { runCatching { warm.get() } }
        assertFalse(warm.loaded)
    }

    @Test
    fun anUnusedModelMakesRoomForAnother() {
        var closed = 0
        val warm = Warm(1_000, load = { AutoCloseable { closed++ } }, schedule = { _, _ -> {} })
        warm.closeIfUnused()
        warm.get()
        warm.closeIfUnused()
        assertEquals("someone is using it", 0, closed)
        assertTrue(warm.loaded)
        warm.release()
        warm.closeIfUnused()
        assertEquals(1, closed)
        assertFalse(warm.loaded)
    }

    /** Phase 11: the models stay loaded for ten minutes, but not when the phone needs the memory. */
    @Test
    fun anIdleModelIsFreedEarlyWhenThePhoneIsShortOfMemory() {
        var closes = 0
        var freed = 0
        var short = false
        val pending = mutableListOf<Pair<Long, () -> Unit>>()
        fun warm() = Warm(600_000, load = { AutoCloseable { closes++ } }, schedule = { delay, action ->
            val entry = delay to action
            pending += entry
            ({ pending.remove(entry); Unit })
        }, freed = { freed++ }, checkMs = 30_000, short = { short })
        val one = warm()
        one.get()
        one.release()
        repeat(3) {
            assertEquals(30_000L, pending.single().first)
            pending.removeAt(0).second()
            assertTrue("memory is fine", one.loaded)
        }
        short = true
        pending.removeAt(0).second()
        assertFalse(one.loaded)
        assertEquals(1, freed)
        assertTrue(pending.isEmpty())

        short = false
        val two = warm()
        two.get()
        two.release()
        var ticks = 0
        while (pending.isNotEmpty()) { ticks++; pending.removeAt(0).second() }
        assertEquals("ten minutes in all", 20, ticks)
        assertFalse(two.loaded)
        // A dictation in between starts the ten minutes again.
        two.get()
        two.release()
        pending.removeAt(0).second()
        two.get()
        assertTrue(pending.isEmpty())
        two.release()
        ticks = 0
        while (pending.isNotEmpty()) { ticks++; pending.removeAt(0).second() }
        assertEquals(20, ticks)
    }

    @Test
    fun shortOfMemoryIsWhatAndroidCallsLowOrTwiceItsMark() {
        val mb = 1024L * 1024
        assertFalse(VoiceSessionService.shortOfMemory(3600 * mb, 400 * mb, false))
        assertTrue(VoiceSessionService.shortOfMemory(700 * mb, 400 * mb, false))
        assertTrue(VoiceSessionService.shortOfMemory(3600 * mb, 400 * mb, true))
        assertEquals(10 * 60_000L, VoiceSessionService.IDLE_MS)
    }
}
