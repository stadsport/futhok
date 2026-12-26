package dev.flowtype.typingeval;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.Test;

public class MeasurementsTest {
    private final Layout layout = Layout.cover();

    /** A fake engine: fixed predictions per previous word and fixed completions per prefix. */
    private static final class Fake implements Suggester {
        final Map<String, List<String>> predictions;
        final Map<String, List<String>> completions;
        final Map<String, String> corrections;
        final List<String> committed = new ArrayList<>();

        Fake(Map<String, List<String>> predictions, Map<String, List<String>> completions,
             Map<String, String> corrections) {
            this.predictions = predictions;
            this.completions = completions;
            this.corrections = corrections;
        }

        @Override public List<String> predict(String previousWord) {
            return predictions.getOrDefault(String.valueOf(previousWord), List.of());
        }

        @Override public List<String> suggest(String previousWord, String typed, int[] xs, int[] ys) {
            return completions.getOrDefault(typed, List.of());
        }

        @Override public String commit(String previousWord, String typed, int[] xs, int[] ys) {
            committed.add(typed);
            return corrections.getOrDefault(typed, typed);
        }
    }

    @Test
    public void aNumberRowSitsAboveTheSameLetters() {
        for (Layout plain : List.of(Layout.cover(), Layout.split(true))) {
            Layout with = plain.withNumberRow();
            assertEquals(plain.keys.size() + 10, with.keys.size());
            Layout.Key two = with.keyFor('2'), w = with.keyFor('w');
            assertEquals(w.x, two.x);
            assertEquals(w.width, two.width);
            assertEquals(w.y, two.y + two.height);
            assertEquals(plain.keyFor('w').height, w.height);
            int x = Math.round(two.centerX()), edge = two.height - 5;
            assertEquals('2', with.keyTyped(x, edge, false).code);
            assertEquals('w', with.keyTyped(x, edge, true).code);
            assertEquals('2', with.keyTyped(x, two.height / 2, true).code);
        }
    }

    @Test
    public void keystrokesCountTapsLettersAndSpaces() {
        // "thank": typed t, h, then "thank" appears: 3 keystrokes instead of 6.
        // "you": predicted after "thank" in slot 3: 1 keystroke instead of 4.
        // "all": never suggested: 3 letters + space = 4, same as without.
        Fake fake = new Fake(
                Map.of("thank", List.of("God", "everyone", "you", "goodness")),
                Map.of("th", List.of("the", "thank", "this"), "a", List.of("and")),
                Map.of());
        Measurements.Prediction p = Measurements.prediction(fake, layout, List.of(List.of("thank", "you", "all")));
        assertEquals(3, p.words);
        assertEquals(6 + 4 + 4, p.keystrokesWithout);
        assertEquals(3 + 1 + 4, p.keystrokesWith);
        assertEquals(1 - 8.0 / 14, p.keystrokeSavings(), 1e-9);
        assertEquals(2, p.predictionsChecked); // "you" and "all"; the first word has no previous word
        assertEquals(0, p.top1);
        assertEquals(1, p.top3);
    }

    @Test
    public void suggestionsBeyondTheStripDoNotCount() {
        Fake fake = new Fake(Map.of(), Map.of("a", List.of("an", "and", "as", "at")), Map.of());
        Measurements.Prediction p = Measurements.prediction(fake, layout, List.of(List.of("at")));
        assertEquals(3, p.keystrokesWith);
    }

    @Test
    public void suggestionsMatchIgnoringCase() {
        Fake fake = new Fake(Map.of("null", List.of("I")), Map.of(), Map.of());
        Measurements.Prediction p = Measurements.prediction(fake, layout, List.of(List.of("i")));
        assertEquals(1, p.keystrokesWith);
    }

    @Test
    public void noiselessTypingHasNoTyposAndKeepsWords() {
        Fake fake = new Fake(Map.of(), Map.of(), Map.of("the", "then"));
        Measurements.Autocorrect a = Measurements.autocorrect(fake, layout,
                List.of(List.of("the", "cat", "a", "don't")), 1, 0, 0);
        assertEquals(2, a.words); // "a" is one letter, "don't" has an apostrophe
        assertEquals(0, a.typos);
        assertEquals(2, a.clean);
        assertEquals(1, a.falseCorrections); // "the" became "then"
        assertEquals(0.5, a.wordAccuracyAfter(), 1e-9);
    }

    @Test
    public void typosAreSortedIntoFixedLeftAndMiscorrected() {
        // Huge noise guarantees typos; the fake fixes nothing, so every typo is left as typed.
        Fake fake = new Fake(Map.of(), Map.of(), Map.of());
        Measurements.Autocorrect a = Measurements.autocorrect(fake, layout,
                List.of(List.of("keyboard", "dictionary", "prediction")), 7, 400, 400);
        assertEquals(3, a.words);
        assertEquals(a.typos, a.uncorrected);
        assertEquals(a.words, a.typos + a.clean);
        assertTrue(a.letterErrors > 0);
    }

    @Test
    public void touchesAreRepeatableForASeed() {
        Layout.Key k = layout.keyFor('g');
        int[] a = Measurements.touch(k, new Random(3), 20, 20);
        int[] b = Measurements.touch(k, new Random(3), 20, 20);
        assertEquals(a[0], b[0]);
        assertEquals(a[1], b[1]);
    }

    @Test
    public void layoutPutsKeysWhereQwertyHasThem() {
        assertEquals('q', layout.keyAt(5, 5).code);
        assertEquals('p', layout.keyAt(1079, 10).code);
        assertEquals('a', layout.keyAt(60, 200).code);
        assertEquals('m', layout.keyAt(Math.round(layout.keyFor('m').centerX()), 470).code);
        assertEquals('z', layout.keyAt(0, 479).code); // off the row's left edge: nearest key
        assertEquals(26, layout.keys.size());
        assertNull(layout.keyFor('\''));
    }

    @Test
    public void sentencesBecomeLowercaseWords() {
        assertEquals(List.of("i", "don't", "know", "what's", "up"),
                Sentences.words("I don\u2019t know - what's up?"));
        assertNull(Sentences.words("Call me at 5 o'clock."));   // digits
        assertNull(Sentences.words("We went to Zürich today.")); // other letters
        assertNull(Sentences.words("Yes, sure."));               // too short
    }

    @Test
    public void splitLayoutLeavesAGapInEveryRow() {
        for (String name : new String[] {"split", "split-dup"}) {
            Layout split = Layout.named(name);
            for (int row = 0; row < 3; row++) {
                int y = row * split.keyHeight + split.keyHeight / 2;
                // Nothing between 40% and 60% of the width: the nearest key there is on an edge.
                for (Layout.Key key : split.keys) {
                    if (key.y / split.keyHeight != row) continue;
                    assertTrue(name + " " + (char) key.code, key.x + key.width <= split.width * 0.4 + 1
                            || key.x >= split.width * 0.6 - 1);
                }
                assertEquals(26, split.keys.stream().map(k -> k.code).distinct().count());
            }
        }
    }

    @Test
    public void splitDupRepeatsGAndVOnTheRight() {
        Layout dup = Layout.named("split-dup");
        assertEquals(28, dup.keys.size());
        assertEquals(26, Layout.named("split").keys.size());
        int rightG = 0;
        for (Layout.Key key : dup.keys) {
            if ((key.code == 'g' || key.code == 'v') && key.x > dup.width / 2) rightG++;
        }
        assertEquals(2, rightG);
    }

    @Test
    public void aimingPicksAmongCopiesOnlyWhenThereAreSeveral() {
        Random random = new Random(1);
        assertEquals(layout.keyFor('g'), layout.keyToAimAt('g', random));
        // A single-key letter must not consume randomness (the cover numbers stay the same).
        Random a = new Random(5), b = new Random(5);
        layout.keyToAimAt('k', a);
        assertEquals(a.nextInt(), b.nextInt());
        Layout dup = Layout.named("split-dup");
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int i = 0; i < 50; i++) seen.add(dup.keyToAimAt('g', random).x);
        assertEquals(2, seen.size());
    }
}
