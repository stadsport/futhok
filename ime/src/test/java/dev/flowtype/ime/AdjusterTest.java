package dev.flowtype.ime;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class AdjusterTest {
    /** A screen 1000 wide with 2000 above the navigation bar. */
    private static final Adjuster.Limits LIMITS = new Adjuster.Limits(1000, 2000, 500, 600, 1000);
    private static final float[] FULL = {0, 1200, 1000, 2000};

    private static void same(final float l, final float t, final float r, final float b, final float[] got) {
        assertArrayEquals(new float[] {l, t, r, b}, got, 0.5f);
    }

    @Test
    public void heightGrowsUpwardsAndStopsAtItsEnds() {
        assertEquals(50, Adjuster.percent(Adjuster.HEIGHT, FULL, LIMITS));
        same(0, 1180, 1000, 2000, Adjuster.step(Adjuster.HEIGHT, 1, FULL, LIMITS));
        same(0, 1220, 1000, 2000, Adjuster.step(Adjuster.HEIGHT, -1, FULL, LIMITS));
        final float[] tallest = Adjuster.at(Adjuster.HEIGHT, 100, FULL, LIMITS);
        same(0, 1000, 1000, 2000, Adjuster.step(Adjuster.HEIGHT, 1, tallest, LIMITS));
    }

    @Test
    public void aKeyboardAtTheTopGrowsDownwards() {
        final float[] top = {0, 0, 1000, 600};
        same(0, 0, 1000, 1000, Adjuster.at(Adjuster.HEIGHT, 100, top, LIMITS));
    }

    @Test
    public void widthChangesAboutTheMiddleWithinTheScreen() {
        same(12.5f, 1200, 987.5f, 2000, Adjuster.step(Adjuster.WIDTH, -1, FULL, LIMITS));
        final float[] atTheRight = {500, 1200, 1000, 2000};
        same(475, 1200, 1000, 2000, Adjuster.step(Adjuster.WIDTH, 1, atTheRight, LIMITS));
        assertEquals(0, Adjuster.percent(Adjuster.WIDTH, atTheRight, LIMITS));
    }

    @Test
    public void positionKeepsTheSize() {
        final float[] small = {250, 1400, 750, 2000};
        assertEquals(50, Adjuster.percent(Adjuster.ACROSS, small, LIMITS));
        same(275, 1400, 775, 2000, Adjuster.step(Adjuster.ACROSS, 1, small, LIMITS));
        same(250, 1330, 750, 1930, Adjuster.step(Adjuster.UP, 1, small, LIMITS));
        same(250, 0, 750, 600, Adjuster.at(Adjuster.UP, 100, small, LIMITS));
    }

    @Test
    public void aFullWidthKeyboardHasNowhereToGoAcross() {
        same(0, 1200, 1000, 2000, Adjuster.step(Adjuster.ACROSS, 1, FULL, LIMITS));
        assertEquals(0, Adjuster.percent(Adjuster.ACROSS, FULL, LIMITS));
    }

    @Test
    public void everyStepArrivesSomewhereNew() {
        float[] r = {0, 1400, 1000, 2000};
        for (int i = 1; i <= Adjuster.STEPS; i++) {
            r = Adjuster.step(Adjuster.HEIGHT, 1, r, LIMITS);
            assertEquals(5 * i, Adjuster.percent(Adjuster.HEIGHT, r, LIMITS));
        }
    }
}
