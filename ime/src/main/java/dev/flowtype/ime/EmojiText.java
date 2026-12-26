package dev.flowtype.ime;

/** How much one backspace takes away when the text ends in an emoji made of several characters. */
public final class EmojiText {
    private EmojiText() {}

    /** Longer than any emoji; the longest are two people kissing, in skin tones. */
    public static final int CONTEXT = 64;

    private static final int JOINER = 0x200D;
    private static final int KEYCAP = 0x20E3;

    /**
     * The length, in chars, of the last thing in [before]: a whole emoji with its skin tone, its
     * joined parts, or both halves of a flag; otherwise one character, as LatinIME always did.
     */
    public static int lastLength(final CharSequence before) {
        final String text = before.toString();
        int start = text.length();
        if (start == 0) return 0;
        while (true) {
            final int part = partStart(text, start);
            if (part < 0) break; // not an emoji
            start = part;
            if (start == 0 || text.codePointBefore(start) != JOINER) break;
            final int joined = partStart(text, start - 1);
            if (joined < 0) break;
            start--;
        }
        return start < text.length() ? text.length() - start
                : Character.charCount(text.codePointBefore(text.length()));
    }

    /** Where the emoji part that ends at [end] starts, or -1 if what is there is not one. */
    private static int partStart(final String text, final int end) {
        int i = end;
        boolean keycap = false;
        boolean marked = false;
        while (i > 0) {
            final int c = text.codePointBefore(i);
            if (c == KEYCAP) keycap = true;
            else if (c == 0xFE0F || isTone(c) || isTag(c)) marked = true;
            else break;
            i -= Character.charCount(c);
        }
        if (i == 0) {
            // A tone on its own is an emoji too.
            return marked && isTone(text.codePointBefore(end)) ? end - 2 : -1;
        }
        final int base = text.codePointBefore(i);
        if (isRegion(base)) {
            int run = 0;
            for (int j = i; j > 0 && isRegion(text.codePointBefore(j)); j -= 2) run++;
            return i - (run % 2 == 0 ? 4 : 2);
        }
        final boolean symbol = base >= 0x1F000 || (base >= 0x2100 && base <= 0x2BFF)
                || base == 0x203C || base == 0x2049 || base == 0x3030 || base == 0x303D
                || base == 0x3297 || base == 0x3299;
        if (!symbol && !(keycap && base < 0x80) && !(marked && (base == 0xA9 || base == 0xAE))) {
            return -1;
        }
        return i - Character.charCount(base);
    }

    private static boolean isTone(final int c) {
        return c >= 0x1F3FB && c <= 0x1F3FF;
    }

    private static boolean isTag(final int c) {
        return c >= 0xE0020 && c <= 0xE007F;
    }

    private static boolean isRegion(final int c) {
        return c >= 0x1F1E6 && c <= 0x1F1FF;
    }
}
