package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class KeyboardPlacementTest {
    @Test
    public void defaultFillsTheWidthAtTheBottom() {
        KeyboardPlacement p = KeyboardPlacement.DEFAULT;
        assertEquals(1080, p.widthPx(1080));
        assertEquals(0, p.leftPx(1080));
        assertEquals(700, p.heightPx(700));
        assertEquals(0, p.liftPx(2400, 60, 800));
    }

    @Test
    public void valuesAreClamped() {
        KeyboardPlacement p = new KeyboardPlacement(9f, 0.1f, -1f, 5f);
        assertEquals(KeyboardPlacement.MAX_HEIGHT_SCALE, p.heightScale, 0f);
        assertEquals(KeyboardPlacement.MIN_WIDTH_FRACTION, p.widthFraction, 0f);
        assertEquals(0f, p.horizontalBias, 0f);
        assertEquals(0.9f, p.liftFraction, 0f);
        assertEquals(KeyboardPlacement.MIN_HEIGHT_SCALE, new KeyboardPlacement(Float.NaN, 1, 0.5f, 0).heightScale, 0f);
    }

    @Test
    public void narrowKeyboardIsPlacedByBias() {
        KeyboardPlacement right = new KeyboardPlacement(1f, 0.5f, 1f, 0f);
        assertEquals(540, right.widthPx(1080));
        assertEquals(540, right.leftPx(1080));
        assertEquals(270, new KeyboardPlacement(1f, 0.5f, 0.5f, 0f).leftPx(1080));
    }

    @Test
    public void liftKeepsTheKeyboardOnScreen() {
        KeyboardPlacement high = new KeyboardPlacement(1f, 1f, 0.5f, 0.9f);
        // 2400 screen, 60 navigation bar, 800 keyboard: at most 1540 of gap.
        assertEquals(1540, high.liftPx(2400, 60, 800));
        assertEquals(240, new KeyboardPlacement(1f, 1f, 0.5f, 0.1f).liftPx(2400, 60, 800));
    }

    @Test
    public void rectangleRoundTrips() {
        // Screen 1080 x 2400, keyboard area ends at 2340 (60 navigation bar), strip 100, keys 600 by default.
        KeyboardPlacement p = KeyboardPlacement.fromRect(216, 1340, 864, 2100, 1080, 2340, 2400, 100, 600);
        assertEquals(0.6f, p.widthFraction, 1e-4f);
        assertEquals(0.5f, p.horizontalBias, 1e-4f);
        assertEquals(1.1f, p.heightScale, 1e-4f);
        assertEquals(0.1f, p.liftFraction, 1e-4f);
        assertEquals(648, p.widthPx(1080));
        assertEquals(216, p.leftPx(1080));
        assertEquals(660, p.heightPx(600));
        assertEquals(240, p.liftPx(2400, 60, 760));
    }

    @Test
    public void fullWidthRectangleIsCentred() {
        KeyboardPlacement p = KeyboardPlacement.fromRect(0, 1640, 1080, 2340, 1080, 2340, 2400, 100, 600);
        assertEquals(1f, p.widthFraction, 0f);
        assertEquals(0.5f, p.horizontalBias, 0f);
        assertEquals(0f, p.liftFraction, 0f);
    }

    @Test
    public void screensAreKeptApart() {
        assertEquals("w411p", KeyboardPlacement.screenKey(411, 1));
        assertEquals("w904l", KeyboardPlacement.screenKey(904, 2));
    }

    /** A rebuilt keyboard has to ask for the navigation bar's height (it once sat under the bar). */
    @Test
    public void aNewKeyboardViewAsksForTheInsets() throws Exception {
        String ime = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                "../third_party/latinime/java/src/com/android/inputmethod/latin/LatinIME.java")));
        int made = ime.indexOf("public void setInputView(");
        int attached = ime.indexOf("onViewAttachedToWindow(", made);
        assertTrue(made > 0 && attached > made);
        assertTrue(ime.indexOf("v.requestApplyInsets();", attached) - attached < 120);
        int shown = ime.indexOf("public void onWindowShown()");
        assertTrue(ime.indexOf("mInputView.requestApplyInsets();", shown) - shown < 300);
    }
}
