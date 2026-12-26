package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import org.junit.Test;

/**
 * Folding mid-word (Phase 1, task 3): when the field restarts, the word being typed carries on
 * with autocorrection, rather than being treated as a word the cursor was moved back to. Checked
 * on the emulator by rotating mid-word; these checks keep the hooks in place.
 */
public class FoldMidWordTest {
    private static String inputLogic() throws IOException {
        return new String(Files.readAllBytes(new File(
                "../third_party/latinime/java/src/com/android/inputmethod/latin/inputlogic/InputLogic.java")
                .toPath()), "UTF-8");
    }

    private static int count(String text, String needle) {
        return text.split(java.util.regex.Pattern.quote(needle), -1).length - 1;
    }

    @Test
    public void everyWayTheWordEndsRemembersIt() throws IOException {
        String logic = inputLogic();
        // Declaration, startInput, finishInput, orientation change and the app ending the word.
        assertEquals(5, count(logic, "rememberInterruptedWord()"));
    }

    @Test
    public void onlyTheSameWordWithTheCursorAtItsEndCarriesOn() throws IOException {
        String logic = inputLogic();
        assertTrue(logic.contains("interrupted != null && charsAfterCursor == 0 && interrupted.equals(word)"));
        assertTrue(logic.contains("< INTERRUPTED_WORD_MS"));
        // Used once, then forgotten.
        assertTrue(logic.contains("mInterruptedWord = null;"));
        assertTrue(logic.contains("mWordComposer.continueTyping(mInterruptedWordCapsMode);"));
    }

    @Test
    public void theWordIsNeverWrittenAnywhere() throws IOException {
        String logic = inputLogic();
        int start = logic.indexOf("private String mInterruptedWord;");
        int end = logic.indexOf("public void startInput(");
        String block = logic.substring(start, end);
        assertTrue(!block.contains("Log.") && !block.contains("SharedPreferences") && !block.contains("File"));
    }
}
