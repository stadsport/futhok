package dev.flowtype.typingeval;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.List;
import java.util.Random;
import org.junit.Test;

/**
 * FlowType's gesture decoder (native gesture_policy.cpp), run through LatinIME's engine on this
 * computer with the dictionary the app ships.
 */
public class GestureDecoderTest {
    private static final File DICTIONARY = new File(System.getProperty("flowtype.dictionary"));

    private static List<String> decode(Layout layout, String word, String previous, Swipes.Params params,
                                       long seed) {
        try (LatinSuggester suggester = new LatinSuggester(DICTIONARY, layout, LatinSuggester.MODEST_THRESHOLD)) {
            return suggester.swipe(previous, Swipes.swipe(layout, word, new Random(seed), params));
        }
    }

    private static void assertFirst(Layout layout, String word, Swipes.Params params) {
        List<String> found = decode(layout, word, null, params, 1);
        assertTrue(word + ": " + found, !found.isEmpty() && found.get(0).equalsIgnoreCase(word));
    }

    @Test
    public void perfectSwipesComeFirst() {
        for (String word : new String[] {"hello", "keyboard", "about", "they", "were", "ask", "quickly", "typing"}) {
            assertFirst(Layout.cover(), word, Swipes.Params.exact());
        }
    }

    @Test
    public void repeatedLettersInsideAndAtTheEnd() {
        assertFirst(Layout.cover(), "letter", Swipes.Params.exact());
        assertFirst(Layout.cover(), "all", Swipes.Params.exact());
    }

    @Test
    public void wordsWithoutAKeyForEveryCharacter() {
        List<String> found = decode(Layout.cover(), "dont", null, Swipes.Params.exact(), 1);
        assertTrue(found.toString(), found.subList(0, Math.min(3, found.size())).contains("don't"));
    }

    @Test
    public void eitherCopyOfARepeatedKeyWorks() {
        Layout dup = Layout.split(true);
        // Swipes aim at either g at random; several seeds reach both copies.
        for (long seed = 1; seed <= 6; seed++) {
            List<String> found = decode(dup, "going", null, Swipes.Params.exact(), seed);
            assertEquals("seed " + seed, "going", found.get(0));
        }
    }

    @Test
    public void noisySwipesAreMostlyRight() {
        Random random = new Random(7);
        String[] words = {"people", "because", "through", "question", "different", "morning", "remember",
                "something", "together", "family"};
        int right = 0;
        try (LatinSuggester suggester = new LatinSuggester(DICTIONARY, Layout.cover(), LatinSuggester.MODEST_THRESHOLD)) {
            for (int round = 0; round < 3; round++) {
                for (String word : words) {
                    List<String> found = suggester.swipe(null, Swipes.swipe(Layout.cover(), word, random, new Swipes.Params()));
                    if (!found.isEmpty() && found.get(0).equals(word)) right++;
                }
            }
        }
        assertTrue(right + " of 30", right >= 27);
    }

    @Test
    public void thePreviousWordHelps() {
        // "three" and "the" share a nearly straight path; context decides.
        List<String> alone = decode(Layout.cover(), "three", null, Swipes.Params.exact(), 1);
        List<String> afterNumber = decode(Layout.cover(), "three", "or", Swipes.Params.exact(), 1);
        assertTrue(alone.contains("three"));
        assertTrue(afterNumber.indexOf("three") <= alone.indexOf("three"));
    }
}
