package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class AccentTwinsTest {
    private static final String ESTA = "est\u00e1", MAS = "m\u00e1s", ANO = "a\u00f1o";

    /** A dictionary: how likely each word is alone, and after the word before where it has been seen there. */
    private static AccentTwins.Words words(final Map<String, Integer> alone, final Map<String, Integer> after) {
        return new AccentTwins.Words() {
            @Override public int after(final String word) { return after.getOrDefault(word, -1); }
            @Override public int alone(final String word) { return alone.getOrDefault(word, -1); }
        };
    }

    private static Map<String, Integer> map(final Object... kv) {
        final Map<String, Integer> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Integer) kv[i + 1]);
        return m;
    }

    private static final Map<String, Integer> ALONE = map("esta", 180, ESTA, 188, "mas", 117, MAS, 188);
    private static final List<String> FOUND = Arrays.asList("esta", ESTA, "este", "Est\u00e1");

    @Test
    public void theWordBeforeDecides() {
        // "ella está": seen. "ella esta": not.
        assertEquals(ESTA, AccentTwins.pick("esta", FOUND, words(ALONE, map(ESTA, 200))));
        // "en esta": the plain word is the one seen.
        assertNull(AccentTwins.pick("esta", FOUND, words(ALONE, map("esta", 200))));
        // Both seen: the likelier one.
        assertEquals(ESTA, AccentTwins.pick("esta", FOUND, words(ALONE, map("esta", 150, ESTA, 190))));
        assertNull(AccentTwins.pick("esta", FOUND, words(ALONE, map("esta", 190, ESTA, 150))));
    }

    @Test
    public void withNoWordBeforeTheTwinMustBeFarLikelier() {
        // "está" is a little likelier than "esta" by itself: not enough to go by.
        assertNull(AccentTwins.pick("esta", FOUND, words(ALONE, map())));
        assertNull(AccentTwins.pick("esta", FOUND, words(map("esta", 190, ESTA, 180), map())));
        assertEquals(MAS, AccentTwins.pick("mas", Arrays.asList(MAS), words(ALONE, map())));
    }

    @Test
    public void aPairSeenBeatsAWordOnlyKnownAlone() {
        // The twin is likelier alone, but only the typed word has been seen after the word before.
        assertNull(AccentTwins.pick("esta", FOUND, words(ALONE, map("esta", 160))));
    }

    @Test
    public void anAccentThatWasTypedStays() {
        assertNull(AccentTwins.pick(ESTA, Arrays.asList("esta", ESTA), words(ALONE, map("esta", 250))));
    }

    @Test
    public void onlyTwinsCount() {
        // Another word, a name with a capital, a word of another length, and ñ, which is no accent.
        assertNull(AccentTwins.pick("esta", Arrays.asList("este", "Est\u00e1", "est\u00e1n"),
                words(map("esta", 100, "este", 250, "Est\u00e1", 250, "est\u00e1n", 250), map())));
        assertNull(AccentTwins.pick("ano", Arrays.asList(ANO), words(map("ano", 72, ANO, 159), map())));
    }

    @Test
    public void aWordTheDictionaryLacksIsLeftToAutocorrect() {
        assertNull(AccentTwins.pick("tambien", Arrays.asList("tambi\u00e9n"), words(map("tambi\u00e9n", 162), map())));
    }

    @Test
    public void plainKeepsTheSpanishLetter() {
        assertEquals("esta", AccentTwins.plain(ESTA));
        assertEquals("pinguino", AccentTwins.plain("ping\u00fcino"));
        assertEquals(ANO, AccentTwins.plain(ANO));
        assertEquals("hello", AccentTwins.plain("hello"));
    }
}
