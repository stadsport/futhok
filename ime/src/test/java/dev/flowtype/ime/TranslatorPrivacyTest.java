package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import android.view.inputmethod.EditorInfo;

import org.junit.Test;

/** What the translator may do with a text (docs/phases/phase-8.md): show it, translate it, insert it. */
public class TranslatorPrivacyTest {
    private static String read(final String path) throws IOException {
        return new String(Files.readAllBytes(new File("..", path).toPath()), "UTF-8");
    }

    @Test
    public void theTextIsNeverWrittenAnywhere() throws IOException {
        for (final String path : new String[] {
                "ime/src/main/java/dev/flowtype/ime/TranslatorBox.java",
                "ime/src/main/java/dev/flowtype/ime/TranslatorBar.java",
                "ime/src/main/java/dev/flowtype/ime/TranslatorRequests.java",
                "ime/src/main/java/dev/flowtype/ime/TranslatorSpeaker.java",
                "ime/src/main/java/dev/flowtype/ime/PhoneSpeech.java",
                "voice-client/src/main/kotlin/dev/flowtype/voice/client/TranslatorClient.kt",
                "voice/src/main/kotlin/dev/flowtype/voice/Translator.kt",
                "voice/src/main/kotlin/dev/flowtype/voice/TranslationGuard.kt" }) {
            final String text = read(path);
            for (final String bad : new String[] { "Log.", "System.out", "println", "SharedPreferences",
                    "FlowPrefs", "File", "SQLite", "printStackTrace", "Clipboard" }) {
                assertFalse(path + " has " + bad, text.contains(bad));
            }
        }
    }

    @Test
    public void onlyTheTextAndTheLanguagesAreSent() throws IOException {
        final Matcher sent = Pattern.compile("put\\w+\\(VoiceProtocol\\.(\\w+)").matcher(
                read("voice-client/src/main/kotlin/dev/flowtype/voice/client/TranslatorClient.kt"));
        final TreeSet<String> keys = new TreeSet<>();
        while (sent.find()) keys.add(sent.group(1));
        assertEquals("[KEY_FROM, KEY_TEXT, KEY_TO]", keys.toString());
    }

    @Test
    public void staysOutOfPrivateFieldsAndForgetsOnClosing() throws IOException {
        final String latinIme =
                read("third_party/latinime/java/src/com/android/inputmethod/latin/LatinIME.java");
        final String open = latinIme.substring(latinIme.indexOf("public void openTranslator() {"));
        assertTrue(open.substring(0, open.indexOf("closeEmojiSearch")).contains("isInPrivateField()"));
        final String forget = latinIme.substring(latinIme.indexOf("private void forgetTranslator() {"));
        final String body = forget.substring(0, forget.indexOf("\n    }"));
        for (final String part : new String[] { "mTranslatorBox = null;", "mTranslations.close();",
                "mSpeaker.close();", "mTranslatorBar.close();" }) {
            assertTrue(part, body.contains(part));
        }
        // The keyboard going away starts the wait, which ends in forgetting.
        assertTrue(latinIme.contains("mHandler.postDelayed(mForgetTranslator, TRANSLATOR_FOLD_MS);"));
    }

    @Test
    public void theBoxIsAsPrivateAsTheAppsField() {
        final int noLearning = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        final EditorInfo field = new EditorInfo();
        assertEquals(0, TranslatorBar.boxInfo(field, "own", true).imeOptions & noLearning);
        field.privateImeOptions = TranslatorBar.OPTION; // the test screen teaches nothing
        assertTrue((TranslatorBar.boxInfo(field, "own", true).imeOptions & noLearning) != 0);
        field.privateImeOptions = null;
        field.imeOptions = noLearning;
        assertTrue((TranslatorBar.boxInfo(field, "own", true).imeOptions & noLearning) != 0);
    }

    @Test
    public void dictationGoesWhereTypingGoes() throws IOException {
        final String latinIme =
                read("third_party/latinime/java/src/com/android/inputmethod/latin/LatinIME.java");
        final String hold = latinIme.substring(latinIme.indexOf("public void onVoiceHold() {"));
        final int start = hold.indexOf("mDictation.onHold(");
        assertFalse(hold.substring(0, start).contains("typeInApp"));
        // The voice bar shrinks back if voice mode isn't open once this returns.
        assertFalse(hold.substring(0, start).contains("post("));
        // Moving to the other field ends it while its text is still in reach.
        for (final String move : new String[] { "typeInApp", "typeInTranslator", "closeTranslator" }) {
            final String body = latinIme.substring(latinIme.indexOf("private void " + move + "() {"));
            final int ended = body.indexOf("mDictation.interrupt();");
            assertTrue(move, ended > 0 && ended < body.indexOf("mInputLogic.finishInput();"));
        }
        // Seen on the Fold7: the app's last word was taken up again and ended up after what was said.
        final String prepare = latinIme.substring(latinIme.indexOf("public void prepare() {"));
        assertTrue(prepare.indexOf("cancelResumeSuggestions();") < prepare.indexOf("commitTyped("));
    }

    @Test
    public void otherLanguagesAreNeitherCorrectedNorLearned() {
        final EditorInfo box = TranslatorBar.boxInfo(new EditorInfo(), "own", false);
        assertEquals(0, box.inputType & EditorInfo.TYPE_TEXT_FLAG_AUTO_CORRECT);
        assertTrue((box.inputType & EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0);
        assertTrue((box.imeOptions & EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0);
    }

    @Test
    public void onlyATapInTheAppMovesTheTypingThere() {
        assertTrue(TranslatorBar.isTapInApp(5_000, false));
        assertFalse("Insert moves the cursor too", TranslatorBar.isTapInApp(200, false));
        assertFalse("sending a message empties the field", TranslatorBar.isTapInApp(5_000, true));
    }

    @Test
    public void theButtonIsOnlyInFieldsForText() {
        final EditorInfo field = new EditorInfo();
        assertFalse(TranslatorBar.fits(null));
        for (final int type : new int[] { EditorInfo.TYPE_NULL, EditorInfo.TYPE_CLASS_NUMBER,
                EditorInfo.TYPE_CLASS_PHONE, EditorInfo.TYPE_CLASS_DATETIME,
                EditorInfo.TYPE_CLASS_NUMBER | EditorInfo.TYPE_NUMBER_VARIATION_PASSWORD,
                EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_VARIATION_PASSWORD,
                EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_VARIATION_URI }) {
            field.inputType = type;
            assertFalse(Integer.toHexString(type), TranslatorBar.fits(field));
        }
        for (final int type : new int[] { EditorInfo.TYPE_CLASS_TEXT,
                EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_VARIATION_SHORT_MESSAGE
                        | EditorInfo.TYPE_TEXT_FLAG_MULTI_LINE,
                EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT }) {
            field.inputType = type;
            assertTrue(Integer.toHexString(type), TranslatorBar.fits(field));
        }
        field.imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING;
        assertFalse("an incognito tab", TranslatorBar.fits(field));
    }

    @Test
    public void itIsOffUnlessTurnedOn() throws IOException {
        final String latinIme =
                read("third_party/latinime/java/src/com/android/inputmethod/latin/LatinIME.java")
                        .replaceAll("\\s+", " ");
        assertTrue(latinIme.contains("getBoolean( dev.flowtype.ime.TranslatorBar.PREF, false)"));
        assertTrue(read("settings/src/main/kotlin/dev/flowtype/settings/pages/TypingPages.kt")
                .contains("rememberBooleanPref(dev.flowtype.ime.TranslatorBar.PREF, false)"));
    }

    @Test
    public void onlyADebugBuildsOwnFieldGetsTheButtonWithoutTheSwitch() {
        assertFalse(TranslatorBar.opensIn(null, "own", true));
        final EditorInfo field = new EditorInfo();
        field.packageName = "own";
        assertFalse(TranslatorBar.opensIn(field, "own", true));
        field.privateImeOptions = TranslatorBar.OPTION;
        assertTrue(TranslatorBar.opensIn(field, "own", true));
        assertFalse(TranslatorBar.opensIn(field, "own", false));
        assertFalse(TranslatorBar.opensIn(field, "other", true));
    }
}
