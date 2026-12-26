package dev.flowtype.ime;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SpaceCursorTest {
    /** One pixel per dp keeps the numbers readable. */
    private final SpaceCursor c = new SpaceCursor(1f);

    @Test
    public void tapIsLeftToTheKeyboard() {
        c.onDownOnSpace(100, 50);
        c.onMove(103, 52);
        assertFalse(c.isActive());
        assertFalse(c.onUp());
    }

    @Test
    public void sidewaysDragStartsASwipeWithoutJumping() {
        c.onDownOnSpace(100, 50);
        assertArrayEquals(new int[] {0, 0}, c.onMove(113, 52));
        assertTrue(c.isActive());
        // One character per 10 dp from where the swipe started.
        assertArrayEquals(new int[] {0, 0}, c.onMove(122, 52));
        assertArrayEquals(new int[] {1, 0}, c.onMove(123, 52));
        assertArrayEquals(new int[] {2, 0}, c.onMove(145, 52));
        assertArrayEquals(new int[] {-4, 0}, c.onMove(103, 52));
        assertTrue(c.onUp());
        assertFalse(c.isActive());
    }

    @Test
    public void swipeIgnoresUpAndDown() {
        c.onDownOnSpace(100, 50);
        c.onMove(115, 50);
        assertArrayEquals(new int[] {0, 0}, c.onMove(115, 150));
    }

    @Test
    public void upwardDragIsAnOrdinarySlide() {
        c.onDownOnSpace(100, 50);
        c.onMove(104, 30);
        assertFalse(c.isActive());
        assertFalse(c.isArmed());
        // Later sideways moves don't start a swipe either.
        c.onMove(200, 30);
        assertFalse(c.isActive());
        assertFalse(c.onUp());
    }

    @Test
    public void holdStartsTheTrackpadThatMovesLinesToo() {
        c.onDownOnSpace(100, 50);
        c.onMove(102, 51);
        assertTrue(c.onLongPress());
        assertTrue(c.isTrackpad());
        assertArrayEquals(new int[] {2, 0}, c.onMove(102 + 18, 51));
        assertArrayEquals(new int[] {0, -1}, c.onMove(120, 51 - 24));
        assertArrayEquals(new int[] {-1, 2}, c.onMove(111, 27 + 48));
        assertTrue(c.onUp());
    }

    @Test
    public void noTrackpadOnceASwipeStartedOrAfterAnUpwardSlide() {
        c.onDownOnSpace(100, 50);
        c.onMove(120, 50);
        assertFalse(c.onLongPress());
        assertEquals(SpaceCursor.State.SWIPE, c.state());
        c.onUp();
        c.onDownOnSpace(100, 50);
        c.onMove(100, 20);
        assertFalse(c.onLongPress());
    }

    @Test
    public void resetForgetsEverything() {
        c.onDownOnSpace(100, 50);
        c.onMove(130, 50);
        c.reset();
        assertFalse(c.onUp());
        assertArrayEquals(new int[] {0, 0}, c.onMove(300, 50));
    }

    @Test
    public void stepsRoundTowardsZero() {
        assertEquals(1, SpaceCursor.steps(19.9f, 10));
        assertEquals(-1, SpaceCursor.steps(-19.9f, 10));
        assertEquals(0, SpaceCursor.steps(-9.9f, 10));
    }

    @Test
    public void stepsScaleWithDensity() {
        SpaceCursor dense = new SpaceCursor(2.625f);
        dense.onDownOnSpace(0, 0);
        dense.onMove(40, 0);
        // 10 dp at 2.625 px/dp is 26.25 px a character.
        assertArrayEquals(new int[] {2, 0}, dense.onMove(40 + 53, 0));
    }

    @Test
    public void linesMoveWhileThereIsTextThatWay() {
        // Wrapped text has no line breaks, but still lines to move through.
        assertTrue(SpaceCursor.canMoveLine(-1, true, false));
        assertTrue(SpaceCursor.canMoveLine(1, false, true));
    }

    @Test
    public void noLineMovePastTheStartOrEnd() {
        assertFalse(SpaceCursor.canMoveLine(-1, false, true));
        assertFalse(SpaceCursor.canMoveLine(1, true, false));
        assertFalse(SpaceCursor.canMoveLine(0, true, true));
    }

    @Test
    public void sidewaysMovesStopAtTheEndsOfTheText() {
        assertEquals(0, SpaceCursor.charsThatFit(-1, "", "abc"));
        assertEquals(-2, SpaceCursor.charsThatFit(-5, "ab", "c"));
        assertEquals(1, SpaceCursor.charsThatFit(4, "ab", "c"));
        assertEquals(0, SpaceCursor.charsThatFit(3, "abc", ""));
        assertEquals(3, SpaceCursor.charsThatFit(3, "abc", "defg"));
        assertEquals(0, SpaceCursor.charsThatFit(-1, null, "x"));
    }
}
