package dev.flowtype.typingeval;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.Test;

/** Spanish in the measurements: the ñ key, and accents the keyboard has to add. */
public class SpanishTest {
    private static final String ENYE = "\u00f1";

    /** An engine that commits what it is told to for a typed word, and otherwise the word as typed. */
    private static final class Fake implements Suggester {
        private final java.util.Map<String, String> commits;
        Fake(java.util.Map<String, String> commits) { this.commits = commits; }
        @Override public List<String> predict(String previousWord) { return List.of(); }
        @Override public List<String> suggest(String previousWord, String typed, int[] xs, int[] ys) {
            return commits.containsKey(typed) ? List.of(commits.get(typed)) : List.of();
        }
        @Override public String commit(String previousWord, String typed, int[] xs, int[] ys) {
            return commits.getOrDefault(typed, typed);
        }
        @Override public List<String> swipe(String previousWord, Swipes.Stroke stroke) { return List.of(); }
    }

    @Test
    public void theSpanishLayoutsHaveTheirOwnLetterAfterL() {
        for (Layout layout : new Layout[] {Layout.coverSpanish(), Layout.splitSpanish()}) {
            Layout.Key enye = layout.keyFor(ENYE.charAt(0)), l = layout.keyFor('l');
            assertNotNull(layout.name, enye);
            assertEquals(layout.name, l.x + l.width, enye.x);
            assertEquals(layout.name, l.y, enye.y);
            assertTrue(layout.name, enye.x + enye.width <= layout.width);
        }
        assertEquals(0, Layout.coverSpanish().keyFor('a').x);
    }

    @Test
    public void theSplitHalvesKeepToTheirSides() {
        Layout layout = Layout.splitSpanish();
        for (Layout.Key key : layout.keys) {
            boolean left = key.x + key.width <= Math.round(0.4f * layout.width) + 1;
            boolean right = key.x >= Math.round(0.6f * layout.width) - 1;
            assertTrue(String.valueOf((char) key.code), left || right);
        }
    }

    @Test
    public void aLetterWithAnAccentIsTypedOnItsPlainKey() {
        Layout spanish = Layout.coverSpanish(), english = Layout.cover();
        assertEquals("esta", spanish.plain("est\u00e1"));
        assertEquals("a" + ENYE + "o", spanish.plain("a" + ENYE + "o"));
        assertEquals("ano", english.plain("a" + ENYE + "o"));
        assertEquals(spanish.keyFor('a'), spanish.keyFor('\u00e1'));
        assertEquals("ping" + "uino", spanish.plain("ping\u00fcino"));
    }

    @Test
    public void spanishSentencesKeepTheirAccentsAndEnglishOnesAreAsBefore() {
        assertEquals(Arrays.asList("d\u00f3nde", "est\u00e1", "el", "ni" + ENYE + "o"),
                Sentences.words("\u00bfD\u00f3nde est\u00e1 el ni" + ENYE + "o?", true));
        assertNull(Sentences.words("\u00bfD\u00f3nde est\u00e1 el ni" + ENYE + "o?", false));
        assertNull(Sentences.words("Tengo 3 gatos en casa.", true));
        assertNull(Sentences.words("\u042d\u0442\u043e \u043d\u0435 \u043f\u043e-\u0438\u0441\u043f\u0430\u043d\u0441\u043a\u0438", true));
        assertEquals(Arrays.asList("it's", "a", "test"), Sentences.words("It's a test.", false));
        assertTrue(Sentences.letters("est\u00e1"));
    }

    @Test
    public void anAccentTheKeyboardAddsCountsAsAddedAndOneItLeavesOffDoesNot() {
        List<List<String>> sentences = List.of(Arrays.asList("est\u00e1", "aqu\u00ed", "todo"));
        Measurements.Autocorrect a = Measurements.autocorrect(new Fake(java.util.Map.of("esta", "est\u00e1")),
                Layout.coverSpanish(), sentences, 1, 0, 0);
        assertEquals(3, a.words);
        assertEquals(0, a.letterErrors);
        assertEquals(2, a.accented);
        assertEquals(1, a.accentsRestored);
        assertEquals(1, a.accentsInStrip);
        assertEquals(1, a.clean);
        assertEquals(0, a.typos);
        assertEquals(2.0 / 3, a.wordAccuracyAfter(), 1e-9);
        assertEquals(0, a.accentsWronglyAdded);
        assertEquals(1, a.accentWords.get("est\u00e1")[1]);
        assertEquals(0, a.accentWords.get("aqu\u00ed")[1]);
    }

    @Test
    public void aWordWithALetterThatHasNoKeyIsSkipped() {
        Layout layout = Layout.coverSpanish();
        assertTrue(layout.types("est\u00e1"));
        assertTrue(!layout.types("s\u00f8ren"));
        Measurements.Autocorrect a = Measurements.autocorrect(new Fake(java.util.Map.of()), layout,
                List.of(Arrays.asList("s\u00f8ren", "casa")), 1, 0, 0);
        assertEquals(1, a.words);
    }

    @Test
    public void anAccentPutOnAWordThatHasNoneIsCounted() {
        List<List<String>> sentences = List.of(Arrays.asList("esta", "casa"));
        Measurements.Autocorrect a = Measurements.autocorrect(new Fake(java.util.Map.of("esta", "est\u00e1")),
                Layout.coverSpanish(), sentences, 1, 0, 0);
        assertEquals(2, a.clean);
        assertEquals(1, a.falseCorrections);
        assertEquals(1, a.accentsWronglyAdded);
        assertEquals(0, a.accentWords.get("esta")[1]);
    }

    @Test
    public void aSwipeGoesOverThePlainLetterAndOverTheSpanishOne() {
        Layout layout = Layout.coverSpanish();
        assertEquals("ma" + ENYE + "an", Swipes.aimLetters("ma" + ENYE + "\u00e1n", layout));
        assertEquals("esta", Swipes.aimLetters("est\u00e1", layout));
        assertEquals("est", Swipes.aimLetters("est\u00e1"));
        assertNotNull(Swipes.swipe(layout, "a" + ENYE + "o", new Random(1), new Swipes.Params()));
    }
}
