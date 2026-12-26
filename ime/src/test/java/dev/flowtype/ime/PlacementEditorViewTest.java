package dev.flowtype.ime;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PlacementEditorViewTest {
    @Test
    public void gripsCoverBothSidesInsideTheKeyboard() {
        int[][] b = PlacementEditorView.sideGrabBounds(0, 1000, 1968, 1800, 2.625f);
        assertEquals(2, b.length);
        int grab = Math.round(PlacementEditorView.SIDE_GRAB_DP * 2.625f);
        assertEquals(0, b[0][0]);
        assertEquals(grab, b[0][2]);
        assertEquals(1968 - grab, b[1][0]);
        assertEquals(1968, b[1][2]);
        // Grips are drawn inside the strips.
        assertTrue(PlacementEditorView.SIDE_GRIP_INSET_DP < PlacementEditorView.SIDE_GRAB_DP);
    }

    @Test
    public void stripsStayWithinTheSystemLimitAndAreCentred() {
        float dp = 2.625f;
        int[][] b = PlacementEditorView.sideGrabBounds(100, 0, 900, 2000, dp);
        assertEquals(Math.round(200 * dp), b[0][3] - b[0][1], 1);
        assertEquals(1000, (b[0][1] + b[0][3]) / 2, 1);
        assertArrayEquals(new int[] {b[0][1], b[0][3]}, new int[] {b[1][1], b[1][3]});
    }

    @Test
    public void shortKeyboardKeepsStripsWithinIt() {
        int[][] b = PlacementEditorView.sideGrabBounds(0, 500, 1000, 700, 2.625f);
        assertEquals(500, b[0][1]);
        assertEquals(700, b[0][3]);
    }

    @Test
    public void noKeyboardNoStrips() {
        assertEquals(0, PlacementEditorView.sideGrabBounds(0, 0, 0, 0, 2).length);
    }

    @Test
    public void centringLeavesTheSameRoomOnBothSides() {
        assertEquals(100f, PlacementEditorView.centred(1080, 880), 0f);
        assertEquals("a full-width keyboard stays", 0f, PlacementEditorView.centred(1080, 1080), 0f);
        assertEquals("never off the screen", 0f, PlacementEditorView.centred(500, 900), 0f);
    }

    @Test
    public void theSettingsButtonNeverCoversTheWidthGrip() {
        assertTrue("the outer screen", PlacementEditorView.settingsFit(360 * 3, 3));
        assertTrue("the narrowest on the inner screen",
                PlacementEditorView.settingsFit(KeyboardPlacement.MIN_WIDTH_FRACTION * 749 * 2.6f, 2.6f));
        assertFalse("the narrowest on the outer screen",
                PlacementEditorView.settingsFit(KeyboardPlacement.MIN_WIDTH_FRACTION * 360 * 3, 3));
    }

    /** A held key's options end above the key, wherever they opened. */
    @Test
    public void popupsClearTheFinger() {
        // Opened over the key itself, as on the number row: key from 1000 to 1160, at 3 px a dp.
        float lift = PopupTail.lift(700, 1160, 1000, 160, 3);
        assertEquals(1000 - 0.6f * 160, 1160 - lift, 0.01f);
        assertEquals("short keys still leave room for a finger", 1000 - 26 * 3, 1100 - PopupTail.lift(700, 1100, 1000, 100, 3), 0.01f);
        assertEquals("clear already", 0f, PopupTail.lift(500, 800, 1000, 160, 3), 0f);
        assertEquals("not off the top of the window", 40f, PopupTail.lift(40, 1160, 1000, 160, 3), 0f);
    }

    @Test
    public void reportSitsInTheBottomRightCorner() {
        float dp = 2f;
        float[] at = PlacementEditorView.placeReport(0, 1000, 800, 0, 0, 300, dp);
        assertArrayEquals(new float[] {680, 708, 980, 780}, at, 0.01f);
        // A keyboard narrower than the button: it stays inside.
        at = PlacementEditorView.placeReport(100, 300, 800, 0, 0, 300, dp);
        assertEquals(120, at[0], 0.01f);
        assertEquals(280, at[2], 0.01f);
    }

    @Test
    public void reportGoesAboveATiltSliderThatReachesTheCorner() {
        float dp = 2f;
        // The slider ends well left of the button: beside it.
        assertEquals(780, PlacementEditorView.placeReport(0, 2000, 800, 1260, 692, 300, dp)[3], 0.01f);
        // It reaches under the button: above it, with a gap.
        float[] at = PlacementEditorView.placeReport(0, 1000, 800, 760, 692, 300, dp);
        assertEquals(676, at[3], 0.01f);
        assertEquals(604, at[1], 0.01f);
    }
}
