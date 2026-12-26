package dev.flowtype.ime;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** What a screen reader gets from the translator (docs/ACCESSIBILITY.md). */
public class TranslatorSpokenTest {
    @Test
    public void theTranslationIsReadOnceTypingHasStopped() {
        assertTrue(TranslatorBar.SAY_AFTER_MS > TranslatorRequests.PAUSE_MS);
        assertEquals("a quick answer waits", TranslatorBar.SAY_AFTER_MS - 700, TranslatorBar.sayIn(1_000, 1_700));
        assertEquals("a slow one doesn't", 0, TranslatorBar.sayIn(1_000, 9_000));
    }

    @Test
    public void findsWhatWasTypedOrDeleted() {
        assertArrayEquals("a letter", new int[] { 2, 0, 1 }, TranslatorBar.changed("ca", "cat"));
        assertArrayEquals("autocorrect", new int[] { 1, 2, 3 }, TranslatorBar.changed("teh", "the "));
        assertArrayEquals("backspace", new int[] { 2, 1, 0 }, TranslatorBar.changed("cat", "ca"));
        assertArrayEquals("in the middle", new int[] { 1, 0, 1 }, TranslatorBar.changed("ct", "cat"));
        assertArrayEquals("a double letter", new int[] { 2, 0, 1 }, TranslatorBar.changed("aa", "aaa"));
        assertArrayEquals("emptied", new int[] { 0, 3, 0 }, TranslatorBar.changed("cat", ""));
        assertArrayEquals("the same", new int[] { 3, 0, 0 }, TranslatorBar.changed("cat", "cat"));
    }
}
