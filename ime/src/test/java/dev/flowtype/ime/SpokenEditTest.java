package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SpokenEditTest {
    private static final String LAST = "Let's meet Tuesday at 3:00. Bring the blue folder, please.";

    private static void check(final String last, final String said, final String result) {
        final SpokenEdit edit = SpokenEdit.of(said, last);
        assertEquals(said, result, edit == null ? null : edit.result);
    }

    @Test
    public void wordsOfTheLastDictationAreSwapped() {
        check(LAST, "Change Tuesday to Wednesday.", "Let's meet Wednesday at 3:00. Bring the blue folder, please.");
        check(LAST, "please replace blue folder with red binder", "Let's meet Tuesday at 3:00. Bring the red binder, please.");
        check(LAST, "Change three to four", "Let's meet Tuesday at 4:00. Bring the blue folder, please.");
        check(LAST, "change the word bring to take", "Let's meet Tuesday at 3:00. Take the blue folder, please.");
        check("Tuesday works. See you tuesday", "swap Tuesday for Friday", "Friday works. See you Friday");
        check("It takes 2 hours", "change two to three", "It takes 3 hours");
        check("We go to Rome to eat", "change Rome to Pisa", "We go to Pisa to eat");
        check(" and then we left", "change and to but", " but then we left");
    }

    @Test
    public void wordsAreTakenOut() {
        check(LAST, "Remove please.", "Let's meet Tuesday at 3:00. Bring the blue folder.");
        check(LAST, "delete blue", "Let's meet Tuesday at 3:00. Bring the folder, please.");
        check(LAST, "take out let's", "Meet Tuesday at 3:00. Bring the blue folder, please.");
        check(LAST, "delete the last sentence", "Let's meet Tuesday at 3:00.");
        check("See you there soon", "delete the last word", "See you there");
        check("Hello", "delete hello", "");
    }

    @Test
    public void withoutTheirWordsInItTheyAreText() {
        for (final String said : new String[] {"Change the oil on Friday", "Change the oil to synthetic", "Remove the snow",
                "Change is good", "Delete my account", "Change Tuesday to Wednesday. And call Ana.", "Let's change Tuesday to Wednesday",
                "Tuesday", "Meet me there"}) {
            assertNull(said, SpokenEdit.of(said, LAST));
        }
        assertNull("half a word is not the word", SpokenEdit.of("change old to new", LAST));
    }

    @Test
    public void scratchThatTakesBackTheLastSentence() {
        SpokenEdit edit = SpokenEdit.of("Scratch that, let's meet at five.", LAST);
        assertEquals("Let's meet Tuesday at 3:00.", edit.kept);
        assertEquals("let's meet at five.", edit.rest);
        edit = SpokenEdit.of("No wait, scratch that. Call me.", "One thing");
        assertEquals("", edit.kept);
        assertEquals("Call me.", edit.rest);
        assertNull("alone it is a command", SpokenEdit.of("Scratch that.", LAST));
        assertEquals("Let's meet at five.", SpokenEdit.withoutTakeBack("Scratch that. Let's meet at five."));
    }

    @Test
    public void whatOnlyMayBeAnEditIsAskedAbout() {
        for (final String said : new String[] {"Actually, make it four.", "No, wait for me.", "Make it Wednesday", "I meant Thursday",
                "Sorry, I mean Ben.", "Change the time to five", "Not Tuesday, Wednesday", "Wait, no, Thursday."}) {
            assertTrue(said, SpokenEdit.mayCorrect(said));
        }
        for (final String said : new String[] {"No problem.", "Sorry I'm late", "Bring a cake.", "Make sure it's closed",
                "Wait for me at the door", "Change is good", "Nothing else",
                "Actually this is a long story about how we went to the lake and then it rained all day and we drove home again"}) {
            assertFalse(said, SpokenEdit.mayCorrect(said));
        }
    }

    @Test
    public void aCorrectionThatIsOnlyRepeatedWasNotTakenIn() {
        assertTrue(SpokenEdit.tookIn("Let's meet at 4:00.", "Actually, make it four."));
        assertFalse(SpokenEdit.tookIn("Let's meet at 3:00. Actually, make it 4.", "Actually, make it four."));
    }
}
