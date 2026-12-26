package dev.flowtype.ime;

import java.util.List;
import java.util.Locale;

/**
 * One real word typed for another, as "cab" for "can" (docs/phases/phase-9.md, task 3). Upstream never
 * changes a word the dictionary knows. This changes it when both hold: the taps fit the other word
 * nearly as well ({@link TapFit#gap}), and after the word before, the other word is far more likely.
 * The more the taps were on the typed keys, the more likely it has to be. Plain numbers only, so the
 * measuring harness runs the same code.
 */
public final class RealWords {
    private RealWords() {}

    /** What the dictionary and the taps say about a word. Probabilities are the dictionary's own, 0 to 255, -1 for none. */
    public interface Words {
        /** {@link TapFit#gap} between the typed word and this one. */
        float gap(String other);

        /** How likely the word is after the word before; -1 if the dictionary has no such pair. */
        int after(String word);

        /** How likely the word is by itself; -1 if it isn't in the dictionary. */
        int alone(String word);
    }

    /** This many words of the typed word's length are looked at, best first. */
    static final int CANDIDATES = 4;
    /** Beyond this gap the taps were on the typed keys. */
    static final float MOST_GAP = 1.0f;
    /** The other word must be this much more likely with the taps on the border, */
    static final int NEED = 40;
    /** and this much more for each whole unit of gap. */
    static final int NEED_PER_GAP = 150;
    /** A word the dictionary hasn't seen after the word before counts as this much less likely than by itself. */
    static final int NO_PAIR = 45;

    /**
     * How much more likely the other word is than it has to be; from 0 up, the typed word is changed.
     * NaN if there is no answer.
     */
    static float margin(final float gap, final int typedAfter, final int typedAlone, final int otherAfter,
            final int otherAlone) {
        if (Float.isNaN(gap) || gap > MOST_GAP || typedAlone < 0 || otherAlone < 0) return Float.NaN;
        final int typed = typedAfter >= 0 ? typedAfter : typedAlone - NO_PAIR;
        final int other = otherAfter >= 0 ? otherAfter : otherAlone - NO_PAIR;
        return other - typed - (NEED + NEED_PER_GAP * Math.max(0, gap));
    }

    /**
     * The word to change [typed] into, or null to leave it. [typed] is a dictionary word in lowercase;
     * [suggestions] are the engine's, best first, as the dictionary spells them. Names and other words
     * with capitals are never chosen.
     */
    public static String pick(final String typed, final List<String> suggestions, final Words words) {
        String best = null;
        float bestMargin = 0;
        int looked = 0;
        for (final String other : suggestions) {
            if (other.length() != typed.length() || other.equalsIgnoreCase(typed)) continue;
            if (looked++ >= CANDIDATES) break;
            if (!other.equals(other.toLowerCase(Locale.ROOT))) continue;
            final float margin = margin(words.gap(other), words.after(typed), words.alone(typed), words.after(other),
                    words.alone(other));
            if (margin >= 0 && (best == null || margin > bestMargin)) {
                best = other;
                bestMargin = margin;
            }
        }
        return best;
    }
}
