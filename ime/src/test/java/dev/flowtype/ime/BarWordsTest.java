package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** Where the suggestions go around the bar's keys (BarWords). */
public class BarWordsTest {
    private static boolean[] taken(int places, int... at) {
        boolean[] out = new boolean[places];
        for (int i : at) out[i] = true;
        return out;
    }

    @Test
    public void keysAtTheEndsLeaveOneStretch() {
        float[][] free = BarWords.usable(taken(10, 0, 1, 8, 9), 5, 100, 2);
        assertEquals(1, free.length);
        assertEquals(205f, free[0][0], 0.01f);
        assertEquals(600f, free[0][1], 0.01f);
    }

    @Test
    public void aKeyInTheMiddleMakesTwoAndANarrowOneIsLeftEmpty() {
        float[][] free = BarWords.usable(taken(10, 0, 2, 6, 9), 0, 100, 2);
        // Place 1 alone is too narrow; 3 to 5 and 7 to 8 are used.
        assertEquals(2, free.length);
        assertEquals(300f, free[0][0], 0.01f);
        assertEquals(300f, free[0][1], 0.01f);
        assertEquals(700f, free[1][0], 0.01f);
        assertEquals(200f, free[1][1], 0.01f);
    }

    @Test
    public void ifNoStretchIsWideTheWidestIsUsed() {
        float[][] free = BarWords.usable(taken(5, 0, 2, 4), 0, 100, 2);
        assertEquals(1, free.length);
        assertEquals(100f, free[0][0], 0.01f);
        assertEquals(0, BarWords.usable(taken(2, 0, 1), 0, 100, 2).length);
    }

    @Test
    public void threeWordsAndTwoDividersShareOneStretchByWeight() {
        float[][] at = BarWords.place(new float[] {0.3f, 0, 0.4f, 0, 0.3f},
                new float[] {0, 10, 0, 10, 0}, new float[][] {{100, 520}});
        assertEquals(100f, at[0][0], 0.01f);
        assertEquals(150f, at[0][1], 0.01f);
        assertEquals(250f, at[1][0], 0.01f);
        assertEquals(10f, at[1][1], 0.01f);
        assertEquals(200f, at[2][1], 0.01f);
        assertEquals(620f, at[4][0] + at[4][1], 0.01f);
    }

    @Test
    public void wordsAreSharedOutOverTwoStretchesInOrder() {
        // Equal stretches: the first word left, the other two right, with the divider between them.
        float[][] at = BarWords.place(new float[] {0.3f, 0, 0.4f, 0, 0.3f},
                new float[] {0, 10, 0, 10, 0}, new float[][] {{0, 400}, {500, 400}});
        assertEquals(0f, at[0][0], 0.01f);
        assertEquals(400f, at[0][1], 0.01f);
        assertEquals(0f, at[1][1], 0.01f); // between two stretches: no divider
        assertEquals(500f, at[2][0], 0.01f);
        assertEquals(10f, at[3][1], 0.01f);
        assertEquals(900f, at[4][0] + at[4][1], 0.01f);
        assertEquals(390f * 0.4f / 0.7f, at[2][1], 0.01f);
    }

    @Test
    public void aMuchWiderStretchGetsAllTheWords() {
        float[][] at = BarWords.place(new float[] {0.3f, 0, 0.4f, 0, 0.3f},
                new float[] {0, 10, 0, 10, 0}, new float[][] {{0, 100}, {200, 900}});
        assertEquals(200f, at[0][0], 0.01f);
        assertEquals(1100f, at[4][0] + at[4][1], 0.01f);
    }

    @Test
    public void oneWordGetsTheWidestStretch() {
        float[][] at = BarWords.place(new float[] {1}, new float[] {0},
                new float[][] {{0, 500}, {600, 300}});
        assertEquals(0f, at[0][0], 0.01f);
        assertEquals(500f, at[0][1], 0.01f);
    }

    @Test
    public void somethingAsWideAsItLikesIsCentredInTheWidestStretch() {
        float[][] at = BarWords.place(new float[] {0}, new float[] {120},
                new float[][] {{0, 200}, {300, 500}});
        assertEquals(490f, at[0][0], 0.01f);
        assertEquals(120f, at[0][1], 0.01f);
        // No wider than the stretch.
        at = BarWords.place(new float[] {0}, new float[] {900}, new float[][] {{0, 200}, {300, 500}});
        assertEquals(300f, at[0][0], 0.01f);
        assertEquals(500f, at[0][1], 0.01f);
    }
}
