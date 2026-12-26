package dev.flowtype.ime;

import java.util.Locale;
import java.util.function.Predicate;

/**
 * Fits dictated text to what is around the cursor (docs/phases/phase-3.md, task 5): a space
 * before it unless the cursor already follows one, a space after it before a word, a capital at
 * the start of a sentence and none in the middle of one. The speech model writes every result as
 * if it started a sentence, so in the middle of one its first capital is taken off, but only when
 * the dictionary has the word in lower case: "Then" becomes "then", "John" stays. Next to Chinese
 * there are no spaces.
 */
public final class DictationText {
    private DictationText() {}

    /** How much text around the cursor the rules look at. */
    public static final int CONTEXT = 64;

    private static final String SENTENCE_ENDS = ".!?…。！？";
    private static final String CLOSERS = ")]}\"'’”»";
    private static final String OPENERS = "([{“‘«¿¡/";
    private static final String NO_SPACE_BEFORE = ",.!?…:;)]}%’”»";

    /** [text] on a soft tint of [accent], and underlined for apps that don't show colours. */
    public static CharSequence highlighted(final String text, final int accent) {
        final android.text.SpannableString out = new android.text.SpannableString(text);
        final int flags = android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                | android.text.Spanned.SPAN_COMPOSING;
        out.setSpan(new android.text.style.BackgroundColorSpan((accent & 0x00FFFFFF) | 0x4D000000),
                0, text.length(), flags);
        out.setSpan(new android.text.style.UnderlineSpan(), 0, text.length(), flags);
        return out;
    }

    /**
     * [before] and [after] are the text just before and after the cursor (or the selection the
     * text replaces), either may be empty. [lowerCaseWord] says whether a word is a dictionary word
     * in lower case.
     */
    public static String fit(final CharSequence before, final CharSequence after, final String raw,
            final Predicate<String> lowerCaseWord) {
        final String text = raw == null ? "" : raw
                // Line breaks stay: the cleanup makes them from "new line" and "new paragraph".
                .replaceAll("[^\\S\\n]+", " ").replaceAll(" ?\\n ?", "\n").replaceAll("\n{3,}", "\n\n")
                .replaceAll("^ | $", "");
        // Also at its ends ("... New line."), where they are not part of the sentence to fit.
        int start = 0;
        while (start < text.length() && text.charAt(start) == '\n') start++;
        int end = text.length();
        while (end > start && text.charAt(end - 1) == '\n') end--;
        final String lead = text.substring(0, start);
        final String trail = text.substring(end);
        final String core = text.substring(start, end);
        if (core.isEmpty()) return lead;
        final String b = before == null ? "" : before.toString();
        return lead + fitTidied(lead.isEmpty() ? b : b + lead, trail.isEmpty() ? after : "", core, false,
                lowerCaseWord) + trail;
    }

    /**
     * The same for a search in an address bar: as one would type it, on one line, without the capital
     * and the full stop the speech model adds, or "um" and "uh", which no cleanup takes out there.
     */
    public static String fitSearch(final CharSequence before, final CharSequence after,
            final String raw, final Predicate<String> lowerCaseWord) {
        final String text = (raw == null ? "" : raw)
                .replaceAll("\\b(?:[Uu]m+|[Uu]h+)\\b(?!-)[,.…]*", " ")
                .replaceAll("\\s+", " ").trim()
                .replaceAll("[\\s.,!?…]+$", "");
        return text.isEmpty() ? "" : fitTidied(before, after, text, true, lowerCaseWord);
    }

    private static String fitTidied(final CharSequence before, final CharSequence after,
            final String tidied, final boolean search, final Predicate<String> lowerCaseWord) {
        String text = tidied;
        final String b = before == null ? "" : before.toString();
        final String a = after == null ? "" : after.toString();

        text = !search && startsSentence(b) ? capitalise(text) : decapitalise(text, lowerCaseWord);

        // Put in front of more of the same sentence, the model's full stop would end it early.
        final int next = firstNonSpace(a);
        if (next >= 0 && Character.isLowerCase(a.codePointAt(next))
                && text.endsWith(".") && !text.endsWith("..")) {
            text = text.substring(0, text.length() - 1);
        }

        if (needsSpaceBefore(b, text)) text = " " + text;
        if (!a.isEmpty()) {
            final int first = a.codePointAt(0);
            if (isWide(first) || isWide(text.codePointBefore(text.length()))) return text;
            if (Character.isLetterOrDigit(first) || OPENERS.indexOf(first) >= 0) text = text + " ";
        }
        return text;
    }

    private static final java.util.regex.Pattern LIST_END =
            java.util.regex.Pattern.compile("(?:^|\\n)(?:\\d{1,2}\\.|•) \\S[^\\n]*\\n(?:\\d{1,2}\\.|•) \\S[^\\n]*$");

    /** Whether [text] ends with a list as the dictation lays it out: its last two lines are items. */
    static boolean endsInList(final String text) {
        return text != null && LIST_END.matcher(text).find();
    }

    /** At the start of the field, a line or a sentence. */
    static boolean startsSentence(final String before) {
        int end = before.length();
        // An opening bracket or quote belongs to what comes next: "(Then".
        while (end > 0 && OPENERS.indexOf(before.charAt(end - 1)) >= 0) end--;
        while (end > 0 && (before.charAt(end - 1) == ' ' || before.charAt(end - 1) == '\t')) end--;
        if (end == 0 || before.charAt(end - 1) == '\n') return true;
        while (end > 0 && CLOSERS.indexOf(before.charAt(end - 1)) >= 0) end--;
        return end > 0 && SENTENCE_ENDS.indexOf(before.charAt(end - 1)) >= 0;
    }

    private static boolean needsSpaceBefore(final String before, final String text) {
        if (before.isEmpty()) return false;
        final char last = before.charAt(before.length() - 1);
        if (Character.isWhitespace(last) || OPENERS.indexOf(last) >= 0) return false;
        if (isWide(last) || isWide(text.codePointAt(0))) return false;
        // A straight quote opens when nothing or a space is before it.
        if ((last == '"' || last == '\'')
                && (before.length() == 1 || Character.isWhitespace(before.charAt(before.length() - 2)))) {
            return false;
        }
        return NO_SPACE_BEFORE.indexOf(text.charAt(0)) < 0;
    }

    /** A Chinese character or its punctuation, which are as wide as they are high and need no spaces. */
    private static boolean isWide(final int c) {
        return Character.isIdeographic(c) || (c >= 0x3000 && c <= 0x303F) || (c >= 0xFF00 && c <= 0xFF60);
    }

    private static String capitalise(final String text) {
        final int first = text.codePointAt(0);
        if (!Character.isLowerCase(first)) return text;
        return new StringBuilder().appendCodePoint(Character.toUpperCase(first))
                .append(text, Character.charCount(first), text.length()).toString();
    }

    private static String decapitalise(final String text, final Predicate<String> lowerCaseWord) {
        int end = 0;
        while (end < text.length() && Character.isLetter(text.charAt(end))) end++;
        final String word = text.substring(0, end);
        // "I", "I'm", acronyms and mixed case stay as they are.
        if (word.length() < 2 || !Character.isUpperCase(word.charAt(0))) return text;
        for (int i = 1; i < word.length(); i++) {
            if (!Character.isLowerCase(word.charAt(i))) return text;
        }
        final String lower = word.toLowerCase(Locale.ROOT);
        if (!lowerCaseWord.test(lower)) return text;
        return lower + text.substring(end);
    }

    private static int firstNonSpace(final String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isWhitespace(s.charAt(i))) return i;
        }
        return -1;
    }
}
