package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import org.junit.Test;

public class DictationTest {
    private static FakePrefs prefs(final boolean dictation) {
        final FakePrefs p = new FakePrefs();
        p.edit().putBoolean(Dictation.PREF_DICTATION, dictation).apply();
        return p;
    }

    @Test
    public void theKeyNeedsTheFieldTheSwitchesAndAWorkingModel() {
        assertTrue("on by default (Phase 3 exit)", Dictation.keyWanted(new FakePrefs(), true, () -> true));
        assertFalse("field says no", Dictation.keyWanted(prefs(true), false, () -> true));
        assertFalse("no working speech model", Dictation.keyWanted(prefs(true), true, () -> false));
        assertFalse("dictation off", Dictation.keyWanted(prefs(false), true, () -> true));
    }

    @Test
    public void theModelsAreNotReadWhileDictationIsOff() {
        final boolean[] read = {false};
        assertFalse(Dictation.keyWanted(prefs(false), true, () -> { read[0] = true; return true; }));
        assertFalse(read[0]);
    }

    private static String source(final String path) throws Exception {
        return new String(Files.readAllBytes(new File("../third_party/latinime/java/src/com/android/inputmethod/" + path).toPath()));
    }

    /** Upstream's key switched to the system's voice keyboard, which may send audio online. */
    @Test
    public void theKeyNeverSwitchesToAnotherVoiceKeyboard() throws Exception {
        final String ime = source("latin/LatinIME.java");
        assertFalse(ime.contains("switchToShortcutIme(this)"));
        assertTrue(ime.contains("mDictation.onKey(dictationField("));
        assertTrue(source("keyboard/KeyboardSwitcher.java").contains("builder.setVoiceInputKeyEnabled(false);"));
        assertTrue(source("latin/settings/SettingsValues.java").contains("dev.flowtype.ime.Dictation.keyWanted(prefs,"));
    }

    /** The keyboard tells dictation about typing, cursor moves, folding and its field. */
    @Test
    public void theKeyboardPassesOnWhatEndsOrResumesDictation() throws Exception {
        final String ime = source("latin/LatinIME.java");
        for (final String method : new String[] {"private void commitText(", "public void onStartBatchInput(",
                "public void pickSuggestionManually("}) {
            final int at = ime.indexOf(method);
            assertTrue(method, at >= 0 && ime.indexOf("mDictation.interrupt();", at) < ime.indexOf("\n    }", at));
        }
        assertTrue(ime.contains("|| !leavesTextAlone(event.mKeyCode)) {\n                mDictation.interrupt();"));
        assertTrue(ime.contains("isBelatedExpectedUpdate(\n                oldSelStart, newSelStart, oldSelEnd, newSelEnd)) {\n            mDictation.onCursorMoved(newSelStart == newSelEnd);"));
        assertTrue(ime.contains("mDictation.onShow(dictationField(editorInfo));"));
        assertTrue(ime.contains("mDictation.onDestroy();"));
        // Backspace undoes a cleanup before it would end the chance to.
        final int undo = ime.indexOf("&& mDictation.undo()) {");
        assertTrue(undo >= 0 && undo < ime.indexOf("if (Constants.CODE_ENTER == event.mCodePoint) {\n                // A new line, or sending"));
        assertEquals("a letter typed after dictated text (2) or a suggested emoji (1) gets a space", 3, ime.split("mInputLogic.afterDictatedText\\(\\);", -1).length - 1);
    }

    /** Password and email fields, non-text fields, and apps that ask for no mic. */
    @Test
    public void upstreamsFieldRulesStillDecideWhereTheKeyMayShow() throws Exception {
        final String attrs = source("latin/InputAttributes.java");
        final String rule = "final boolean noMicrophone = mIsPasswordField\n"
                + "                || InputTypeUtils.isEmailVariation(variation)\n"
                + "                // FlowType: not in web address fields any more, as people search there.\n"
                + "                || hasNoMicrophoneKeyOption();\n"
                + "        mShouldShowVoiceInputKey = !noMicrophone;";
        assertTrue(attrs.contains(rule));
        // Non-text fields return before that, with the key off.
        assertEquals(1, attrs.split("mShouldShowVoiceInputKey = false;", -1).length - 1);
    }
}
