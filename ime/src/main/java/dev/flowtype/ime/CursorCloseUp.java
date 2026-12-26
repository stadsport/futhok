package dev.flowtype.ime;

/**
 * What the cursor close-up shows: the text on each side of the cursor, ready to draw. Shown in
 * the suggestion row while the cursor moves from the spacebar (SpaceCursor), drawn and then
 * dropped: never stored or logged. Plain logic, no Android.
 */
public final class CursorCloseUp {
    /** Characters shown on each side of the cursor, at most. */
    public static final int CONTEXT_CHARS = 40;
    /** How a line break is shown. */
    public static final char LINE_BREAK = '\u21B5'; // ↵

    /** Text before the cursor, as shown; ends at the cursor. */
    public final String before;
    /** Text after the cursor, as shown; starts at the cursor. */
    public final String after;
    /** Whether {@link #before} reaches the start of the text, and {@link #after} its end. */
    public final boolean atStart, atEnd;
    /** Where the word the cursor is in (or touching) starts in {@link #before}... */
    public final int wordStart;
    /** ...and how far it runs into {@link #after}. No word: wordStart == before.length(), wordEnd == 0. */
    public final int wordEnd;

    private CursorCloseUp(String before, String after, boolean atStart, boolean atEnd) {
        this.before = before;
        this.after = after;
        this.atStart = atStart;
        this.atEnd = atEnd;
        int s = before.length();
        while (s > 0 && isWordChar(before.charAt(s - 1))) s--;
        int e = 0;
        while (e < after.length() && isWordChar(after.charAt(e))) e++;
        this.wordStart = s;
        this.wordEnd = e;
    }

    /**
     * @param textBefore text before the cursor as the editor gives it (null: none known). Ask
     *     for at least {@code CONTEXT_CHARS + 1} characters, so the start of the text can be told
     *     from a long text.
     * @param textAfter text after the cursor, likewise.
     */
    public static CursorCloseUp of(CharSequence textBefore, CharSequence textAfter) {
        String b = textBefore == null ? "" : textBefore.toString();
        String a = textAfter == null ? "" : textAfter.toString();
        boolean atStart = b.length() <= CONTEXT_CHARS;
        boolean atEnd = a.length() <= CONTEXT_CHARS;
        if (!atStart) {
            int from = b.length() - CONTEXT_CHARS;
            // Don't start on the second half of a surrogate pair (emoji and the like).
            if (Character.isLowSurrogate(b.charAt(from))) from++;
            b = b.substring(from);
        }
        if (!atEnd) {
            int to = CONTEXT_CHARS;
            if (Character.isHighSurrogate(a.charAt(to - 1))) to--;
            a = a.substring(0, to);
        }
        return new CursorCloseUp(shown(b), shown(a), atStart, atEnd);
    }

    /** Line breaks as ↵, tabs and other controls as spaces: one character each, so offsets hold. */
    static String shown(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\n') out.append(LINE_BREAK);
            else if (c == '\r') out.append(' ');
            else if (Character.isISOControl(c)) out.append(' ');
            else out.append(c);
        }
        return out.toString();
    }

    static boolean isWordChar(char c) {
        return Character.isLetterOrDigit(c) || c == '\'' || c == '\u2019';
    }

    /** The word part before the cursor. */
    public String wordBefore() {
        return before.substring(wordStart);
    }

    /** The word part after the cursor. */
    public String wordAfter() {
        return after.substring(0, wordEnd);
    }

    public boolean hasWord() {
        return wordStart < before.length() || wordEnd > 0;
    }
}
