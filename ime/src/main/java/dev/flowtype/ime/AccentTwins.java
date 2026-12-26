package dev.flowtype.ime;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;

/**
 * A word typed without its accent where both spellings are words, as "esta" for "está" in Spanish
 * (docs/phases/phase-10.md). Accents are typed on the plain letter's key, so the taps say nothing:
 * only the word before can decide ("esta casa", "está aquí"). The typed word becomes its twin when
 * the twin is likelier after the word before by {@link #NEED}. An accent is only ever added: one
 * the user typed is left alone. The thresholds were set on Spanish text (docs/TYPING_EVAL.md):
 * lower ones add more accents and put more on words that have none. Plain numbers only, so the measuring harness runs the same code.
 */
public final class AccentTwins {
    private AccentTwins() {}

    /** What the dictionary says about a word. Probabilities are the dictionary's own, 0 to 255, -1 for none. */
    public interface Words {
        /** How likely the word is after the word before; -1 if the dictionary has no such pair. */
        int after(String word);

        /** How likely the word is by itself; -1 if it isn't in the dictionary. */
        int alone(String word);
    }

    /** The twin must be this much more likely than the typed word. */
    public static final int NEED = 5;
    /** A word the dictionary hasn't seen after the word before counts as this much less likely than by itself. */
    public static final int NO_PAIR = 45;
    /**
     * With neither spelling seen after the word before, or no word before, only how common each is
     * by itself is left, which says little: the twin must then be this much more likely.
     */
    public static final int NEED_ALONE = 20;

    /** A word without its accents. ñ stays: it is a letter with a key of its own. */
    public static String plain(final String word) {
        boolean ascii = true;
        for (int i = 0; i < word.length() && ascii; i++) ascii = word.charAt(i) < 0x80;
        if (ascii) return word;
        final StringBuilder out = new StringBuilder(word.length());
        for (int i = 0; i < word.length(); i++) {
            final char c = word.charAt(i);
            if (c < 0x80 || c == '\u00f1' || c == '\u00d1') {
                out.append(c);
            } else {
                out.append(Normalizer.normalize(String.valueOf(c), Normalizer.Form.NFD).charAt(0));
            }
        }
        return out.toString();
    }

    /** How likely a word is where it stands, or -1 if the dictionary lacks it. */
    static int score(final String word, final Words words, final int noPair) {
        final int after = words.after(word);
        if (after >= 0) return after;
        final int alone = words.alone(word);
        return alone < 0 ? -1 : Math.max(0, alone - noPair);
    }

    /**
     * The word to change [typed] into, or null to leave it. [typed] is a dictionary word in lowercase;
     * [suggestions] are the engine's, as the dictionary spells them. Names and other words with
     * capitals are never chosen.
     */
    public static String pick(final String typed, final List<String> suggestions, final Words words) {
        return pick(typed, suggestions, words, NEED, NO_PAIR, NEED_ALONE);
    }

    /** The same with other thresholds, for measuring. */
    public static String pick(final String typed, final List<String> suggestions, final Words words, final int need,
            final int noPair, final int needAlone) {
        // An accent that was typed was meant, and so was the lack of one beside it.
        if (!plain(typed).equals(typed)) return null;
        final int typedScore = score(typed, words, noPair);
        if (typedScore < 0) return null;
        final boolean typedSeen = words.after(typed) >= 0;
        String best = null;
        int bestScore = 0;
        for (final String other : suggestions) {
            if (other.length() != typed.length() || other.equals(typed) || !plain(other).equals(typed)) continue;
            if (!other.equals(other.toLowerCase(Locale.ROOT))) continue;
            final int score = score(other, words, noPair);
            final int needed = typedSeen || words.after(other) >= 0 ? need : needAlone;
            if (score - typedScore >= needed && (best == null || score > bestScore)) {
                best = other;
                bestScore = score;
            }
        }
        return best;
    }
}
