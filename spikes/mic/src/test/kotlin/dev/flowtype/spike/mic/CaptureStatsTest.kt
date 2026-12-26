package dev.flowtype.spike.mic

import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureStatsTest {
    private val stats = CaptureStats(sampleRate = 16_000)
    private val silence = ShortArray(1_600)
    private val loud = ShortArray(1_600) { Short.MIN_VALUE }

    @Test fun fullScaleIsZeroDb() {
        stats.add(loud, loud.size, 0)
        assertEquals(0, stats.levelDb)
    }

    @Test fun silenceIsFloorLevelAndAccumulates() {
        repeat(3) { stats.add(silence, silence.size, it * 100L) }
        assertEquals(CaptureStats.SILENCE_DB, stats.levelDb)
        assertEquals(300, stats.longestZeroMs)
    }

    @Test fun soundEndsASilentRunButKeepsTheLongest() {
        repeat(3) { stats.add(silence, silence.size, 0) }
        stats.add(loud, loud.size, 0)
        stats.add(silence, silence.size, 0)
        assertEquals(300, stats.longestZeroMs)
    }

    @Test fun tracksLongestGapBetweenReads() {
        listOf(1_000L, 1_100L, 1_900L, 2_000L).forEach { stats.add(loud, loud.size, it) }
        assertEquals(800, stats.longestGapMs)
    }

    @Test fun ignoresEmptyReads() {
        stats.add(loud, 0, 0)
        assertEquals(0, stats.samples)
    }
}
