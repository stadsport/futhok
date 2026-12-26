package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class SpaceSlipsTest {
    /** One row of letters 100 wide and 160 tall from y = 400, a gap of 20, and the spacebar under c to n. */
    private static final String ROW = "zxcvbnm";
    private static final TapFit.Keys KEYS = (code, x, y, out) -> {
        if (code == ' ') {
            out[0] = 400;
            out[1] = 660;
            out[2] = 400;
            out[3] = 160;
            return true;
        }
        final int i = ROW.indexOf(code);
        if (i < 0) {
            // Any other letter: a key in the row above.
            out[0] = 50;
            out[1] = 300;
            out[2] = 100;
            out[3] = 160;
            return true;
        }
        out[0] = i * 100 + 50;
        out[1] = 480;
        out[2] = 100;
        out[3] = 160;
        return true;
    };

    private static SpaceSlips.Words words(final Object... entries) {
        final Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < entries.length; i += 2) map.put((String) entries[i], (Integer) entries[i + 1]);
        return new SpaceSlips.Words() {
            @Override public int alone(final String word) { return map.getOrDefault(word, -1); }
            @Override public int after(final String first, final String second) { return map.getOrDefault(first + " " + second, -1); }
        };
    }

    /** Taps for [typed]: the letter at [low] at the bottom edge of its key, the others in the middle of theirs. */
    private static int[][] taps(final String typed, final int low) {
        final int[][] t = new int[2][typed.length()];
        final float[] k = new float[4];
        for (int i = 0; i < typed.length(); i++) {
            KEYS.key(typed.charAt(i), 0, 0, k);
            t[0][i] = (int) k[0];
            t[1][i] = i == low ? (int) (k[1] + k[3] / 2 - 2) : (int) k[1];
        }
        return t;
    }

    private static String pick(final String typed, final int low, final SpaceSlips.Words words) {
        final int[][] t = taps(typed, low);
        return SpaceSlips.pick(typed, t[0], t[1], KEYS, words);
    }

    @Test
    public void aLowTapOverTheSpacebarBetweenTwoWordsThatGoTogether() {
        assertEquals("went to", pick("wentvto", 4, words("went", 150, "to", 220, "went to", 180)));
    }

    @Test
    public void theSameLettersTappedInTheMiddleOfTheKeyStay() {
        assertNull(pick("wentvto", -1, words("went", 150, "to", 220, "went to", 180)));
    }

    @Test
    public void bothPartsMustBeWords() {
        assertNull(pick("wentvto", 4, words("went", 150)));
        assertNull(pick("wentvto", 4, words("to", 220)));
    }

    @Test
    public void wordsNotSeenTogetherMustBothBeCommon() {
        assertEquals("said that", pick("saidcthat", 4, words("said", 170, "that", 200)));
        assertNull(pick("saidcthat", 4, words("said", 170, "that", 60)));
        assertEquals("seen together, a rare word will do", "said that",
                pick("saidcthat", 4, words("said", 170, "that", 60, "said that", 90)));
    }

    @Test
    public void iGetsItsCapitalAndOtherSingleLettersAreNotWords() {
        assertEquals("I will", pick("ibwill", 1, words("I", 230, "will", 190, "I will", 200)));
        assertNull(pick("ebwill", 1, words("e", 100, "will", 190)));
    }

    @Test
    public void aKeyAwayFromTheSpacebarIsNeverASpace() {
        // z is at the left edge, more than half a key from the bar.
        assertTrue(SpaceSlips.low('v', 350, 555, KEYS));
        assertFalse(SpaceSlips.low('z', 50, 555, KEYS));
        assertFalse("a row further up", SpaceSlips.low('a', 350, 375, KEYS));
        assertFalse("not low enough", SpaceSlips.low('v', 350, 520, KEYS));
        assertTrue("in the gap under the key", SpaceSlips.low('v', 350, 570, KEYS));
    }

    @Test
    public void theFirstLetterKeepsItsCapital() {
        assertEquals("Went to", SpaceSlips.withCapital("Wentvto", "went to"));
        assertEquals("went to", SpaceSlips.withCapital("wentvto", "went to"));
    }
}
