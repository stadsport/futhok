package dev.flowtype.typingeval;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;
import org.junit.Test;

public class SwipesTest {
    private final Layout cover = Layout.cover();

    private static double nearest(Swipes.Stroke s, double x, double y) {
        double best = Double.MAX_VALUE;
        for (int i = 0; i < s.size(); i++) best = Math.min(best, Math.hypot(s.xs[i] - x, s.ys[i] - y));
        return best;
    }

    @Test
    public void aimLettersCollapseRepeatsAndSkipOthers() {
        assertEquals("helo", Swipes.aimLetters("hello"));
        assertEquals("dont", Swipes.aimLetters("don't"));
        assertEquals("", Swipes.aimLetters("'"));
    }

    @Test
    public void anExactSwipeStartsAndEndsOnItsKeysAndPassesEveryKey() {
        Swipes.Stroke s = Swipes.path(cover, "word", new Random(1), Swipes.Params.exact());
        Layout.Key w = cover.keyFor('w'), d = cover.keyFor('d');
        assertEquals(Math.round(w.centerX()), s.xs[0]);
        assertEquals(Math.round(w.centerY()), s.ys[0]);
        assertEquals(Math.round(d.centerX()), s.xs[s.size() - 1]);
        assertEquals(Math.round(d.centerY()), s.ys[s.size() - 1]);
        for (char c : "word".toCharArray()) {
            Layout.Key k = cover.keyFor(c);
            assertTrue("passes " + c, nearest(s, k.centerX(), k.centerY()) <= 1);
        }
    }

    @Test
    public void timesRiseAndTheSwipeTakesAHumanTime() {
        Swipes.Stroke s = Swipes.path(cover, "keyboard", new Random(2), new Swipes.Params());
        for (int i = 1; i < s.size(); i++) assertTrue(s.times[i] > s.times[i - 1]);
        assertEquals(0, s.times[0]);
        int total = s.times[s.size() - 1];
        assertTrue("took " + total + " ms", total > 500 && total < 1500);
    }

    @Test
    public void slowerNearKeysThanBetweenThem() {
        assertEquals(0, Swipes.profile(0), 1e-9);
        assertEquals(1, Swipes.profile(1), 1e-9);
        double ends = Swipes.profile(0.05) / 0.05;
        double middle = (Swipes.profile(0.55) - Swipes.profile(0.45)) / 0.1;
        assertTrue(middle > 1.5 * ends);
    }

    @Test
    public void cornerCuttingStaysNearTheKeys() {
        Swipes.Params p = Swipes.Params.exact();
        p.smoothMs = 24;
        Swipes.Stroke s = Swipes.path(cover, "qaz", new Random(3), p);
        Layout.Key a = cover.keyFor('a');
        double miss = nearest(s, a.centerX(), a.centerY());
        assertTrue("misses a by " + miss, miss > 1 && miss < 0.5 * cover.keyWidth);
    }

    @Test
    public void samplingKeepsTheFirstPointAndSpacedOnes() {
        Swipes.Stroke dense = new Swipes.Stroke(new int[] {0, 5, 10, 30, 31, 60}, new int[6],
                new int[] {0, 8, 16, 24, 32, 40});
        Swipes.Stroke s = Swipes.sample(dense, 18);
        assertArrayEquals(new int[] {0, 30, 60}, s.xs);
        assertArrayEquals(new int[] {0, 24, 40}, s.times);
        Swipes.Stroke real = Swipes.swipe(cover, "hello", new Random(4), new Swipes.Params());
        for (int i = 1; i < real.size(); i++) {
            assertTrue((int) Math.hypot(real.xs[i] - real.xs[i - 1], real.ys[i] - real.ys[i - 1]) > cover.keyWidth / 6);
        }
    }

    @Test
    public void sameSeedSameSwipe() {
        Swipes.Stroke a = Swipes.swipe(cover, "typing", new Random(5), new Swipes.Params());
        Swipes.Stroke b = Swipes.swipe(cover, "typing", new Random(5), new Swipes.Params());
        assertArrayEquals(a.xs, b.xs);
        assertArrayEquals(a.ys, b.ys);
        assertArrayEquals(a.times, b.times);
    }

    @Test
    public void aOneKeyWordStillMoves() {
        Swipes.Stroke s = Swipes.swipe(cover, "aa", new Random(6), Swipes.Params.exact());
        assertTrue(s.size() >= 2);
        assertNull(Swipes.swipe(cover, "'", new Random(6), new Swipes.Params()));
    }

    @Test
    public void duplicateKeysAreAimedAtEitherCopy() {
        Layout dup = Layout.split(true);
        Set<Integer> starts = new HashSet<>();
        Random random = new Random(7);
        for (int i = 0; i < 20; i++) starts.add(Swipes.swipe(dup, "go", random, Swipes.Params.exact()).xs[0]);
        assertEquals(2, starts.size());
    }

    @Test
    public void onTiltedHalvesAnExactSwipeStillPassesEveryKey() {
        Layout split = Layout.split(false);
        Swipes.Params exact = Swipes.Params.exact();
        exact.tilt = split.tilt(10);
        Swipes.Stroke s = Swipes.path(split, "typing", new Random(1), exact);
        for (char c : "typing".toCharArray()) {
            Layout.Key k = split.keyFor(c);
            assertTrue("passes " + c, nearest(s, k.centerX(), k.centerY()) <= 2);
        }
        exact.engineSeesTurnedKeys = true;
        Layout turned = split.turned(exact.tilt);
        s = Swipes.path(split, "typing", new Random(1), exact);
        for (char c : "typing".toCharArray()) {
            Layout.Key k = turned.keyFor(c);
            assertTrue("passes turned " + c, nearest(s, k.centerX(), k.centerY()) <= 2);
        }
    }
}
