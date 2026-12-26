package dev.flowtype.ime;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TranslatorCloseTest {
    private final TranslatorClose mClose = new TranslatorClose();

    /** A press on the X, as the bar does it. Returns whether it closed. */
    private boolean press(final String text) {
        if (TranslatorClose.closes(text)) return true;
        mClose.onText(text); // the word being typed is finished
        mClose.onText("");
        mClose.onCleared();
        mClose.onText("");
        return false;
    }

    @Test
    public void theFirstPressClearsAndTheSecondCloses() {
        mClose.onText("hello");
        assertFalse(mClose.isRed());
        assertFalse("clears", press("hello"));
        assertTrue(mClose.isRed());
        assertTrue("closes", press(""));
    }

    @Test
    public void typingTurnsItGreyAndTheNextPressClearsAgain() {
        press("hello");
        mClose.onText("h");
        assertFalse(mClose.isRed());
        assertFalse("clears", press("h"));
        assertTrue(mClose.isRed());
    }

    @Test
    public void deletingTheTextByHandDoesNotTurnItRed() {
        mClose.onText("h");
        mClose.onText("");
        assertFalse(mClose.isRed());
    }

    @Test
    public void withNothingToClearOnePressCloses() {
        assertTrue(press(""));
        assertFalse(mClose.isRed());
    }

    @Test
    public void itOpensGrey() {
        press("hello");
        mClose.reset();
        assertFalse(mClose.isRed());
    }
}
