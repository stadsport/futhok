package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.text.InputType;
import android.view.inputmethod.EditorInfo;

import com.android.inputmethod.latin.InputAttributes;

import org.junit.Test;

/** Autocorrect turned on by hand where the app asks for none. */
public class FieldCorrectionTest {
    private static final String OWN = "dev.flowtype.app";
    private static final int TEXT = InputType.TYPE_CLASS_TEXT;
    private static final int ADDRESS_BAR = TEXT | InputType.TYPE_TEXT_VARIATION_URI
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS;

    private static EditorInfo field(String app, int type) {
        EditorInfo info = new EditorInfo();
        info.packageName = app;
        info.inputType = type;
        return info;
    }

    private static InputAttributes attributes(EditorInfo info, boolean anyway) {
        return new InputAttributes(info, false, OWN, anyway);
    }

    @Test
    public void offeredWhereTheAppHoldsAutocorrectBack() {
        assertNotNull(FieldCorrection.key("a.browser", ADDRESS_BAR, OWN));
        assertNotNull(FieldCorrection.key("a.browser", TEXT | InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE, OWN));
        assertNotNull(FieldCorrection.key("an.app", TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                | InputType.TYPE_TEXT_FLAG_MULTI_LINE, OWN));
        assertNull("autocorrect already works there", FieldCorrection.key("an.app",
                TEXT | InputType.TYPE_TEXT_FLAG_AUTO_CORRECT, OWN));
        assertNull(FieldCorrection.key("an.app", TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE, OWN));
    }

    @Test
    public void neverForPasswordsAddressesOfPeopleOrNumbers() {
        for (int variation : new int[] {InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS}) {
            assertNull(FieldCorrection.key("an.app",
                    TEXT | variation | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, OWN));
        }
        assertNull(FieldCorrection.key("an.app", InputType.TYPE_CLASS_NUMBER, OWN));
        assertNull(FieldCorrection.key("an.app", InputType.TYPE_CLASS_PHONE, OWN));
        assertNull(FieldCorrection.key("an.app", InputType.TYPE_NULL, OWN));
        assertNull(FieldCorrection.key(null, ADDRESS_BAR, OWN));
        assertNull("our own fields, like the tune-up's", FieldCorrection.key(OWN, ADDRESS_BAR, OWN));
        // Even if one were turned on somehow.
        InputAttributes password = attributes(field("an.app",
                TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD), true);
        assertFalse(password.mShouldShowSuggestions);
        assertTrue(password.mInputTypeNoAutoCorrect);
    }

    @Test
    public void theChoiceIsKeptForTheAppAndTheKindOfField() {
        FakePrefs prefs = new FakePrefs();
        EditorInfo bar = field("a.browser", ADDRESS_BAR);
        assertFalse(FieldCorrection.isOn(prefs, bar, OWN));
        FieldCorrection.set(prefs, bar, OWN, true);
        assertTrue(FieldCorrection.isOn(prefs, bar, OWN));
        assertTrue("other flags, same kind", FieldCorrection.isOn(prefs, field("a.browser",
                TEXT | InputType.TYPE_TEXT_VARIATION_URI), OWN));
        assertFalse(FieldCorrection.isOn(prefs, field("another.browser", ADDRESS_BAR), OWN));
        assertFalse(FieldCorrection.isOn(prefs, field("a.browser",
                TEXT | InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT), OWN));
        FieldCorrection.set(prefs, field("another.browser", ADDRESS_BAR), OWN, true);
        FieldCorrection.set(prefs, bar, OWN, false);
        assertFalse(FieldCorrection.isOn(prefs, bar, OWN));
        assertTrue(FieldCorrection.isOn(prefs, field("another.browser", ADDRESS_BAR), OWN));
    }

    @Test
    public void turnedOnItCorrectsButLearnsNothing() {
        EditorInfo bar = field("a.browser", ADDRESS_BAR);
        InputAttributes off = attributes(bar, false);
        assertFalse(off.mShouldShowSuggestions);
        assertTrue(off.mInputTypeNoAutoCorrect);
        assertFalse(off.mCorrectsAroundAddresses);
        InputAttributes on = attributes(bar, true);
        assertTrue(on.mShouldShowSuggestions);
        assertFalse(on.mInputTypeNoAutoCorrect);
        assertTrue(on.mCorrectsAroundAddresses);
        assertTrue(on.mNoLearning);
        assertFalse(attributes(field("an.app", TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS), true)
                .mCorrectsAroundAddresses);
    }

    @Test
    public void searchesAreCorrectedAndAddressesAreNot() {
        assertTrue(FieldCorrection.mayCorrectInAddress("", ' '));
        assertTrue(FieldCorrection.mayCorrectInAddress(null, ' '));
        assertTrue(FieldCorrection.mayCorrectInAddress(" ", ' '));
        assertTrue(FieldCorrection.mayCorrectInAddress(" ", '?'));
        assertTrue(FieldCorrection.mayCorrectInAddress("\"", '"'));
        for (char c : "./:@-_&=%#~+'".toCharArray()) {
            assertFalse("before " + c, FieldCorrection.mayCorrectInAddress("", c));
            assertFalse("after " + c, FieldCorrection.mayCorrectInAddress(String.valueOf(c), ' '));
        }
        assertFalse("after a digit", FieldCorrection.mayCorrectInAddress("4", ' '));
    }
}
