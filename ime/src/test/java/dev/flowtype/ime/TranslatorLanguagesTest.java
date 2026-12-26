package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TranslatorLanguagesTest {
    private final TranslatorLanguages mSpanish = TranslatorLanguages.of("en", "es");

    @Test
    public void picksALanguageOnEitherSide() {
        assertEquals("en>fr", mSpanish.with(false, "fr").toString());
        assertEquals("fr>en", mSpanish.with(true, "fr").toString());
        assertEquals("zh>en", mSpanish.swapped().with(true, "zh").toString());
        assertEquals("en>zh", mSpanish.swapped().with(false, "zh").toString());
        assertEquals(mSpanish, mSpanish.with(true, "en"));
        assertEquals(mSpanish, mSpanish.with(false, "xx"));
    }

    @Test
    public void pickingTheOtherSidesLanguageSwaps() {
        assertEquals("es>en", mSpanish.with(false, "en").toString());
        assertEquals("es>en", mSpanish.with(true, "es").toString());
        assertEquals(mSpanish, mSpanish.swapped().swapped());
    }

    @Test
    public void oneSideIsAlwaysEnglish() {
        // Only pairs with English were tested, so no other can be reached or loaded.
        for (final String from : TranslatorLanguages.all()) {
            for (final String to : TranslatorLanguages.all()) {
                final TranslatorLanguages pair = TranslatorLanguages.of(from, to);
                for (final String picked : TranslatorLanguages.all()) {
                    for (final boolean left : new boolean[] { true, false }) {
                        final TranslatorLanguages next = pair.with(left, picked);
                        assertNotEquals(next.toString(), "en".equals(next.from), "en".equals(next.to));
                        assertEquals(picked, left ? next.from : next.to);
                    }
                }
            }
        }
        assertEquals("en>es", TranslatorLanguages.of("fr", "es").toString());
        assertEquals("en>es", TranslatorLanguages.of("en", "tlh").toString());
    }

    @Test
    public void theSpeechModelKnowsAllButChinese() {
        assertNull(mSpanish.ownSpeechModel());
        assertNull(mSpanish.swapped().ownSpeechModel());
        assertNull(mSpanish.with(false, "zh").ownSpeechModel());
        assertEquals("zh", mSpanish.with(true, "zh").ownSpeechModel());
    }

    @Test
    public void beforeTheFirstUnlockItIsEnglishToSpanish() {
        assertEquals(mSpanish, TranslatorLanguages.load(FlowPrefs.LOCKED));
        assertTrue(mSpanish.typesEnglish());
        assertFalse(mSpanish.swapped().typesEnglish());
    }
}
