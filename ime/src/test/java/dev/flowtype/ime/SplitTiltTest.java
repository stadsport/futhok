package dev.flowtype.ime;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class SplitTiltTest {
    /** About the Fold7's main screen, with halves of 40%. */
    private static final float W = 2000, H = 700, HALF = 800;

    private static TiltMath tilt(final float degrees) {
        return new TiltMath(degrees, W, H, HALF);
    }

    @Test
    public void aTouchComesBackToWhereTheKeyIs() {
        for (int degrees = 1; degrees <= TiltMath.MAX_DEGREES; degrees++) {
            final TiltMath t = tilt(degrees);
            for (final float[] p : new float[][] {{0, 0}, {30, 650}, {790, 10}, {1210, 690}, {1999, 350}}) {
                final boolean left = t.isLeft(p[0]);
                final float[] at = t.toScreen(left, p[0], p[1]);
                assertArrayEquals(p, t.toKeys(left, at[0], at[1]), 0.05f);
                assertEquals("still on its side", left, t.isLeft(at[0]));
            }
        }
    }

    @Test
    public void theHalvesFitInTheTallerKeyboard() {
        for (int degrees = 1; degrees <= TiltMath.MAX_DEGREES; degrees++) {
            final TiltMath t = tilt(degrees);
            for (final float x : new float[] {0, HALF, W - HALF, W}) {
                for (final float y : new float[] {0, H}) {
                    final float[] at = t.toScreen(x < W / 2, x, y);
                    assertTrue(at[0] >= -0.1f && at[0] <= W + 0.1f);
                    assertTrue(at[1] >= -0.1f && at[1] <= t.height() + 0.1f);
                }
            }
        }
    }

    @Test
    public void theHalvesMirrorEachOtherAndFallTowardsTheMiddle() {
        final TiltMath t = tilt(10);
        final float[] outer = t.toScreen(true, 0, 100), inner = t.toScreen(true, 700, 100);
        assertTrue(inner[1] > outer[1]);
        final float[] mirrored = t.toScreen(false, W - 700, 100);
        assertEquals(W - inner[0], mirrored[0], 0.05f);
        assertEquals(inner[1], mirrored[1], 0.05f);
    }

    @Test
    public void theSizeOfAKeyStays() {
        final float[] a = tilt(12).toScreen(true, 100, 100), b = tilt(12).toScreen(true, 180, 160);
        assertEquals(100, Math.hypot(b[0] - a[0], b[1] - a[1]), 0.05);
    }

    @Test
    public void whatACanvasDrawsIsWhereTouchesAreRead() {
        for (final boolean left : new boolean[] {true, false}) {
            final TiltMath t = tilt(9);
            final double a = Math.toRadians(t.canvasDegrees(left));
            final float x = left ? 300 : 1700, y = 400;
            // Android's rotate(degrees): x' = x cos - y sin, y' = x sin + y cos.
            assertArrayEquals(new float[] {
                    (float) (t.canvasX(left) + x * Math.cos(a) - y * Math.sin(a)),
                    (float) (t.canvasY(left) + x * Math.sin(a) + y * Math.cos(a))},
                    t.toScreen(left, x, y), 0.05f);
        }
    }

    @Test
    public void halvesThatWouldMeetTurnLess() {
        final TiltMath t = new TiltMath(15, W, 1100, HALF);
        assertTrue(t.degrees < 15 && t.degrees > 5);
        assertTrue(t.toScreen(true, HALF, 0)[0] <= W / 2);
        assertEquals("no room at all", 0, new TiltMath(15, W, 1100, W / 2).degrees, 0f);
    }

    @Test
    public void heightsGoBothWays() {
        assertEquals("no tilt changes nothing", 700, TiltMath.tiltedHeight(0, W, H, HALF));
        // A page whose halves are narrower than the letters' is as high and as steep as the letters.
        for (int degrees : new int[] {3, 5, 8, 15}) {
            final TiltMath letters = new TiltMath(degrees, W, H, HALF * 1.1f);
            final TiltMath numbers = new TiltMath(degrees, W, H, HALF, HALF * 1.1f);
            assertEquals(letters.height(), numbers.height());
            assertEquals(letters.degrees, numbers.degrees, 0f);
            assertEquals(letters.canvasX(false), numbers.canvasX(false), 0f);
            // At 15 degrees the letters' halves would meet, so both are turned less.
            final TiltMath alone = new TiltMath(degrees, W, H, HALF);
            if (alone.degrees == letters.degrees) assertTrue(alone.height() < letters.height());
            else assertTrue(degrees == 15 && letters.degrees < alone.degrees);
        }
        assertEquals("a wider page keeps its own", new TiltMath(8, W, H, HALF).height(),
                new TiltMath(8, W, H, HALF, HALF / 2).height());
        assertEquals(500f, SplitTilt.reachOf(400, 1000, 1000, 2000), 0f);
        assertEquals(440f, SplitTilt.reachOf(400, 1000, 440, 1000), 0f);
        assertEquals("the letters aren't split", 400f, SplitTilt.reachOf(400, 1000, 0, 1000), 0f);
        assertEquals(700, TiltMath.straightHeight(0, W, H, HALF), 0f);
        for (int degrees = 1; degrees <= TiltMath.MAX_DEGREES; degrees++) {
            final int total = TiltMath.tiltedHeight(degrees, W, H, HALF);
            assertTrue(total > H * 0.98f);
            assertEquals(H, TiltMath.straightHeight(degrees, W, total, HALF), 2f);
        }
    }

    @Test
    public void onTheKeysNothingIsStretched() {
        for (int degrees = 1; degrees <= TiltMath.MAX_DEGREES; degrees++) {
            final TiltMath t = tilt(degrees);
            for (final float[] p : new float[][] {{0, 0}, {795, 5}, {795, 695}, {1205, 5}, {1999, 350}}) {
                final float[] at = t.toScreen(t.isLeft(p[0]), p[0], p[1]);
                assertArrayEquals(p, t.toKeysAcross(at[0], at[1]), 0.05f);
            }
        }
    }

    @Test
    public void aSwipeCrossesTheMiddleWithoutAJumpOrAStepBack() {
        for (int degrees = 1; degrees <= TiltMath.MAX_DEGREES; degrees++) {
            final TiltMath t = tilt(degrees);
            for (float y = 0; y < t.height(); y += 50) {
                float[] last = t.toKeysAcross(600, y);
                for (float x = 601; x <= 1400; x++) {
                    final float[] at = t.toKeysAcross(x, y);
                    final String where = degrees + " degrees at " + x + ", " + y;
                    // Below and above the rows the gap may be thin; on them a pixel stays a few.
                    if (last[1] > 0 && last[1] < H) assertTrue(where, at[0] - last[0] < 12);
                    assertTrue(where, at[0] >= last[0] - 0.01f);
                    assertTrue(where, Math.abs(at[1] - last[1]) < 1);
                    last = at;
                }
            }
        }
    }

    @Test
    public void theTrailIsDrawnUnderTheFinger() {
        for (int degrees = 1; degrees <= TiltMath.MAX_DEGREES; degrees++) {
            final TiltMath t = tilt(degrees);
            for (float x = 0; x <= W; x += 40) {
                for (float y = 0; y < t.height(); y += 40) {
                    final float[] keys = t.toKeysAcross(x, y);
                    if (keys[1] < 0 || keys[1] > H) continue;
                    assertArrayEquals(new float[] {x, y}, t.toScreenAcross(keys[0], keys[1]), 0.5f);
                }
            }
        }
    }

    @Test
    public void onAPopupTheFingerMovesUpright() {
        final int[] shift = {20, -5};
        assertArrayEquals(new float[] {480, 305}, TiltTouches.map(tilt(10), shift, 500, 300), 0f);
        assertArrayEquals(new float[] {580, 305}, TiltTouches.map(tilt(10), shift, 600, 300), 0f);
        assertArrayEquals("otherwise turned", tilt(10).toKeysAcross(500, 300), TiltTouches.map(tilt(10), null, 500, 300), 0f);
    }

    @Test
    public void theSliderGivesWholeDegreesInRange() {
        assertEquals(0, PlacementEditorView.tiltAt(50, 100, 400));
        assertEquals(TiltMath.MAX_DEGREES, PlacementEditorView.tiltAt(900, 100, 400));
        assertEquals(5, PlacementEditorView.tiltAt(203, 100, 400));
        assertEquals(0, PlacementEditorView.tiltAt(50, 0, 0));
        assertEquals(0, KeyboardPlacement.clampTilt(-3));
        assertEquals(TiltMath.MAX_DEGREES, KeyboardPlacement.clampTilt(90));
    }
}
