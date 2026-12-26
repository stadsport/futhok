package dev.flowtype.ime;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Which word an emoji may be suggested for while typing. {@link EmojiSearch#suggest} has the emoji. */
public final class EmojiSuggestion {
    private EmojiSuggestion() {}

    /** The switch under Show suggestions. On by default. */
    public static final String PREF = "flow_emoji_suggestions";
    /** How much text before the cursor to look at. */
    public static final int CONTEXT = 32;

    private static final Pattern LAST_WORD = Pattern.compile("(?:^|[^\\p{L}\\p{N}'’@/._-])(\\p{L}[\\p{L}'’]*) ?\\z");

    /**
     * The word the cursor is at the end of, or one space after; null for anything else, also part
     * of an address or a number.
     */
    public static String lastWord(final CharSequence before) {
        if (before == null) return null;
        final Matcher word = LAST_WORD.matcher(before);
        return word.find() ? word.group(1) : null;
    }
}
