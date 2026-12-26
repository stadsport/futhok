package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class CursorCloseUpTest {
    @Test
    public void shortTextShowsWholeWithBothEnds() {
        CursorCloseUp c = CursorCloseUp.of("Testing the spacebar cur", "sor control");
        assertEquals("Testing the spacebar cur", c.before);
        assertEquals("sor control", c.after);
        assertTrue(c.atStart);
        assertTrue(c.atEnd);
    }

    @Test
    public void wordAroundTheCursor() {
        CursorCloseUp c = CursorCloseUp.of("Testing the spacebar cur", "sor control");
        assertEquals("cur", c.wordBefore());
        assertEquals("sor", c.wordAfter());
        assertTrue(c.hasWord());
    }

    @Test
    public void wordTouchingTheCursorFromOneSide() {
        CursorCloseUp c = CursorCloseUp.of("the end", " of it");
        assertEquals("end", c.wordBefore());
        assertEquals("", c.wordAfter());
        CursorCloseUp d = CursorCloseUp.of("between ", " spaces");
        assertFalse(d.hasWord());
    }

    @Test
    public void apostrophesStayInTheWord() {
        CursorCloseUp c = CursorCloseUp.of("it's don", "\u2019t");
        assertEquals("don", c.wordBefore());
        assertEquals("\u2019t", c.wordAfter());
    }

    @Test
    public void longTextIsTrimmedAroundTheCursor() {
        String longBefore = "a".repeat(30) + " " + "b".repeat(30);
        String longAfter = "c".repeat(60);
        CursorCloseUp c = CursorCloseUp.of(longBefore, longAfter);
        assertEquals(CursorCloseUp.CONTEXT_CHARS, c.before.length());
        assertTrue(c.before.endsWith("b".repeat(30)));
        assertEquals(CursorCloseUp.CONTEXT_CHARS, c.after.length());
        assertFalse(c.atStart);
        assertFalse(c.atEnd);
    }

    @Test
    public void lineBreaksShowAsArrowsAndControlsAsSpaces() {
        CursorCloseUp c = CursorCloseUp.of("one\ntwo\tx", "y\r\nz");
        assertEquals("one\u21B5two x", c.before);
        assertEquals("y \u21B5z", c.after);
    }

    @Test
    public void emojiAreNotCutInHalf() {
        String emoji = "\uD83D\uDE00"; // 😀, two chars
        // 39 letters then the emoji: trimming to 40 would start on its second half.
        String before = emoji + "x".repeat(39);
        CursorCloseUp c = CursorCloseUp.of("y" + before, "");
        assertFalse(Character.isLowSurrogate(c.before.charAt(0)));
        String after = "x".repeat(39) + emoji;
        CursorCloseUp d = CursorCloseUp.of("", after + "z");
        assertFalse(Character.isHighSurrogate(d.after.charAt(d.after.length() - 1)));
    }

    @Test
    public void nothingKnown() {
        CursorCloseUp c = CursorCloseUp.of(null, null);
        assertEquals("", c.before);
        assertEquals("", c.after);
        assertTrue(c.atStart && c.atEnd);
        assertFalse(c.hasWord());
    }
}
