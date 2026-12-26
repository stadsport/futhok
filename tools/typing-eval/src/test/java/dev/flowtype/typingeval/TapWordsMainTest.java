package dev.flowtype.typingeval;

import static org.junit.Assert.assertEquals;

import dev.flowtype.typingeval.TapWordsMain.Outcome;
import org.junit.Test;

public class TapWordsMainTest {
    @Test
    public void whatHappenedToAWord() {
        assertEquals(Outcome.RIGHT, TapWordsMain.outcome("pick", "pick", "pick", true));
        assertEquals(Outcome.FALSE_CORRECTION, TapWordsMain.outcome("pick", "pick", "puck", true));
        assertEquals(Outcome.FIXED, TapWordsMain.outcome("pick", "pivj", "pick", false));
        assertEquals(Outcome.MISCORRECTED, TapWordsMain.outcome("give", "tive", "five", false));
        assertEquals(Outcome.LEFT_NOT_A_WORD, TapWordsMain.outcome("pick", "pivj", "pivj", false));
        assertEquals("never changed today", Outcome.LEFT_REAL_WORD, TapWordsMain.outcome("can", "cab", "cab", true));
    }
}
