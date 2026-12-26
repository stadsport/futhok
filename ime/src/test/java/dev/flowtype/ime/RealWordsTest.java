package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import org.junit.Test;

public class RealWordsTest {
    /** A dictionary and taps made up for the test: word to {gap in hundredths, likely after, likely alone}. */
    private static RealWords.Words words(final Object... entries) {
        final Map<String, int[]> map = new HashMap<>();
        for (int i = 0; i < entries.length; i += 2) map.put((String) entries[i], (int[]) entries[i + 1]);
        return new RealWords.Words() {
            @Override public float gap(final String other) { return map.get(other)[0] / 100f; }
            @Override public int after(final String word) { return map.containsKey(word) ? map.get(word)[1] : -1; }
            @Override public int alone(final String word) { return map.containsKey(word) ? map.get(word)[2] : -1; }
        };
    }

    private static int[] n(final int gap, final int after, final int alone) {
        return new int[] {gap, after, alone};
    }

    @Test
    public void aFarMoreLikelyWordWinsWhenTheTapWasAtTheBorder() {
        // The owner's taps: "cab" for "can" at the start of a sentence.
        assertEquals("can", RealWords.pick("cab", Arrays.asList("cab", "can", "van"),
                words("cab", n(0, -1, 99), "can", n(11, -1, 178), "van", n(95, -1, 129))));
    }

    @Test
    public void theSameWordsStayWhenTheTapWasInTheMiddleOfItsKey() {
        assertNull(RealWords.pick("cab", Arrays.asList("cab", "can"), words("cab", n(0, -1, 99), "can", n(60, -1, 178))));
        assertNull("however likely the other is", RealWords.pick("cab", Arrays.asList("cab", "can"),
                words("cab", n(0, -1, 20), "can", n(101, 250, 250))));
    }

    @Test
    public void aLittleMoreLikelyIsNotEnough() {
        assertNull(RealWords.pick("gone", Arrays.asList("gone", "home"), words("gone", n(0, -1, 137), "home", n(5, -1, 160))));
    }

    @Test
    public void theWordBeforeCounts() {
        // Seen after the word before against never seen after it.
        assertEquals("home", RealWords.pick("gone", Arrays.asList("gone", "home"),
                words("gone", n(0, -1, 137), "home", n(5, 140, 160))));
        assertNull("the typed word is the one that goes with the word before", RealWords.pick("gone", Arrays.asList("gone", "home"),
                words("gone", n(0, 150, 100), "home", n(5, -1, 200))));
    }

    @Test
    public void namesAndWordsOfAnotherLengthAreNeverChosen() {
        assertNull(RealWords.pick("cab", Arrays.asList("Can", "cans"), words("cab", n(0, -1, 99), "Can", n(5, -1, 250), "cans", n(5, -1, 250))));
    }

    @Test
    public void theBestOfTheFirstFewIsTaken() {
        final RealWords.Words words = words("cab", n(0, -1, 60), "cap", n(10, -1, 130), "can", n(10, -1, 178),
                "a", n(0, 0, 0), "b", n(0, 0, 0), "car", n(0, -1, 250));
        assertEquals("can", RealWords.pick("cab", Arrays.asList("cap", "can"), words));
        assertEquals("only the first four of its length are looked at", "can",
                RealWords.pick("cab", Arrays.asList("cap", "can", "cub", "cob", "car"),
                        words("cab", n(0, -1, 60), "cap", n(10, -1, 130), "can", n(10, -1, 178), "cub", n(90, -1, 1),
                                "cob", n(90, -1, 1), "car", n(0, -1, 250))));
    }

    @Test
    public void noAnswerWithoutTapsOrAWord() {
        assertTrue(Float.isNaN(RealWords.margin(Float.NaN, -1, 99, -1, 178)));
        assertTrue(Float.isNaN(RealWords.margin(0.1f, -1, -1, -1, 178)));
        assertTrue(Float.isNaN(RealWords.margin(0.1f, -1, 99, -1, -1)));
        assertEquals(178 - 99 - (40 + 15), RealWords.margin(0.1f, -1, 99, -1, 178), 0.01f);
    }
}
