package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ApostrophesTest {
    @Test
    public void aloneItIsAlwaysCapital() {
        for (final String previous : new String[] {null, "and", "the", "my"}) assertEquals("I", Apostrophes.fix("i", previous));
        assertNull("already right", Apostrophes.fix("I", null));
    }

    @Test
    public void idIsIdAfterWordsThatNameOne() {
        for (final String previous : new String[] {"my", "your", "the", "photo", "voter", "user", "an", "caller", "work", "game", "student", "player", "her", "can", "zxqv"}) {
            assertNull(previous, Apostrophes.fix("id", previous));
        }
    }

    @Test
    public void elsewhereItIsShortForIWould() {
        for (final String previous : new String[] {null, "and", "but", "so", "think", "if", "Honestly", "yeah", "tomorrow", "lol", "because", "maybe", "that"}) {
            assertEquals(previous, "I'd", Apostrophes.fix("id", previous));
        }
        assertEquals("at the start of a sentence", "I'd", Apostrophes.fix("Id", null));
    }

    @Test
    public void nothingElseIsTouched() {
        for (final String typed : new String[] {"ID", "iD", "ids", "in", "a", "", "I'd", "im"}) assertNull(typed, Apostrophes.fix(typed, "and"));
        assertTrue(Apostrophes.handles("id"));
        assertFalse(Apostrophes.handles("in"));
    }

    @Test
    public void someAreNearlyAlwaysContractions() {
        for (final String previous : new String[] {null, "i", "the", "know"}) {
            assertEquals("can't", Apostrophes.fix("cant", previous));
            assertEquals("won't", Apostrophes.fix("wont", previous));
            assertEquals("what's", Apostrophes.fix("whats", previous));
            assertEquals("how's", Apostrophes.fix("hows", previous));
        }
        assertNull("as was his wont", Apostrophes.fix("wont", "his"));
        assertEquals("What's", Apostrophes.fix("Whats", null));
    }

    @Test
    public void theOthersGoByTheWordBefore() {
        final String[][] fixed = {{"ill", "and", "I'll"}, {"ill", "tomorrow", "I'll"}, {"ill", null, "I'll"}, {"Ill", null, "I'll"},
                {"hell", "think", "he'll"}, {"hell", "if", "he'll"}, {"shed", "because", "she'd"}, {"shed", null, "she'd"},
                {"shell", "hope", "she'll"}, {"wed", "so", "we'd"}, {"Wed", null, "We'd"}, {"lets", null, "let's"}, {"Lets", null, "Let's"}};
        for (final String[] f : fixed) assertEquals(f[1] + " " + f[0], f[2], Apostrophes.fix(f[0], f[1]));
        final String[][] kept = {{"ill", "feeling"}, {"ill", "was"}, {"ill", "mentally"}, {"ill", "or"}, {"hell", "the"}, {"hell", "like"}, {"hell", "oh"},
                {"hell", "and"}, {"hell", "yeah"}, {"hell", null}, {"shed", "the"}, {"shed", "and"}, {"shed", "tool"}, {"shell", "a"}, {"shell", null},
                {"Shell", "think"}, {"wed", "were"}, {"wed", "on"}, {"Wed", "until"}, {"lets", "she"}, {"lets", "it"}, {"lets", "which"}};
        for (final String[] k : kept) assertNull(k[1] + " " + k[0], Apostrophes.fix(k[0], k[1]));
    }

    @Test
    public void wordsThatAreMostlyMeantAsTypedStay() {
        for (final String typed : new String[] {"its", "were", "well", "SHED", "ILL", "CANT", "cants", "shells"}) assertNull(typed, Apostrophes.fix(typed, "and"));
    }
}
