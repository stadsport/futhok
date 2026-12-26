package dev.flowtype.ime;

import java.util.Locale;

/**
 * A space that landed on a letter: a tap meant for the spacebar that hit the bottom of the key above
 * it, so two words came out as one ("wentvto" for "went to"; docs/phases/phase-9.md, task 5). Height
 * alone can't tell: letters of the bottom row are tapped that low too. So this needs all of: the word
 * isn't one, a letter over the spacebar was tapped at its bottom edge or below it, and without that
 * letter two dictionary words are left that go together. Plain numbers only, so the measuring harness
 * runs the same code.
 */
public final class SpaceSlips {
    private SpaceSlips() {}

    /** What the dictionary says. Probabilities are its own, 0 to 255, -1 for none. */
    public interface Words {
        /** How likely the word is by itself; -1 if it isn't in the dictionary. */
        int alone(String word);

        /** How likely [second] is after [first]; -1 if the dictionary has no such pair. */
        int after(String first, String second);
    }

    /** From this share of a key's height down, counted from its top, a tap may have been meant for the spacebar. */
    static final float LOW = 0.9f;
    /** Two words the dictionary hasn't seen together must each be this likely. */
    static final int LIKELY = 90;
    /** A word seen after the other must still be this likely by itself. */
    static final int KNOWN = 1;

    /** Whether the tap on this letter was at the bottom of a key that has the spacebar right below it. */
    static boolean low(final int codePoint, final int x, final int y, final TapFit.Keys keys) {
        final float[] key = new float[4];
        final float[] bar = new float[4];
        if (!keys.key(codePoint, x, y, key) || !keys.key(' ', x, y, bar)) return false;
        final float keyTop = key[1] - key[3] / 2;
        final float barTop = bar[1] - bar[3] / 2;
        final float between = barTop - (keyTop + key[3]);
        return between > -key[3] / 4 && between < key[3] / 2
                && Math.abs(x - bar[0]) <= bar[2] / 2 + key[2] / 2
                && y >= keyTop + LOW * key[3];
    }

    /**
     * The two words to put in place of [typed], or null. [typed] is in lowercase and not a dictionary
     * word; [xs] and [ys] are where its letters were tapped.
     */
    public static String pick(final String typed, final int[] xs, final int[] ys, final TapFit.Keys keys,
            final Words words) {
        final int length = typed.length();
        if (length < 3 || xs == null || ys == null || xs.length < length || ys.length < length) return null;
        String best = null;
        int bestScore = -1;
        for (int i = 1; i < length - 1; i++) {
            final char c = typed.charAt(i);
            if (c < 'a' || c > 'z' || xs[i] < 0 || !low(c, xs[i], ys[i], keys)) continue;
            String first = typed.substring(0, i);
            final String second = typed.substring(i + 1);
            if (first.equals("i")) first = "I";
            if (first.length() == 1 && !first.equals("I") && !first.equals("a")) continue;
            if (second.length() == 1 && !second.equals("a")) continue;
            final int a = words.alone(first);
            final int b = words.alone(second.equals("i") ? "I" : second);
            if (a < KNOWN || b < KNOWN) continue;
            final int pair = words.after(first, second);
            if (pair < 0 && Math.min(a, b) < LIKELY) continue;
            final int score = pair >= 0 ? 1000 + pair : Math.min(a, b);
            if (score > bestScore) {
                bestScore = score;
                best = first + " " + second;
            }
        }
        return best;
    }

    /** [words] with the first letter as in [typed], which may start with a capital. */
    public static String withCapital(final String typed, final String words) {
        return Character.isUpperCase(typed.charAt(0))
                ? words.substring(0, 1).toUpperCase(Locale.ROOT) + words.substring(1) : words;
    }
}
