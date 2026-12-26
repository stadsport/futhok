package dev.flowtype.ime;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.text.InputType;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class ClipboardWatcherTest {
    private static final int ADDRESS = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
    private static final int EMAIL = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS;
    private static final List<String> TEXTS = Arrays.asList("words", "123456", "https://example.com");

    @Test
    public void fieldsWithSomethingToPasteGetTheBar() {
        // Chrome's address bar, with its other flags.
        assertTrue(ClipboardWatcher.opensBar(ADDRESS | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, TEXTS));
        assertFalse("nothing to paste", ClipboardWatcher.opensBar(ADDRESS, Collections.emptyList()));
        assertFalse("no email address copied", ClipboardWatcher.opensBar(EMAIL, TEXTS));
        assertTrue(ClipboardWatcher.opensBar(EMAIL, Arrays.asList("words", "sam@example.com")));
        for (int other : new int[] {InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD}) {
            assertFalse(ClipboardWatcher.opensBar(InputType.TYPE_CLASS_TEXT | other, TEXTS));
        }
        // The same variation bits mean something else for numbers.
        assertFalse(ClipboardWatcher.opensBar(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD, TEXTS));
    }
}
