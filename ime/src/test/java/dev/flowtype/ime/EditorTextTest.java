package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public class EditorTextTest {
    @Test
    public void keepsTheEditorsTextWhenItAgrees() {
        final CharSequence editor = "is thus norna";
        assertSame(editor, EditorText.currentBeforeCursor(editor, "is thus norna"));
    }

    @Test
    public void staleEditorTextAfterADeleteGivesOurs() {
        // Compose reports the text from before the batch deleted the "l".
        assertEquals("is thus norna", EditorText.currentBeforeCursor("is thus nornal", "is thus norna"));
    }

    @Test
    public void staleEditorTextAfterACommitGivesOurs() {
        assertEquals("is thus nornal", EditorText.currentBeforeCursor("is thus ", "is thus nornal"));
    }

    @Test
    public void comparesOnlyTheOverlapWhenOursIsShorter() {
        final CharSequence editor = "A long message. is thus norna";
        assertSame(editor, EditorText.currentBeforeCursor(editor, "thus norna"));
    }

    @Test
    public void comparesOnlyTheOverlapWhenTheEditorsIsShorter() {
        final CharSequence editor = "thus norna";
        assertSame(editor, EditorText.currentBeforeCursor(editor, "A long message. is thus norna"));
    }

    @Test
    public void withNoCopyOfOurOwnTheEditorWins() {
        final CharSequence editor = "anything";
        assertSame(editor, EditorText.currentBeforeCursor(editor, ""));
    }
}
