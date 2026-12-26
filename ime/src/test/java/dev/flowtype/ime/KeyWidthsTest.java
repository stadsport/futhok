package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class KeyWidthsTest {
    private static final float W = 1000;

    private static KeyWidths.Item key(String id, float left, float width) {
        return new KeyWidths.Item(id, false, true, left, width, id);
    }

    private static KeyWidths.Item letter(String id, float left) {
        return new KeyWidths.Item(id, true, false, left, 72, id);
    }

    /** Split row: shift z x | gap | v b Delete. */
    private static KeyWidths.Row splitRow() {
        return new KeyWidths.Row(2, Arrays.asList(
                key("shift", 0, 90), letter("z", 90), letter("x", 162),
                letter("v", 620), letter("b", 692), key("del", 764, 236)), 0, W, 0, 100);
    }

    /** Whole row: ?123 , space . Enter. */
    private static KeyWidths.Row wholeRow() {
        return new KeyWidths.Row(3, Arrays.asList(
                key("sym", 0, 150), key("comma", 150, 100), key("space", 250, 500),
                key("period", 750, 100), key("enter", 850, 150)), 0, W, 0, 100);
    }

    /** Whole row of letters, indented: a s d. */
    private static KeyWidths.Row lettersRow() {
        return new KeyWidths.Row(1, Arrays.asList(letter("a", 100), letter("s", 172), letter("d", 244)),
                0, 416, 0, 100);
    }

    private static Map<String, Float> deltas(Object... kv) {
        Map<String, Float> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], (Float) kv[i + 1]);
        return m;
    }

    @Test
    public void spanishsOwnLetterIsALetterLikeAnyOther() {
        assertTrue(KeyWidths.isLetter('\u00f1'));
        assertFalse(KeyWidths.isMovable('\u00f1'));
        assertEquals("\u00f1", KeyWidths.baseId('\u00d1', "\u00d1", false));
    }

    /** Spanish's middle row: ten letters from edge to edge, so it takes changes as the top row does. */
    @Test
    public void aFullRowOfLettersStaysWithinTheKeyboard() {
        List<KeyWidths.Item> keys = new ArrayList<>();
        String letters = "asdfghjkl\u00f1";
        for (int i = 0; i < letters.length(); i++) {
            keys.add(new KeyWidths.Item(letters.substring(i, i + 1), true, false, 100 * i, 100, letters.substring(i, i + 1)));
        }
        KeyWidths.Row row = new KeyWidths.Row(1, keys, 0, W, 0, 100);
        for (float change : new float[] {0.02f, -0.02f}) {
            float[][] out = KeyWidths.layout(row, deltas(KeyWidths.LETTERS, change), W);
            // Wider letters don't fit a row that is already full: no layout, as for q to p.
            assertEquals(change > 0, out == null);
            if (out == null) continue;
            assertTrue(out[0][0] >= -0.01);
            assertTrue(out[9][0] + out[9][1] <= W + 0.01);
            for (int i = 1; i < 10; i++) {
                assertEquals(out[0][1], out[i][1], 0.01);
                assertTrue(out[i][0] >= out[i - 1][0] + out[i - 1][1] - 0.01);
            }
        }
    }

    @Test
    public void noChangesKeepsTheLayout() {
        float[][] out = KeyWidths.layout(splitRow(), deltas(), W);
        assertEquals(620, out[3][0], 0.01);
        assertEquals(236, out[5][1], 0.01);
    }

    @Test
    public void leftHalfGrowsIntoTheGap() {
        float[][] out = KeyWidths.layout(splitRow(), deltas("shift", 0.03f), W);
        assertEquals(120, out[0][1], 0.01);
        assertEquals(120, out[1][0], 0.01); // z moved right
        assertEquals(192, out[2][0], 0.01);
        assertEquals(620, out[3][0], 0.01); // right half untouched
    }

    @Test
    public void rightHalfGrowsIntoTheGapFromTheRight() {
        float[][] out = KeyWidths.layout(splitRow(), deltas("del", 0.02f), W);
        assertEquals(256, out[5][1], 0.01);
        assertEquals(744, out[5][0], 0.01);
        assertEquals(1000, out[5][0] + out[5][1], 0.01); // still at the right edge
        assertEquals(600, out[3][0], 0.01); // v moved left
    }

    @Test
    public void lettersAllChangeTogether() {
        float[][] out = KeyWidths.layout(splitRow(), deltas(KeyWidths.LETTERS, 0.01f), W);
        assertEquals(82, out[1][1], 0.01);
        assertEquals(82, out[2][1], 0.01);
        assertEquals(82, out[3][1], 0.01);
        assertEquals(82, out[4][1], 0.01);
        assertEquals(90, out[0][1], 0.01);
    }

    @Test
    public void theGapHasAMinimum() {
        // The gap is 620 - 234 = 386; it may shrink to 120.
        assertNotNull(KeyWidths.layout(splitRow(), deltas("del", 0.2f), W));
        assertNull(KeyWidths.layout(splitRow(), deltas("del", 0.27f), W));
    }

    @Test
    public void noKeyNarrowerThanItsMinimum() {
        assertNotNull(KeyWidths.layout(splitRow(), deltas(KeyWidths.LETTERS, -0.021f), W));
        assertNull(KeyWidths.layout(splitRow(), deltas(KeyWidths.LETTERS, -0.025f), W));
    }

    @Test
    public void wholeRowTakesFromTheOtherNonLetterKeys() {
        float[][] out = KeyWidths.layout(wholeRow(), deltas("enter", 0.05f), W);
        assertEquals(200, out[4][1], 0.01);
        // The other four (850 wide) give 50 between them, by width: space gives 29.4.
        assertEquals(500 - 50 * 500 / 850f, out[2][1], 0.01);
        assertEquals(1000, out[4][0] + out[4][1], 0.01);
        assertEquals(0, out[0][0], 0.01);
    }

    @Test
    public void keysWithTheirOwnWidthDontGiveWay() {
        float[][] out = KeyWidths.layout(wholeRow(),
                deltas("enter", 0.05f, "sym", 0.02f), W);
        assertEquals(170, out[0][1], 0.01);
        assertEquals(200, out[4][1], 0.01);
        assertEquals(1000, out[4][0] + out[4][1], 0.01);
    }

    @Test
    public void aRowOfLettersStaysCentred() {
        float[][] out = KeyWidths.layout(lettersRow(), deltas(KeyWidths.LETTERS, -0.006f), W);
        assertEquals(66, out[0][1], 0.01);
        assertEquals(109, out[0][0], 0.01); // 18 less, 9 each side
        assertNull(KeyWidths.layout(lettersRow(), deltas(KeyWidths.LETTERS, 0.07f), W));
    }

    @Test
    public void ids() {
        assertEquals("g", KeyWidths.baseId('G', "G", false));
        assertEquals("c-5", KeyWidths.baseId(-5, null, false));
        assertEquals("t.com", KeyWidths.baseId(-4, ".com", true));
        assertEquals("2:g#1", KeyWidths.id(2, "g", 1));
        assertTrue(KeyWidths.isLetter('q'));
        assertFalse(KeyWidths.isLetter(','));
    }

    @Test
    public void storageRoundTrip() {
        Map<String, Float> m = deltas(KeyWidths.LETTERS, -0.01f, "3:c-5#0", 0.025f, "0:x#0", 0f);
        Map<String, Float> back = KeyWidths.decode(KeyWidths.encode(m));
        assertEquals(2, back.size());
        assertEquals(0.025f, back.get("3:c-5#0"), 0);
        assertTrue(KeyWidths.decode("junk;a=;=1;b=x;c=NaN").isEmpty());
    }

    @Test
    public void fitsChecksEveryRow() {
        assertTrue(KeyWidths.fits(Arrays.asList(splitRow(), wholeRow()), deltas(), W));
        assertFalse(KeyWidths.fits(Arrays.asList(splitRow(), lettersRow()),
                deltas(KeyWidths.LETTERS, 0.07f), W));
    }

    /** Split bottom row: sym globe space | space emoji enter. */
    private static KeyWidths.Row splitBottom() {
        return new KeyWidths.Row(3, Arrays.asList(
                key("sym", 0, 100), key("globe", 100, 80), key("spaceL", 180, 200),
                key("spaceR", 620, 200), key("emoji", 820, 80), key("enter", 900, 100)),
                0, W, 0, 100);
    }

    private static KeyWidths.Edits edits() {
        return new KeyWidths.Edits();
    }

    @Test
    public void removingALeftKeyShrinksTheLeftHalfAwayFromTheGap() {
        KeyWidths.Edits e = edits();
        e.removed.add("globe");
        float[][] out = KeyWidths.arrange(splitBottom(), e, W);
        assertEquals(5, out.length);
        assertEquals(0, out[0][0], 0); // sym
        assertEquals(2, out[1][0], 0); // spaceL, now next to sym
        assertEquals(100, out[1][1], 0.01);
        assertEquals(620, out[2][1], 0.01); // right half as it was
    }

    @Test
    public void removingOnAWholeRowGrowsTheOtherKeys() {
        KeyWidths.Edits e = edits();
        e.removed.add("comma");
        float[][] out = KeyWidths.arrange(wholeRow(), e, W);
        assertEquals(4, out.length);
        float total = 0;
        for (float[] k : out) total += k[2];
        assertEquals(1000, total, 0.01);
        assertEquals(1000, out[3][1] + out[3][2], 0.01);
    }

    @Test
    public void theGlobeCanBeSwappedForTheEmojiKey() {
        // Remove the globe, move the emoji key to where it was.
        KeyWidths.Row row = splitBottom();
        KeyWidths.Edits e = edits();
        e.removed.add("globe");
        e.orders.put(3, Arrays.asList("sym", "emoji", "spaceL", "|", "spaceR", "enter"));
        float[][] out = KeyWidths.arrange(row, e, W);
        assertNotNull(out);
        assertEquals(4, out[1][0], 0); // emoji second
        assertEquals(100, out[1][1], 0.01);
        assertEquals(180, out[2][1], 0.01); // spaceL where it was
        assertEquals(5, out[4][0], 0); // enter
        assertEquals(1000, out[4][1] + out[4][2], 0.01);
        assertEquals(700, out[3][1], 0.01); // spaceR moved right, gap wider
    }

    @Test
    public void keysAnOrderDoesNotNameGoNextToTheirNeighbours() {
        // The emoji key was moved to the left half; the keys the order misses (one that came
        // back from the bar, say) take their places around it, each on its own side of the gap.
        KeyWidths.Edits e = edits();
        e.orders.put(3, Arrays.asList("sym", "emoji", "|", "enter"));
        java.util.List<Integer> seq = KeyWidths.sequence(splitBottom(), e, W);
        assertEquals(Arrays.asList(0, 1, 2, 4, -1, 3, 5), seq);
    }

    @Test
    public void anOrderForARowSplitDifferentlyIsIgnored() {
        KeyWidths.Edits e = edits();
        e.orders.put(3, Arrays.asList("sym", "emoji", "enter")); // no gap: not this row's order
        java.util.List<Integer> seq = KeyWidths.sequence(splitBottom(), e, W);
        assertEquals(Arrays.asList(0, 1, 2, -1, 3, 4, 5), seq);
    }

    @Test
    public void orderRoundTripsThroughIds() {
        KeyWidths.Row row = splitBottom();
        java.util.List<Integer> seq = Arrays.asList(0, 4, 2, -1, 3, 1, 5);
        KeyWidths.Edits e = edits();
        e.orders.put(3, KeyWidths.orderOf(row, seq));
        assertEquals(seq, KeyWidths.sequence(row, e, W));
    }

    @Test
    public void movableKeys() {
        assertTrue(KeyWidths.isMovable(-11));
        assertTrue(KeyWidths.isMovable(-1));
        assertFalse(KeyWidths.isMovable(' '));
        assertFalse(KeyWidths.isMovable('a'));
        assertFalse(new KeyWidths.Item("a", true, true, 0, 10, "a").movable);
    }

    @Test
    public void listStorageRoundTrip() {
        java.util.List<String> ids = Arrays.asList("3:c-11#0", "|", "3:c10#0");
        assertEquals(ids, KeyWidths.decodeList(KeyWidths.encodeList(ids)));
        assertTrue(KeyWidths.decodeList("").isEmpty());
    }

    @Test
    public void theNumberRowFollowsTheLettersButNeverHoldsThemBack() {
        java.util.List<KeyWidths.Item> numbers = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            numbers.add(new KeyWidths.Item("-1:c" + i + "#0", true, true, i * 100, 100, "" + i));
        }
        KeyWidths.Row row = new KeyWidths.Row(KeyWidths.NUMBER_ROW, numbers, 0, W, 0, 80);
        assertFalse("numbers stay", numbers.get(0).movable);
        assertEquals(90f, KeyWidths.layout(row, deltas(KeyWidths.LETTERS, -0.01f), W)[0][1], 0.01f);
        Map<String, Float> wider = deltas(KeyWidths.LETTERS, 0.01f);
        assertNull(KeyWidths.layout(row, wider, W));
        assertTrue(KeyWidths.fits(Arrays.asList(row, splitRow()), wider, W));
    }

    /** The inner screen's bottom row; [emoji] and [comma] as the field has them. */
    private static KeyWidths.Row bottomRow(int comma, String emoji, boolean addressField) {
        String[] bases = {"c-3", "c" + comma, "c32", "c32", "c46", emoji, "c10"};
        float[][] at = {{0, 90}, {90, 72}, {162, 218}, {620, 164}, {784, 72}, {856, 72}, {928, 72}};
        java.util.List<KeyWidths.Item> items = new java.util.ArrayList<>();
        for (int i = 0; i < bases.length; i++) {
            String base = KeyWidths.standsFor(bases[i], addressField, false);
            items.add(new KeyWidths.Item(KeyWidths.id(3, base, i == 3 ? 1 : 0), false,
                    !base.equals("c32"), at[i][0], at[i][1], bases[i]));
        }
        return new KeyWidths.Row(3, items, 0, W, 0, 100);
    }

    /** Else a moved emoji key came back in address fields, and the tilt went with it. */
    @Test
    public void addressFieldsKeepTheUsersRow() {
        KeyWidths.Edits e = new KeyWidths.Edits();
        e.orders.put(3, Arrays.asList("3:c-3#0", "3:c44#0", "3:c-11#0", "3:c32#0", "|",
                "3:c32#1", "3:c46#0", "3:c10#0"));
        e.deltas.put("3:c32#1", 0.07f);
        float[][] usual = KeyWidths.arrange(bottomRow(',', "c-11", false), e, W);
        assertEquals("the emoji key is on the left", 5, (int) usual[2][0]);
        for (int comma : new int[] {'/', '@'}) {
            float[][] address = KeyWidths.arrange(bottomRow(comma, "t.com", true), e, W);
            for (int i = 0; i < usual.length; i++) {
                org.junit.Assert.assertArrayEquals(usual[i], address[i], 0f);
            }
        }
    }

    @Test
    public void onlyStandInsTakeAnotherKeysPlace() {
        assertEquals("c10", KeyWidths.standsFor("c-12", false, false));
        assertEquals("c47", KeyWidths.standsFor("c47", false, false));
        assertEquals("c46", KeyWidths.standsFor("c46", true, false));
        assertEquals("q", KeyWidths.standsFor("q", true, false));
        assertEquals("c-11", KeyWidths.standsFor("c33", false, true));
        assertEquals("c33", KeyWidths.standsFor("c33", false, false));
    }

    /** What a screen reader's actions do in the editor. */
    @Test
    public void keysMoveOnePlaceAndStopAtTheEnd() {
        KeyWidths.Row row = splitBottom();
        List<KeyWidths.Row> rows = Arrays.asList(row);
        String first = row.items.get(0).id, second = row.items.get(1).id;
        KeyWidths.Edits none = new KeyWidths.Edits();
        assertNull(KeyWidths.moved(rows, row, first, -1, none, W));
        KeyWidths.Edits e = KeyWidths.moved(rows, row, first, 1, none, W);
        assertEquals(Arrays.asList(second, first), e.orders.get(row.index).subList(0, 2));
        assertTrue("the given changes stay as they were", none.isEmpty());
        assertEquals(KeyWidths.sequence(row, none, W),
                KeyWidths.sequence(row, KeyWidths.moved(rows, row, first, -1, e, W), W));
    }

    @Test
    public void aRemovedKeyComesBackBesideItsNeighbour() {
        KeyWidths.Row row = splitBottom();
        List<KeyWidths.Row> rows = Arrays.asList(row);
        String first = row.items.get(0).id, second = row.items.get(1).id;
        KeyWidths.Edits e = new KeyWidths.Edits();
        assertNull("it is there", KeyWidths.putBack(rows, row, second, e, W));
        e.removed.add(second);
        KeyWidths.Edits back = KeyWidths.putBack(rows, row, second, e, W);
        assertTrue(back.isEmpty());
        // The same in a row whose keys were moved.
        KeyWidths.Edits moved = KeyWidths.moved(rows, row, first, 1, new KeyWidths.Edits(), W);
        List<String> order = new ArrayList<>(moved.orders.get(row.index));
        moved.removed.add(second);
        moved.orders.get(row.index).remove(second);
        List<String> now = KeyWidths.putBack(rows, row, second, moved, W).orders.get(row.index);
        assertEquals(order.size(), now.size());
        assertEquals(now.indexOf(first) + 1, now.indexOf(second));
    }
}
