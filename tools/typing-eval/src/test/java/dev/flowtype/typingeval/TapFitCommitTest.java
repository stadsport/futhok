package dev.flowtype.typingeval;

import static org.junit.Assert.assertEquals;

import java.io.File;
import org.junit.Test;

/** Autocorrect with the shipped dictionary goes by where the taps landed (docs/phases/phase-9.md, task 2). */
public class TapFitCommitTest {
    private final Layout layout = Layout.cover();

    /** Taps for [typed]: each letter that differs from [meant] lands [share] of the way to the key meant. */
    private int[][] taps(String typed, String meant, float share) {
        int[][] at = LatinSuggester.exactTouches(layout, typed), to = LatinSuggester.exactTouches(layout, meant);
        for (int i = 0; i < typed.length(); i++) {
            at[0][i] += Math.round((to[0][i] - at[0][i]) * share);
            at[1][i] += Math.round((to[1][i] - at[1][i]) * share);
        }
        return at;
    }

    private String commit(String typed, String meant, float share, boolean tapFit) {
        System.setProperty("typingeval.tapfit", Boolean.toString(tapFit));
        try (LatinSuggester suggester = new LatinSuggester(new File(System.getProperty("flowtype.dictionary")), layout,
                LatinSuggester.MODEST_THRESHOLD)) {
            int[][] taps = taps(typed, meant, share);
            return suggester.commit("can", typed, taps[0], taps[1]);
        } finally {
            System.clearProperty("typingeval.tapfit");
        }
    }

    @Test
    public void twoSlipsAtTheKeysEdgesAreFixed() {
        // The owner's taps: left as typed before.
        assertEquals("ypi", commit("ypi", "you", 0.45f, false));
        assertEquals("you", commit("ypi", "you", 0.45f, true));
    }

    private String commitFirst(String typed, String meant, float share, boolean realWords) {
        System.setProperty("typingeval.realwords", Boolean.toString(realWords));
        try (LatinSuggester suggester = new LatinSuggester(new File(System.getProperty("flowtype.dictionary")), layout,
                LatinSuggester.MODEST_THRESHOLD)) {
            int[][] taps = taps(typed, meant, share);
            return suggester.commit(null, typed, taps[0], taps[1]);
        } finally {
            System.clearProperty("typingeval.realwords");
        }
    }

    @Test
    public void aRealWordTypedForAFarMoreLikelyOneIsChanged() {
        // The owner's taps, at the start of a sentence: never changed before.
        assertEquals("cab", commitFirst("cab", "can", 0.45f, false));
        assertEquals("can", commitFirst("cab", "can", 0.45f, true));
    }

    @Test
    public void theSameWordTypedOnItsKeysIsKept() {
        assertEquals("cab", commitFirst("cab", "can", 0f, true));
        assertEquals("and the likelier word is never touched", "can", commitFirst("can", "cab", 0.45f, true));
    }

    @Test
    public void theSameLettersTypedOnTheirKeysAreLeftAlone() {
        assertEquals("ypi", commit("ypi", "you", 0f, true));
    }
}
