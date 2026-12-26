package dev.flowtype.ime;

import android.content.SharedPreferences;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;

import java.util.Collections;
import java.util.Set;
import java.util.TreeSet;

/**
 * Autocorrect in fields whose app asks for none, like a browser's address bar, which people also search
 * and write whole questions in. A button in the bar turns it on, and the choice is kept for that app and
 * kind of field (docs/DECISIONS.md, 2026-12-26). Never for passwords, nor for fields that hold only an
 * email address. Nothing is learned in a field where it was turned on: half an address is no word.
 */
public final class FieldCorrection {
    private FieldCorrection() {}

    /** The fields where the user turned autocorrect on: "package variation". */
    static final String PREF = "flow_autocorrect_fields";

    /** Which field this is for the choice, or null where autocorrect can't be turned on by hand. */
    static String key(final String packageName, final int inputType, final String ownPackage) {
        if (packageName == null || packageName.isEmpty() || packageName.equals(ownPackage)) return null;
        if ((inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_CLASS_TEXT) return null;
        final int variation = inputType & InputType.TYPE_MASK_VARIATION;
        switch (variation) {
            case InputType.TYPE_TEXT_VARIATION_PASSWORD:
            case InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD:
            case InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD:
            case InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS:
            case InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS:
                return null;
            default:
                return isHeldBack(inputType) ? packageName + " " + variation : null;
        }
    }

    /** Whether a text field of this type goes without suggestions or autocorrect (InputAttributes). */
    private static boolean isHeldBack(final int inputType) {
        final int variation = inputType & InputType.TYPE_MASK_VARIATION;
        final boolean asked = (inputType & InputType.TYPE_TEXT_FLAG_AUTO_CORRECT) != 0;
        return (inputType & (InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                        | InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE)) != 0
                || variation == InputType.TYPE_TEXT_VARIATION_URI
                || variation == InputType.TYPE_TEXT_VARIATION_FILTER
                || !asked && (variation == InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT
                        || (inputType & InputType.TYPE_TEXT_FLAG_MULTI_LINE) == 0);
    }

    /** Whether the button belongs in this field. */
    public static boolean isOffered(final EditorInfo field, final String ownPackage) {
        return field != null && key(field.packageName, field.inputType, ownPackage) != null;
    }

    /** Whether the user turned autocorrect on in this field. */
    public static boolean isOn(final SharedPreferences prefs, final EditorInfo field,
            final String ownPackage) {
        if (field == null) return false;
        final String key = key(field.packageName, field.inputType, ownPackage);
        return key != null && prefs.getStringSet(PREF, Collections.emptySet()).contains(key);
    }

    public static void set(final SharedPreferences prefs, final EditorInfo field,
            final String ownPackage, final boolean on) {
        if (field == null) return;
        final String key = key(field.packageName, field.inputType, ownPackage);
        if (key == null) return;
        // A copy: the set that preferences give out must not be changed.
        final Set<String> fields = new TreeSet<>(prefs.getStringSet(PREF, Collections.emptySet()));
        if (on ? fields.add(key) : fields.remove(key)) {
            prefs.edit().putStringSet(PREF, fields).apply();
        }
    }

    /**
     * Whether a word in a field for web addresses may be corrected, as part of a search. [before] is the
     * text right before the word, and [separator] what was typed after it. Not in the middle of an
     * address ("reddit.com", "example.org/teh"): only a word that starts after a space or at the start,
     * and only once a space, or a mark that a search has and the start of an address hasn't, follows.
     */
    public static boolean mayCorrectInAddress(final CharSequence before, final int separator) {
        if (separator != '\n' && separator != ' ' && ",;!?\")".indexOf(separator) < 0) return false;
        if (before == null || before.length() == 0) return true;
        final char last = before.charAt(before.length() - 1);
        return Character.isWhitespace(last) || last == '"' || last == '(' || last == '\u201C';
    }
}
