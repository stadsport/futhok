package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class TapFitTest {
    /** One row of keys 100 wide and 160 high: a at 0, s at 100, d at 200; "g" is on both ends of a split. */
    private static final TapFit.Keys KEYS = (code, x, y, out) -> {
        final float centre;
        switch (code) {
            case 'a': centre = 50; break;
            case 's': centre = 150; break;
            case 'd': centre = 250; break;
            case 'g': centre = x < 1000 ? 450 : 1650; break;
            case 'h': centre = 1750; break;
            default: return false;
        }
        out[0] = centre;
        out[1] = 80;
        out[2] = 100;
        out[3] = 160;
        return true;
    };

    private static float gap(final String typed, final String correction, final int... xs) {
        final int[] ys = new int[xs.length];
        java.util.Arrays.fill(ys, 80);
        return TapFit.gap(typed, correction, xs, ys, KEYS);
    }

    @Test
    public void aSlipAtTheBorderFitsBothKeys() {
        assertEquals(0f, gap("sad", "dad", 200, 50, 250), 0.001f);
        assertEquals("just inside the wrong key", 0.1f, gap("sad", "dad", 195, 50, 250), 0.011f);
    }

    @Test
    public void aTapInTheMiddleOfItsKeyDoesNot() {
        assertEquals(1f, gap("sad", "dad", 150, 50, 250), 0.001f);
        assertEquals("two keys away", 4f, gap("aad", "dad", 50, 50, 250), 0.001f);
    }

    @Test
    public void onlyTheLettersThatDifferCount() {
        assertEquals("the a is far off its key, but it is an a either way", 0f, gap("sad", "dad", 200, 99, 250), 0.001f);
        assertEquals("the average of the two", 0.5f, gap("ss", "dd", 200, 150), 0.001f);
        assertEquals("capitals are the same key", 0f, gap("Sad", "dad", 200, 50, 250), 0.001f);
    }

    @Test
    public void aLetterOnBothHalvesCountsWhereItWasTapped() {
        assertEquals(0f, gap("h", "g", 1700), 0.001f);
    }

    @Test
    public void unknownWithoutAnAnswer() {
        assertTrue("another length", Float.isNaN(gap("sad", "said", 150, 50, 250)));
        assertTrue("no such key", Float.isNaN(gap("sad", "sax", 150, 50, 250)));
        assertTrue("a key pressed without a place, as from a screen reader", Float.isNaN(gap("sad", "dad", -1, -1, -1)));
        assertTrue("only capitals differ", Float.isNaN(gap("sad", "Sad", 150, 50, 250)));
        assertTrue("fewer taps than letters", Float.isNaN(gap("sad", "dad", 150)));
    }

    @Test
    public void bolderForSlipsMoreCarefulForWordsTypedOnTheirKeys() {
        final float usual = 0.185f;
        assertEquals(0f, TapFit.threshold(usual, 0.1f), 0f);
        assertEquals(0f, TapFit.threshold(usual, TapFit.BOLD_GAP), 0f);
        assertEquals(0.125f, TapFit.threshold(usual, 0.45f), 0.001f);
        assertEquals(0.25f, TapFit.threshold(usual, TapFit.CAREFUL_GAP), 0.001f);
        assertEquals(0.25f, TapFit.threshold(usual, 3f), 0.001f);
        assertEquals("as before", usual, TapFit.threshold(usual, TapFit.UNKNOWN), 0f);
    }

    @Test
    public void autocorrectTurnedOffStaysOff() {
        assertEquals(Float.MAX_VALUE, TapFit.threshold(Float.MAX_VALUE, 0f), 0f);
        assertEquals("and set to always, always", Float.NEGATIVE_INFINITY, TapFit.threshold(Float.NEGATIVE_INFINITY, 2f), 0f);
    }
}
