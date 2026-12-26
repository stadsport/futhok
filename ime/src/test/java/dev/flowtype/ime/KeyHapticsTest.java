package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.android.inputmethod.latin.common.Constants;
import dev.flowtype.ime.KeyHaptics.Kind;
import dev.flowtype.ime.KeyHaptics.Step;
import org.junit.Test;

public class KeyHapticsTest {
    /** Measured peaks on the Fold7 (docs/HAPTICS.md), primitives at full scale. */
    private static double strength(Step s) {
        switch (s.type) {
            case HEAVY_CLICK: return 0.25;
            case CLICK: return 0.16;
            case PRIMITIVE_CLICK: return 0.09 * s.scale;
            default: return 0.05 * s.scale;
        }
    }

    @Test
    public void prebakedWinsWhenAvailable() {
        assertEquals(Kind.PREBAKED, KeyHaptics.choose(true, new boolean[] {false}));
        assertEquals(Kind.PRIMITIVES, KeyHaptics.choose(false, new boolean[] {true, true}));
        assertEquals(Kind.NONE, KeyHaptics.choose(false, new boolean[] {true, false}));
        assertEquals(Kind.NONE, KeyHaptics.choose(false, new boolean[0]));
    }

    @Test
    public void fullStrengthIsTheHeavyClickReleasedWithTheClick() {
        assertEquals(Step.Type.HEAVY_CLICK, KeyHaptics.pressStep(Kind.PREBAKED, 100).type);
        assertEquals(Step.Type.CLICK, KeyHaptics.releaseStep(Kind.PREBAKED, 100).type);
        assertEquals(100, KeyHaptics.DEFAULT_STRENGTH_PERCENT);
    }

    @Test
    public void releaseIsLighterThanPressAtEveryStrength() {
        for (Kind kind : new Kind[] {Kind.PREBAKED, Kind.PRIMITIVES}) {
            for (int p = KeyHaptics.MIN_STRENGTH_PERCENT; p <= KeyHaptics.MAX_STRENGTH_PERCENT; p++) {
                assertTrue(kind + " " + p, strength(KeyHaptics.releaseStep(kind, p))
                        < strength(KeyHaptics.pressStep(kind, p)));
            }
        }
    }

    @Test
    public void pressNeverWeakensAsTheSliderRises() {
        for (Kind kind : new Kind[] {Kind.PREBAKED, Kind.PRIMITIVES}) {
            double last = 0;
            for (int p = KeyHaptics.MIN_STRENGTH_PERCENT; p <= KeyHaptics.MAX_STRENGTH_PERCENT; p++) {
                double s = strength(KeyHaptics.pressStep(kind, p));
                assertTrue(kind + " " + p, s >= last);
                last = s;
            }
        }
    }

    @Test
    public void primitiveScalesStayInRange() {
        for (int p = -5; p <= 250; p += 5) {
            for (Kind kind : new Kind[] {Kind.PREBAKED, Kind.PRIMITIVES}) {
                float s = KeyHaptics.pressStep(kind, p).scale;
                assertTrue(s > 0 && s <= 1);
            }
        }
    }

    @Test
    public void onlyAHeldBackspaceWithSomethingToDeleteTicks() {
        final int delete = Constants.CODE_DELETE;
        for (int repeat = 1; repeat <= 6; repeat++) {
            assertTrue("every deletion", KeyHaptics.isDeleteTick(true, delete, repeat, true));
        }
        assertFalse("the press has its click", KeyHaptics.isDeleteTick(true, delete, 0, true));
        assertFalse("nothing left", KeyHaptics.isDeleteTick(true, delete, 3, false));
        assertFalse("switched off", KeyHaptics.isDeleteTick(false, delete, 3, true));
        assertFalse("another key", KeyHaptics.isDeleteTick(true, Constants.CODE_SPACE, 3, true));
    }

    @Test
    public void cursorTickIsLighterThanAnyKeyClick() {
        for (int p = KeyHaptics.MIN_STRENGTH_PERCENT; p <= KeyHaptics.MAX_STRENGTH_PERCENT; p++) {
            assertTrue(p + "", strength(KeyHaptics.cursorTickStep(p))
                    <= strength(KeyHaptics.pressStep(Kind.PREBAKED, p)));
        }
        assertEquals(Step.Type.PRIMITIVE_CLICK, KeyHaptics.cursorTickStep(100).type);
    }
}
