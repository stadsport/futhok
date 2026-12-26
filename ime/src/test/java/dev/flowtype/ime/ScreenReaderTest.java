package dev.flowtype.ime;

import static org.junit.Assert.assertFalse;

import org.junit.Test;

public class ScreenReaderTest {
    /** Setup's last step asked before the keyboard had ever started, and crashed. */
    @Test
    public void canBeAskedBeforeTheKeyboardHasStarted() {
        assertFalse(ScreenReader.isOn());
    }
}
