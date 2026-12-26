package dev.flowtype.ime;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ClipboardPanelTest {
    @Test
    public void aThirdOfTheWidthOrAThrowDeletes() {
        assertTrue(ClipboardPanel.goesAway(400, 0, 1000, 800));
        assertTrue(ClipboardPanel.goesAway(-400, 0, 1000, 800));
        assertFalse(ClipboardPanel.goesAway(300, 0, 1000, 800));
        assertTrue(ClipboardPanel.goesAway(100, 900, 1000, 800));
        // Thrown back towards its place: it stays.
        assertFalse(ClipboardPanel.goesAway(100, -900, 1000, 800));
    }
}
