package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.junit.Test;

public class ClipHistoryTest {
    private final ClipHistory mHistory = new ClipHistory();

    private void copy(String text, long at) {
        mHistory.copied(text, false, false, at);
    }

    @Test
    public void newestFirstAndEachTextOnce() {
        copy("one", 0);
        copy("two", 1);
        copy("one", 2);
        assertEquals(List.of("one", "two"), mHistory.texts(3));
    }

    @Test
    public void keepsTheLastTwenty() {
        for (int i = 0; i < 25; i++) copy("text " + i, i);
        List<String> texts = mHistory.texts(30);
        assertEquals(20, texts.size());
        assertEquals("text 24", texts.get(0));
        assertEquals("text 5", texts.get(19));
    }

    @Test
    public void forgetsAfterAnHour() {
        assertEquals(-1, mHistory.nextForgetIn(0));
        copy("old", 0);
        copy("new", 1000);
        assertEquals(ClipHistory.KEEP_MS - 1000, mHistory.nextForgetIn(1000));
        assertEquals(List.of("new", "old"), mHistory.texts(ClipHistory.KEEP_MS - 1));
        assertEquals(List.of("new"), mHistory.texts(ClipHistory.KEEP_MS));
        assertEquals(1000, mHistory.nextForgetIn(ClipHistory.KEEP_MS));
        assertEquals(List.of(), mHistory.texts(ClipHistory.KEEP_MS + 1000));
    }

    @Test
    public void copyingAgainStartsTheHourAgain() {
        copy("text", 0);
        copy("text", 1000);
        assertEquals(List.of("text"), mHistory.texts(ClipHistory.KEEP_MS));
    }

    @Test
    public void leavesOutWhatIsPrivate() {
        mHistory.copied("password", true, false, 0);
        mHistory.copied("from a private field", false, true, 0);
        mHistory.copied(null, false, false, 0); // a picture
        copy(" \n", 0);
        copy("x".repeat(ClipHistory.MAX_LENGTH + 1), 0);
        assertEquals(List.of(), mHistory.texts(0));
    }

    @Test
    public void anEmptiedClipboardTakesItsTextAlong() {
        copy("kept", 0);
        copy("unmarked password", 1);
        mHistory.clipboardEmptied();
        assertEquals(List.of("kept"), mHistory.texts(2));
        mHistory.clipboardEmptied();
        assertEquals(List.of("kept"), mHistory.texts(2));
        // What was on the clipboard was never kept, so nothing goes.
        mHistory.copied("marked password", true, false, 3);
        mHistory.clipboardEmptied();
        assertEquals(List.of("kept"), mHistory.texts(4));
    }

    @Test
    public void removesOneOrAll() {
        copy("one", 0);
        copy("two", 0);
        mHistory.remove("one");
        assertEquals(List.of("two"), mHistory.texts(0));
        mHistory.clear();
        assertEquals(List.of(), mHistory.texts(0));
    }
}
