package dev.flowtype.ime;

import android.text.InputType;

import java.util.List;
import java.util.regex.Pattern;

/**
 * One-tap paste (docs/phases/phase-5.md, task 2b): the newest copied text that is what a field asks
 * for: a link in a web address field, an email address in an email field, a number or a code in a
 * number field, a phone number in a phone field. Never anything for a password field, whose types are
 * others. Plain logic.
 */
final class PasteOffer {
    private PasteOffer() {}

    private static final Pattern LINK = Pattern.compile(
            "(?i)https?://\\S+|(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}(?::\\d+)?(?:[/?#]\\S*)?");
    private static final Pattern EMAIL = Pattern.compile(
            "(?i)[a-z0-9._%+'-]+@(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\\.)+[a-z]{2,}");
    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:[.,]\\d+)*");
    /** Codes are often sent in two halves: "123 456" or "123-456". */
    private static final Pattern CODE_IN_HALVES = Pattern.compile("(\\d{3,4})[ -](\\d{3,4})");
    private static final Pattern PHONE = Pattern.compile("\\+?[\\d ().-]+");
    /** Longer numbers are more likely a card or an account: those stay in the list of copied texts. */
    static final int MAX_NUMBER = 12;
    private static final int MIN_PHONE = 5, MAX_PHONE = 15;

    /** What to paste, or null when none of [texts], newest first, fits a field of [inputType]. */
    static String find(final int inputType, final List<String> texts) {
        for (final String text : texts) {
            final String fitting = fitting(inputType, text.trim());
            if (fitting != null) return fitting;
        }
        return null;
    }

    private static String fitting(final int inputType, final String text) {
        switch (inputType & InputType.TYPE_MASK_CLASS) {
            case InputType.TYPE_CLASS_PHONE: {
                final int digits = digits(text);
                return digits >= MIN_PHONE && digits <= MAX_PHONE && PHONE.matcher(text).matches()
                        ? text : null;
            }
            case InputType.TYPE_CLASS_NUMBER: {
                if ((inputType & InputType.TYPE_MASK_VARIATION)
                        != InputType.TYPE_NUMBER_VARIATION_NORMAL) return null;
                final java.util.regex.Matcher halves = CODE_IN_HALVES.matcher(text);
                if (halves.matches()) return halves.group(1) + halves.group(2);
                return digits(text) <= MAX_NUMBER && NUMBER.matcher(text).matches() ? text : null;
            }
            case InputType.TYPE_CLASS_TEXT:
                switch (inputType & InputType.TYPE_MASK_VARIATION) {
                    case InputType.TYPE_TEXT_VARIATION_URI:
                        return LINK.matcher(text).matches() ? text : null;
                    case InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS:
                    case InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS:
                        return EMAIL.matcher(text).matches() ? text : null;
                    default:
                        return null;
                }
            default:
                return null;
        }
    }

    private static int digits(final String text) {
        int digits = 0;
        for (int i = 0; i < text.length(); i++) if (Character.isDigit(text.charAt(i))) digits++;
        return digits;
    }
}
