package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.view.KeyEvent;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** The translator's box answers LatinIME as an app's text field does. */
public class TranslatorBoxTest {
    private final List<String> mReports = new ArrayList<>();
    private final TranslatorBox mBox = new TranslatorBox((box, textChanged, oldStart, oldEnd) ->
            mReports.add((textChanged ? "text " : "cursor ") + oldStart + "-" + oldEnd + " > "
                    + box.selectionStart() + "-" + box.selectionEnd()));

    /** The text with | at the cursor, or [ ] around a selection, and _ around the word being typed. */
    private String state() {
        final StringBuilder out = new StringBuilder();
        final String text = mBox.text();
        for (int i = 0; i <= text.length(); i++) {
            if (i == mBox.composingStart() || i == mBox.composingEnd()) out.append('_');
            if (mBox.selectionStart() == mBox.selectionEnd()) {
                if (i == mBox.selectionStart()) out.append('|');
            } else if (i == mBox.selectionStart()) {
                out.append('[');
            } else if (i == mBox.selectionEnd()) {
                out.append(']');
            }
            if (i < text.length()) out.append(text.charAt(i));
        }
        return out.toString();
    }

    @Test
    public void aWordGrowsAndIsCorrected() {
        mBox.setComposingText("t", 1);
        mBox.setComposingText("te", 1);
        mBox.setComposingText("teh", 1);
        assertEquals("_teh_|", state());
        mBox.commitText("the", 1);
        mBox.commitText(" ", 1);
        assertEquals("the |", state());
    }

    @Test
    public void aBatchIsReportedOnceAtItsEnd() {
        mBox.setText("hello ");
        mReports.clear();
        mBox.beginBatchEdit();
        mBox.beginBatchEdit();
        mBox.setComposingText("w", 1);
        mBox.commitText("world", 1);
        mBox.endBatchEdit();
        assertEquals(0, mReports.size());
        mBox.endBatchEdit();
        assertEquals(List.of("text 6-6 > 11-11"), mReports);
        mBox.beginBatchEdit();
        mBox.endBatchEdit();
        assertEquals("nothing changed", 1, mReports.size());
        mBox.setSelection(2, 2);
        assertEquals("cursor 11-11 > 2-2", mReports.get(1));
    }

    @Test
    public void aWordIsTakenUpAgain() {
        mBox.setText("one two three");
        mBox.setSelection(5, 5);
        mBox.setComposingRegion(4, 7);
        assertEquals("one _t|wo_ three", state());
        mBox.setComposingText("too", 1);
        assertEquals("one _too_| three", state());
        mBox.finishComposingText();
        assertEquals("one too| three", state());
        mBox.setComposingRegion(3, 3);
        assertEquals("one too| three", state());
    }

    @Test
    public void typingReplacesASelection() {
        mBox.setText("one two three");
        mBox.setSelection(4, 7);
        assertEquals("one [two] three", state());
        assertEquals("two", mBox.getSelectedText(0));
        assertEquals("one ", mBox.getTextBeforeCursor(50, 0));
        assertEquals(" three", mBox.getTextAfterCursor(Integer.MAX_VALUE, 0));
        mBox.commitText("2", 1);
        assertEquals("one 2| three", state());
        assertNull(mBox.getSelectedText(0));
    }

    @Test
    public void backspaceTakesWhatIsBeforeTheCursor() {
        mBox.setText("one two");
        mBox.deleteSurroundingText(1, 0);
        assertEquals("one tw|", state());
        mBox.deleteSurroundingText(100, 0);
        assertEquals("|", state());
        mBox.deleteSurroundingText(1, 1);
        assertEquals("|", state());
    }

    @Test
    public void deletingSparesTheWordBeingTyped() {
        mBox.setText("one two three");
        mBox.setSelection(5, 5);
        mBox.setComposingRegion(4, 7);
        mBox.deleteSurroundingText(1, 1);
        assertEquals("one_t|wo_three", state());
    }

    @Test
    public void emojiAreNeverCutInHalf() {
        mBox.setText("a😀b");
        mBox.key(KeyEvent.KEYCODE_DPAD_LEFT);
        mBox.key(KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals("a|😀b", state());
        mBox.key(KeyEvent.KEYCODE_DPAD_RIGHT);
        mBox.key(KeyEvent.KEYCODE_DEL);
        assertEquals("a|b", state());
        mBox.setText("a😀b😀");
        mBox.setSelection(3, 3);
        mBox.deleteSurroundingTextInCodePoints(1, 2);
        assertEquals("a|", state());
    }

    @Test
    public void arrowsStopAtTheEndsAndLeaveASelection() {
        mBox.setText("ab");
        mBox.key(KeyEvent.KEYCODE_DPAD_RIGHT);
        assertEquals("ab|", state());
        mBox.setSelection(0, 2);
        mBox.key(KeyEvent.KEYCODE_DPAD_LEFT);
        mBox.key(KeyEvent.KEYCODE_DPAD_LEFT);
        assertEquals("|ab", state());
        mBox.key(KeyEvent.KEYCODE_DPAD_DOWN);
        assertEquals("ab|", state());
        mBox.setLines((offset, up) -> up ? 1 : 2);
        mBox.key(KeyEvent.KEYCODE_DPAD_UP);
        assertEquals("a|b", state());
    }

    @Test
    public void digitsAndEnterComeAsKeysToo() {
        mBox.key(KeyEvent.KEYCODE_4);
        mBox.key(KeyEvent.KEYCODE_ENTER);
        assertEquals("4\n|", state());
    }

    @Test
    public void insertedTextIsKeptApartFromTheWordBeforeIt() {
        assertEquals("Hola", TranslatorBox.spaced("", "Hola"));
        assertEquals("Hola", TranslatorBox.spaced(null, "Hola"));
        assertEquals(" Hola", TranslatorBox.spaced("p", "Hola"));
        assertEquals(" ¿Qué tal?", TranslatorBox.spaced(".", "¿Qué tal?"));
        assertEquals("Hola", TranslatorBox.spaced(" ", "Hola"));
        assertEquals("Hola", TranslatorBox.spaced("(", "Hola"));
        assertEquals("你好", TranslatorBox.spaced("p", "你好"));
    }

    @Test
    public void aSelectionOutsideTheTextIsIgnored() {
        mBox.setText("ab");
        mBox.setSelection(0, 9);
        mBox.setSelection(-1, 1);
        assertEquals("ab|", state());
    }
}
