package dev.flowtype.voice

import org.junit.Assert.assertEquals
import org.junit.Test
import dev.flowtype.voice.WindowMerge.Token

class WindowMergeTest {
    // Ids below 100 start a word; 100 and up continue one.
    private val wordStart = { id: Int -> id < 100 }

    /** A window that heard one-piece words at [times]. */
    private fun heard(start: Long, vararg times: Long) = WindowMerge.Heard(start, times.mapIndexed { i, t -> Token(i + 1, t) }, wordStart)

    @Test fun windowStarts() {
        assertEquals(listOf(0L), WindowMerge.starts(4_000, 5_000, 3_000))
        assertEquals(listOf(0L, 3_000L), WindowMerge.starts(7_000, 5_000, 3_000))
        assertEquals(listOf(0L, 3_000L, 6_000L), WindowMerge.starts(10_500, 5_000, 3_000))
    }

    @Test fun overlapIsCountedOnce() {
        // Windows 0-5 s and 3-8 s; the cut is at 4 s.
        val a = listOf(Token(1, 500), Token(2, 2_000), Token(3, 3_500), Token(4, 4_200), Token(104, 4_300))
        val b = listOf(Token(103, 3_100), Token(3, 3_520), Token(4, 4_180), Token(104, 4_300), Token(5, 6_000))
        assertEquals(listOf(1, 2, 3, 4, 104, 5), WindowMerge.merge(listOf(a, b), listOf(0, 3_000), 5_000, wordStart))
    }

    @Test fun wordPiecesStayWithTheirWord() {
        val a = listOf(Token(1, 3_900), Token(101, 4_100))
        val b = listOf(Token(1, 3_950), Token(101, 4_050), Token(2, 4_500))
        assertEquals(listOf(1, 101, 2), WindowMerge.merge(listOf(a, b), listOf(0, 3_000), 5_000, wordStart))
    }

    @Test fun emptyWindowIsCoveredByItsNeighbours() {
        // Windows at 0, 2.5 and 5 s; the middle one heard nothing.
        val a = listOf(Token(1, 1_000), Token(2, 4_000))
        val c = listOf(Token(2, 4_010), Token(3, 6_000))
        assertEquals(listOf(1, 2, 3), WindowMerge.merge(listOf(a, emptyList(), c), listOf(0, 2_500, 5_000), 5_000, wordStart))
    }

    @Test fun wordRepeatedAcrossTheSeamIsKeptOnce() {
        // Cut at 4 s: "he" heard at 3.95 s in one window and 4.05 s in the next.
        val a = listOf(Token(1, 1_000), Token(7, 3_950))
        val b = listOf(Token(7, 4_050), Token(8, 4_500))
        assertEquals(listOf(1, 7, 8), WindowMerge.merge(listOf(a, b), listOf(0, 3_000), 5_000, wordStart))
    }

    @Test fun realRepeatsFarApartStay() {
        val a = listOf(Token(7, 3_000))
        val b = listOf(Token(7, 4_600))
        assertEquals(listOf(7, 7), WindowMerge.merge(listOf(a, b), listOf(0, 3_000), 5_000, wordStart))
    }

    @Test fun phraseRepeatedAcrossTheSeamIsKeptOnce() {
        val a = listOf(Token(1, 1_000), Token(7, 3_700), Token(8, 3_900))
        val b = listOf(Token(7, 3_750), Token(8, 4_020), Token(9, 4_400))
        assertEquals(listOf(1, 7, 8, 9), WindowMerge.merge(listOf(a, b), listOf(0, 3_000), 5_000, wordStart))
    }

    @Test fun phraseOneWindowSkippedIsTakenFromTheNext() {
        // Windows 0-5 s and 2.5-7.5 s, middle 3.75 s. The first goes quiet after 2.6 s, though the
        // second heard words at 3.0, 3.4 and 3.8 s.
        val a = listOf(Token(1, 1_000), Token(2, 2_600), Token(6, 4_800))
        val b = listOf(Token(2, 2_650), Token(3, 3_000), Token(4, 3_400), Token(5, 3_800), Token(6, 4_820))
        assertEquals(listOf(1, 2, 3, 4, 5, 6), WindowMerge.merge(listOf(a, b), listOf(0, 2_500), 5_000, wordStart))
    }

    @Test fun phraseTheNextWindowSkippedIsKeptFromTheFirst() {
        // The second window hears nothing from 2.6 s to its end at 7.5 s; the first heard 4.0-4.6 s.
        val a = listOf(Token(1, 1_000), Token(2, 2_600), Token(3, 4_000), Token(4, 4_300), Token(5, 4_600))
        val b = listOf(Token(2, 2_620))
        val c = listOf(Token(6, 6_000))
        assertEquals(listOf(1, 2, 3, 4, 5, 6), WindowMerge.merge(listOf(a, b, c), listOf(0, 2_500, 5_000), 5_000, wordStart))
    }

    @Test fun aPauseBothWindowsHeardKeepsTheMiddleSeam() {
        assertEquals(3_750L, WindowMerge.seam(heard(0, 1_000L, 2_600L, 5_000L), heard(2_500, 2_620L, 5_010L), 5_000))
    }

    @Test fun oneStrayWordDoesNotMoveTheSeam() {
        assertEquals(3_750L, WindowMerge.seam(heard(0, 1_000L, 2_600L, 4_900L), heard(2_500, 2_620L, 3_500L, 4_910L), 5_000))
    }

    // The four below are what went wrong with a phone number the owner dictated (Phase 11), with
    // other numbers: 1-9 stand for the digits said as words, 20 for a number written in digits
    // (pieces 120-129 are its digits, 150 its hyphen), 30 and up for other words.

    @Test fun aWordTheDecoderStuckOnIsOneWord() {
        // A word of two pieces, 4 and 104. Five times in one 80 ms, and once more a frame later: said once.
        val stuck = (1..5).flatMap { listOf(Token(4, 2_000), Token(104, 2_000)) }
        val a = listOf(Token(30, 1_000), Token(4, 1_800), Token(104, 1_880)) + stuck +
            listOf(Token(4, 2_080), Token(104, 2_160), Token(4, 2_320), Token(104, 2_400), Token(9, 2_600))
        assertEquals(listOf(30, 4, 104, 4, 104, 4, 104, 9), WindowMerge.merge(listOf(a), listOf(0), 5_000, wordStart))
    }

    @Test fun aWordSaidTwiceQuicklyIsNotStuck() {
        val a = listOf(Token(4, 2_000), Token(104, 2_000), Token(4, 2_000), Token(104, 2_080), Token(4, 2_240), Token(104, 2_320))
        assertEquals(a.map { it.id }, WindowMerge.merge(listOf(a), listOf(0), 5_000, wordStart))
    }

    @Test fun aWordReallySaidTwiceAtTheSeamStaysTwice() {
        // "eight two two six" (9, 1, 1, 7), middle seam at 3.75 s between the two "two"s, which are 180 ms apart.
        val a = listOf(Token(30, 1_000), Token(9, 3_400), Token(1, 3_600), Token(1, 3_760), Token(7, 3_920))
        val b = listOf(Token(9, 3_440), Token(1, 3_620), Token(1, 3_780), Token(7, 3_960), Token(31, 4_400))
        assertEquals(listOf(30, 9, 1, 1, 7, 31), WindowMerge.merge(listOf(a, b), listOf(0, 2_500), 5_000, wordStart))
    }

    @Test fun repeatedWordsAreLinedUpByOrderAndTime() {
        // "five five five eight" (4, 4, 4, 9): the later window starts inside it and heard only the last two
        // "five"s, each 90 ms later than the earlier window did.
        val a = listOf(Token(30, 1_000), Token(4, 3_300), Token(4, 3_500), Token(4, 3_700), Token(9, 3_900))
        val b = listOf(Token(4, 3_590), Token(4, 3_790), Token(9, 3_990), Token(31, 4_400))
        assertEquals(listOf(30, 4, 4, 4, 9, 31), WindowMerge.merge(listOf(a, b), listOf(0, 2_500), 5_000, wordStart))
    }

    @Test fun aNumberInDigitsInOneWindowAndWordsInTheNextIsWrittenOnce() {
        val mark = { id: Int -> id == 150 }
        // The earlier window wrote "20 12-345" as one word over 2.6-4.4 s, where the later one
        // wrote "one two three four five". The later window was listening well before it began.
        val digits = listOf(Token(20, 2_600), Token(121, 2_700), Token(122, 3_000), Token(150, 3_300), Token(123, 3_500), Token(124, 3_900), Token(125, 4_400))
        val a = listOf(Token(30, 1_000), Token(31, 2_200)) + digits
        val b = listOf(Token(31, 2_230), Token(1, 2_720), Token(2, 3_020), Token(3, 3_520), Token(4, 3_910), Token(5, 4_420), Token(32, 5_000))
        assertEquals(listOf(30, 31, 1, 2, 3, 4, 5, 32), WindowMerge.merge(listOf(a, b), listOf(0, 1_500), 5_000, wordStart, mark))
        // Here the later window starts inside the number: the earlier one's digits stay, whole,
        // and the later window gives none of that stretch.
        val late = listOf(Token(3, 3_520), Token(4, 3_910), Token(5, 4_420), Token(32, 5_000))
        assertEquals(listOf(30, 31) + digits.map { it.id } + 32, WindowMerge.merge(listOf(a, late), listOf(0, 2_500), 5_000, wordStart, mark))
    }

    @Test fun aLongWordIsNotASilence() {
        // The earlier window's number runs 2.6-4.4 s with no new word: that is not "went quiet",
        // so the later window's words inside it do not fill it in.
        val a = WindowMerge.Heard(0, listOf(Token(30, 2_000), Token(20, 2_600), Token(121, 3_200), Token(122, 3_800), Token(123, 4_400)), wordStart)
        val b = WindowMerge.Heard(2_500, listOf(Token(1, 2_800), Token(2, 3_300), Token(3, 3_900), Token(4, 4_500), Token(32, 5_200)), wordStart)
        assertEquals(4_500L, WindowMerge.seam(a, b, 5_000))
    }
}
