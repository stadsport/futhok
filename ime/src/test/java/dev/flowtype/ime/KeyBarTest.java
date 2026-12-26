package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

/** The bar's places, the extra keys, and keys going between the bar and the rows (KeyWidths). */
public class KeyBarTest {
    private static final float W = 1000, KEY = 100;
    private static final int PLACES = 10;
    private static final List<String> ALL = BarKeys.of(true, true, true);

    private static KeyWidths.Item key(String id, int code, float left, float width) {
        return new KeyWidths.Item(id, false, KeyWidths.isMovable(code), left, width, id, false, code,
                null, 0);
    }

    /** sym(-3) comma emoji space period enter. */
    private static KeyWidths.Row bottom() {
        return new KeyWidths.Row(3, Arrays.asList(
                key("3:c-3#0", -3, 0, 150), key("3:c44#0", 44, 150, 100),
                key("3:c-11#0", -11, 250, 100), key("3:c32#0", ' ', 350, 400),
                key("3:c46#0", 46, 750, 100), key("3:c10#0", 10, 850, 150)), 0, W, 300, 100);
    }

    /** shift(-1) z x c delete. */
    private static KeyWidths.Row third() {
        List<KeyWidths.Item> items = new ArrayList<>();
        items.add(key("2:c-1#0", -1, 0, 150));
        String letters = "zxcvbnm";
        for (int i = 0; i < letters.length(); i++) {
            items.add(new KeyWidths.Item("2:" + letters.charAt(i) + "#0", true, false,
                    150 + i * 100, 100, "" + letters.charAt(i)));
        }
        items.add(key("2:c-5#0", -5, 850, 150));
        return new KeyWidths.Row(2, items, 0, W, 200, 100);
    }

    private static List<KeyWidths.Row> rows() {
        return Arrays.asList(third(), bottom());
    }

    private static Set<String> known() {
        Set<String> out = new HashSet<>();
        for (KeyWidths.Row row : rows()) {
            for (KeyWidths.Item item : row.items) if (KeyWidths.mayGoInBar(item)) out.add(item.id);
        }
        return out;
    }

    private static Map<Integer, String> bar(KeyWidths.Edits e, List<String> offered) {
        return KeyWidths.barPlaces(e, offered, known(), PLACES);
    }

    @Test
    public void theBarHasAsManyPlacesAsKeysFit() {
        float[] grid = KeyWidths.barGrid(10, 990, 98);
        assertEquals(10, (int) grid[2]);
        assertEquals(98f, grid[1], 0.01f);
        assertEquals(10f, grid[0], 0.01f);
        assertEquals(4, (int) KeyWidths.barGrid(0, 100, 90)[2]);
    }

    @Test
    public void untouchedTheButtonsAreAtTheEndsAndTheGlobeIsAway() {
        KeyWidths.Edits none = new KeyWidths.Edits();
        Map<Integer, String> bar = bar(none, ALL);
        assertEquals(KeyWidths.EXTRA_LAYOUT, bar.get(0));
        assertEquals(KeyWidths.EXTRA_CLIPBOARD, bar.get(1));
        assertEquals(KeyWidths.EXTRA_TRANSLATOR, bar.get(8));
        assertEquals(KeyWidths.EXTRA_MIC, bar.get(9));
        assertEquals(4, bar.size());
        assertEquals(Collections.singletonList(KeyWidths.EXTRA_GLOBE),
                KeyWidths.extrasAway(none, ALL, known(), PLACES));
    }

    @Test
    public void aButtonWhoseFeatureIsOffLeavesNoHole() {
        Map<Integer, String> bar = bar(new KeyWidths.Edits(), BarKeys.of(false, true, false));
        assertEquals(KeyWidths.EXTRA_LAYOUT, bar.get(0));
        assertEquals(KeyWidths.EXTRA_TRANSLATOR, bar.get(9));
        assertEquals(2, bar.size());
    }

    @Test
    public void aButtonGoesToAnyPlaceAndTheRestStay() {
        KeyWidths.Edits e = KeyWidths.toBar(new KeyWidths.Edits(), KeyWidths.EXTRA_MIC, 5, ALL,
                known(), PLACES);
        Map<Integer, String> bar = bar(e, ALL);
        assertEquals(KeyWidths.EXTRA_MIC, bar.get(5));
        assertEquals(KeyWidths.EXTRA_TRANSLATOR, bar.get(8));
        assertFalse(bar.containsKey(9));
        assertNull(KeyWidths.toBar(e, KeyWidths.EXTRA_MIC, 10, ALL, known(), PLACES));
    }

    @Test
    public void twoKeysOfTheBarChangePlaces() {
        KeyWidths.Edits e = KeyWidths.toBar(new KeyWidths.Edits(), KeyWidths.EXTRA_MIC, 0, ALL,
                known(), PLACES);
        Map<Integer, String> bar = bar(e, ALL);
        assertEquals(KeyWidths.EXTRA_MIC, bar.get(0));
        assertEquals(KeyWidths.EXTRA_LAYOUT, bar.get(9));
    }

    @Test
    public void aKeyOfTheKeyboardGoesUpAndItsRowClosesUp() {
        KeyWidths.Edits e = KeyWidths.toBar(new KeyWidths.Edits(), "3:c-11#0", 4, ALL, known(),
                PLACES);
        assertEquals("3:c-11#0", bar(e, ALL).get(4));
        float[][] row = KeyWidths.arrange(bottom(), e, W);
        assertEquals(5, row.length);
        float end = row[4][1] + row[4][2];
        assertEquals(W, end, 0.5f);
        for (float[] slot : row) assertFalse("3:c-11#0".equals(bottom().items.get((int) slot[0]).id));
    }

    @Test
    public void aKeyFromOutsideLandingOnATakenPlaceMovesTheOneThere() {
        KeyWidths.Edits e = KeyWidths.toBar(new KeyWidths.Edits(), "3:c-11#0", 0, ALL, known(),
                PLACES);
        Map<Integer, String> bar = bar(e, ALL);
        assertEquals("3:c-11#0", bar.get(0));
        assertTrue(bar.containsValue(KeyWidths.EXTRA_LAYOUT));
        assertEquals(5, bar.size());
    }

    @Test
    public void shiftTheSymbolsKeyLettersAndSpaceStayDown() {
        assertFalse(KeyWidths.mayGoInBar(third().items.get(0))); // Shift
        assertFalse(KeyWidths.mayGoInBar(bottom().items.get(0))); // ?123
        assertFalse(KeyWidths.mayGoInBar(third().items.get(1))); // z
        assertFalse(KeyWidths.mayGoInBar(bottom().items.get(3))); // space
        assertTrue(KeyWidths.mayGoInBar(bottom().items.get(5))); // Enter
        assertTrue(KeyWidths.mayGoInBar(third().items.get(8))); // Backspace
        assertTrue(KeyWidths.mayGoInBar(KeyWidths.extra(KeyWidths.EXTRA_GLOBE, KEY)));
    }

    @Test
    public void aButtonComesDownIntoARowAsAGuest() {
        KeyWidths.Edits e = KeyWidths.toRow(rows(), bottom(), KeyWidths.EXTRA_MIC, 2,
                new KeyWidths.Edits(), ALL, known(), PLACES, KEY, W);
        assertNotNull(e);
        assertFalse(bar(e, ALL).containsValue(KeyWidths.EXTRA_MIC));
        KeyWidths.Row row = KeyWidths.withGuests(bottom(), e, ALL, KEY);
        assertEquals(7, row.items.size());
        float[][] slots = KeyWidths.arrange(row, e, W);
        assertEquals(7, slots.length);
        assertEquals(KeyWidths.EXTRA_MIC, row.items.get((int) slots[2][0]).id);
        assertEquals(KEY, slots[2][2], 0.5f);
        // The row is still as wide as the keyboard: the others gave way.
        assertEquals(0f, slots[0][1], 0.5f);
        assertEquals(W, slots[6][1] + slots[6][2], 0.5f);
        // The space bar gave the most.
        assertTrue(slots[4][2] < 400 && slots[4][2] > 300);
    }

    @Test
    public void aGuestWhoseFeatureIsOffIsLeftOut() {
        KeyWidths.Edits e = KeyWidths.toRow(rows(), bottom(), KeyWidths.EXTRA_MIC, 2,
                new KeyWidths.Edits(), ALL, known(), PLACES, KEY, W);
        List<String> noMic = BarKeys.of(true, true, false);
        KeyWidths.Row row = KeyWidths.withGuests(bottom(), e, noMic, KEY);
        assertEquals(6, row.items.size());
        float[][] slots = KeyWidths.arrange(row, e, W);
        assertEquals(6, slots.length);
        assertEquals(400f, slots[3][2], 0.5f);
    }

    @Test
    public void aKeyOfTheKeyboardMayNotGoToAnotherRow() {
        assertNull(KeyWidths.toRow(rows(), third(), "3:c-11#0", 0, new KeyWidths.Edits(), ALL,
                known(), PLACES, KEY, W));
    }

    @Test
    public void aGuestThatDoesNotFitIsRefused() {
        // The third row is letters from edge to edge between Shift and Backspace: they would
        // have to shrink below what they may.
        KeyWidths.Edits e = new KeyWidths.Edits();
        for (String id : new String[] {KeyWidths.EXTRA_MIC, KeyWidths.EXTRA_GLOBE,
                KeyWidths.EXTRA_CLIPBOARD, KeyWidths.EXTRA_TRANSLATOR}) {
            KeyWidths.Edits next = KeyWidths.toRow(rows(), third(), id, 0, e, ALL, known(), PLACES,
                    KEY, W);
            if (next == null) return;
            e = next;
        }
        throw new AssertionError("four more keys fitted in a full row");
    }

    @Test
    public void aKeyComesBackFromTheBarNextToItsNeighbour() {
        KeyWidths.Edits up = KeyWidths.toBar(new KeyWidths.Edits(), "3:c-11#0", 4, ALL, known(),
                PLACES);
        KeyWidths.Edits back = KeyWidths.toOwnRow(rows(), "3:c-11#0", up, ALL, known(), PLACES,
                KEY, W);
        assertNotNull(back);
        assertFalse(bar(back, ALL).containsValue("3:c-11#0"));
        assertEquals(Arrays.asList(0, 1, 2, 3, 4, 5), KeyWidths.sequence(bottom(), back, W));
    }

    @Test
    public void theLayoutButtonCannotBeRemoved() {
        assertFalse(KeyWidths.removable(KeyWidths.extra(KeyWidths.EXTRA_LAYOUT, KEY)));
        assertNull(KeyWidths.toTray(rows(), KeyWidths.extra(KeyWidths.EXTRA_LAYOUT, KEY),
                new KeyWidths.Edits(), ALL, known(), PLACES, KEY, W));
    }

    @Test
    public void aRemovedButtonIsAwayUntilPutSomewhere() {
        KeyWidths.Edits e = KeyWidths.toTray(rows(), KeyWidths.extra(KeyWidths.EXTRA_MIC, KEY),
                new KeyWidths.Edits(), ALL, known(), PLACES, KEY, W);
        assertFalse(bar(e, ALL).containsValue(KeyWidths.EXTRA_MIC));
        assertTrue(KeyWidths.extrasAway(e, ALL, known(), PLACES).contains(KeyWidths.EXTRA_MIC));
        KeyWidths.Edits back = KeyWidths.toBar(e, KeyWidths.EXTRA_MIC, 3, ALL, known(), PLACES);
        assertEquals(KeyWidths.EXTRA_MIC, bar(back, ALL).get(3));
        assertFalse(back.removed.contains(KeyWidths.EXTRA_MIC));
    }

    @Test
    public void theGlobeGoesWhereItIsPutAndAwayAgain() {
        KeyWidths.Edits e = KeyWidths.toRow(rows(), bottom(), KeyWidths.EXTRA_GLOBE, 2,
                new KeyWidths.Edits(), ALL, known(), PLACES, KEY, W);
        assertEquals(Integer.valueOf(3), e.rowOfGuest(KeyWidths.EXTRA_GLOBE));
        assertTrue(KeyWidths.extrasAway(e, ALL, known(), PLACES).isEmpty());
        KeyWidths.Edits away = KeyWidths.toTray(rows(), KeyWidths.extra(KeyWidths.EXTRA_GLOBE, KEY),
                e, ALL, known(), PLACES, KEY, W);
        assertNull(away.rowOfGuest(KeyWidths.EXTRA_GLOBE));
        assertFalse(away.removed.contains(KeyWidths.EXTRA_GLOBE));
        assertEquals(Collections.singletonList(KeyWidths.EXTRA_GLOBE),
                KeyWidths.extrasAway(away, ALL, known(), PLACES));
    }

    /** sym comma space | space period emoji enter, as the split layout has them. */
    private static KeyWidths.Row splitBottom() {
        return new KeyWidths.Row(3, Arrays.asList(
                key("3:c-3#0", -3, 0, 90), key("3:c44#0", 44, 90, 72), key("3:c32#0", ' ', 162, 218),
                key("3:c32#1", ' ', 620, 164), key("3:c46#0", 46, 784, 72),
                key("3:c-11#0", -11, 856, 72), key("3:c10#0", 10, 928, 72)), 0, W, 300, 100);
    }

    private static KeyWidths.Edits savedBesideTheOldGlobe() {
        // Globe removed, the emoji key in its place, the keys widened until the gap was at its least.
        KeyWidths.Edits old = new KeyWidths.Edits();
        old.removed.add("3:c-10#0");
        old.orders.put(3, new ArrayList<>(Arrays.asList("3:c-3#0", "3:c44#0", "3:c-11#0",
                "3:c32#0", "|", "3:c32#1", "3:c46#0", "3:c10#0")));
        old.deltas.put("3:c-3#0", 0.011f);
        old.deltas.put("3:c32#0", 0.068f);
        old.deltas.put("3:c32#1", 0.072f);
        old.deltas.put("3:c10#0", 0.041f);
        return old;
    }

    @Test
    public void aSplitRowSavedBesideTheOldGlobeStillFits() {
        // The spacebar is as wide as it and the Globe key were: as saved, the row has no room.
        assertNull(KeyWidths.arrange(splitBottom(), savedBesideTheOldGlobe(), W));
        KeyWidths.Edits e = KeyWidths.withoutOldGlobe(savedBesideTheOldGlobe(), true);
        float[][] slots = KeyWidths.arrange(splitBottom(), e, W);
        assertNotNull(slots);
        assertEquals("3:c-11#0", splitBottom().items.get((int) slots[2][0]).id);
        // The spacebar is as wide as the user made it, 146 + 68, less a few pixels to be sure.
        assertEquals(214f, slots[3][2], 3.5f);
        float gap = slots[4][1] - (slots[3][1] + slots[3][2]);
        assertTrue("a pixel's rounding can't make it miss", gap > 0.12f * W + 2);
        // And the emoji key can go back over the gap.
        assertNotNull(KeyWidths.moved(Arrays.asList(splitBottom()), splitBottom(), "3:c-11#0", 2, e, W));
    }

    @Test
    public void aKeyGoesBackToItsWidthOnlyAsFarAsTheRowHasRoom() {
        // Both spacebars widened until the gap is at its least, the emoji key narrowed.
        List<KeyWidths.Row> rows = Arrays.asList(splitBottom());
        KeyWidths.Edits e = new KeyWidths.Edits();
        e.deltas.put("3:c-11#0", -0.02f);
        KeyWidths.widthTowards(rows, e, "3:c32#1", 0.2f, W);
        assertTrue(KeyWidths.fits(rows, e, W));
        // Its own width has no room: it gets what there is, and the row still fits.
        assertFalse(KeyWidths.widthTowards(rows, e, "3:c-11#0", 0f, W));
        assertTrue(KeyWidths.fits(rows, e, W));
        assertEquals(-0.02f, e.deltas.get("3:c-11#0"), 0.001f);
        // With room made, it gets all of it back.
        e.deltas.put("3:c32#1", 0.05f);
        assertTrue(KeyWidths.widthTowards(rows, e, "3:c-11#0", 0f, W));
        assertNull(e.deltas.get("3:c-11#0"));
    }

    @Test
    public void savedChangesThatDontFitAreNarrowedUntilTheyDo() {
        List<KeyWidths.Row> rows = Arrays.asList(splitBottom());
        KeyWidths.Edits saved = savedBesideTheOldGlobe();
        saved.removed.clear();
        assertFalse(KeyWidths.fits(rows, saved, W));
        KeyWidths.Edits e = KeyWidths.fitted(rows, saved, W);
        assertNotNull(e);
        float[][] slots = KeyWidths.arrange(splitBottom(), e, W);
        assertNotNull(slots);
        // The order is the user's, the gap at its least and a little over.
        assertEquals("3:c-11#0", splitBottom().items.get((int) slots[2][0]).id);
        float gap = slots[4][1] - (slots[3][1] + slots[3][2]);
        assertTrue(gap > 0.12f * W + 1 && gap < 0.12f * W + 8);
        // Each widened key gave the same share; what was saved is untouched.
        assertEquals(0.068f / 0.072f, e.deltas.get("3:c32#0") / e.deltas.get("3:c32#1"), 0.001f);
        assertEquals(0.068f, saved.deltas.get("3:c32#0"), 0f);
        // Changes that fit are left alone, and narrow keys are not a thing it can mend.
        assertSame(e, KeyWidths.fitted(rows, e, W));
        KeyWidths.Edits narrow = new KeyWidths.Edits();
        narrow.deltas.put("3:c44#0", -0.05f);
        assertNull(KeyWidths.fitted(rows, narrow, W));
    }

    @Test
    public void theMiddleOfANarrowKeyIsNotAHandle() {
        // A key 50 wide, handles that reach 24: the middle half lifts the key.
        assertTrue(KeyEditor.nearHandle(105, 100, 100, 150, 24));
        assertFalse(KeyEditor.nearHandle(115, 100, 100, 150, 24));
        assertFalse(KeyEditor.nearHandle(125, 150, 100, 150, 24));
        assertTrue(KeyEditor.nearHandle(140, 150, 100, 150, 24));
        // Outside the key the handle is as easy to catch as ever.
        assertTrue(KeyEditor.nearHandle(80, 100, 100, 150, 24));
        assertTrue(KeyEditor.nearHandle(170, 150, 100, 150, 24));
        // A wide key keeps its whole handle.
        assertTrue(KeyEditor.nearHandle(120, 100, 100, 400, 24));
    }

    @Test
    public void aSpacebarNeverGivesBackMoreThanItMay() {
        KeyWidths.Edits old = new KeyWidths.Edits();
        old.removed.add("3:c-10#0");
        float[][] slots = KeyWidths.arrange(splitBottom(), KeyWidths.withoutOldGlobe(old, true), W);
        assertNotNull(slots);
        assertEquals(218 * KeyWidths.MIN_KEY_FRACTION, slots[2][2], 1f);
        // A whole row shares its width out by itself.
        assertTrue(KeyWidths.withoutOldGlobe(savedBesideTheOldGlobe(), false).deltas.get("3:c32#0") > 0.06f);
    }

    @Test
    public void aGlobeMovedBeforeItBecameAnExtraKeyStaysWhereItWas() {
        KeyWidths.Edits old = new KeyWidths.Edits();
        old.orders.put(3, new ArrayList<>(Arrays.asList("3:c-3#0", "3:c-11#0", "3:c-10#0",
                "3:c44#0", "3:c32#0", "3:c46#0", "3:c10#0")));
        old.deltas.put("3:c-10#0", 0.02f);
        old.removed.add("2:c-10#0");
        KeyWidths.Edits e = KeyWidths.withoutOldGlobe(old, false);
        assertEquals(KeyWidths.EXTRA_GLOBE, e.orders.get(3).get(2));
        assertEquals(0.02f, e.deltas.get(KeyWidths.EXTRA_GLOBE), 0.0001f);
        assertTrue(e.removed.isEmpty());
        KeyWidths.Row row = KeyWidths.withGuests(bottom(), e, ALL, KEY);
        float[][] slots = KeyWidths.arrange(row, e, W);
        assertEquals(7, slots.length);
        assertEquals(KeyWidths.EXTRA_GLOBE, row.items.get((int) slots[2][0]).id);
        assertEquals(KEY + 0.02f * W, slots[2][2], 0.5f);
    }

    @Test
    public void anOrderNamingAKeyThatIsGoneKeepsTheRestInOrder() {
        // Saved while the Globe key was in the layout and never moved since: it is simply gone.
        KeyWidths.Edits e = new KeyWidths.Edits();
        e.orders.put(3, new ArrayList<>(Arrays.asList("3:c-3#0", "3:c-11#0", "3:nothing#0",
                "3:c44#0", "3:c32#0", "3:c46#0", "3:c10#0")));
        assertEquals(Arrays.asList(0, 2, 1, 3, 4, 5), KeyWidths.sequence(bottom(), e, W));
    }

    @Test
    public void theBarIsStoredAndReadBack() {
        KeyWidths.Edits e = KeyWidths.toBar(new KeyWidths.Edits(), "3:c-11#0", 4, ALL, known(),
                PLACES);
        assertEquals(e.bar, KeyWidths.decodeBar(KeyWidths.encodeBar(e.bar)));
        assertTrue(KeyWidths.decodeBar("x=1,=,3,4=").isEmpty());
        assertFalse(e.isEmpty());
        assertEquals(e.bar, e.copy().bar);
    }

    @Test
    public void whichButtonsThereAreIsAChangeOnlyWhenItChanges() {
        BarKeys.setOffered(false, false, false);
        assertTrue(BarKeys.setOffered(true, false, true));
        assertFalse(BarKeys.setOffered(true, false, true));
        assertEquals(Arrays.asList(KeyWidths.EXTRA_LAYOUT, KeyWidths.EXTRA_CLIPBOARD,
                KeyWidths.EXTRA_MIC, KeyWidths.EXTRA_GLOBE), BarKeys.offered());
    }
}
