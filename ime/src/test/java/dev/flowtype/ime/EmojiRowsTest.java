package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import dev.flowtype.ime.EmojiRows.Kind;

import org.junit.Test;

public class EmojiRowsTest {
    private static String shape(final EmojiRows rows) {
        final StringBuilder out = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            final EmojiRows.Row r = rows.get(i);
            out.append(r.kind == Kind.EMOJI ? r.section + ":" + r.from + "+" + r.count
                    : r.kind == Kind.SEPARATOR ? "-" : r.kind == Kind.EMPTY ? "empty" : "end").append(' ');
        }
        return out.toString().trim();
    }

    @Test
    public void sectionsFollowEachOtherWithASeparatorBetween() {
        final EmojiRows rows = new EmojiRows(new int[] {2, 7, 4}, new int[] {3, 3, 2});
        assertEquals("0:0+2 - 1:0+3 1:3+3 1:6+1 - 2:0+2 2:2+2 end", shape(rows));
        assertEquals(0, rows.startOf(0));
        assertEquals(2, rows.startOf(1));
        assertEquals(6, rows.startOf(2));
        assertEquals(1, rows.rowsIn(0));
        assertEquals(3, rows.rowsIn(1));
        assertEquals(2, rows.rowsIn(2));
    }

    @Test
    public void nothingRecentStillHasARow() {
        final EmojiRows rows = new EmojiRows(new int[] {0, 3}, new int[] {3, 3});
        assertEquals("empty - 1:0+3 end", shape(rows));
        assertEquals(1, rows.rowsIn(0));
    }

    @Test
    public void theTopRowTellsTheSection() {
        final EmojiRows rows = new EmojiRows(new int[] {2, 7, 4}, new int[] {3, 3, 2});
        final int[] sections = {0, 0, 1, 1, 1, 1, 2, 2, 2};
        for (int i = 0; i < sections.length; i++) assertEquals("row " + i, sections[i], rows.sectionAt(i));
        for (int s = 0; s < 3; s++) assertEquals("a tab selects itself", s, rows.sectionAt(rows.startOf(s)));
        assertEquals(0, rows.sectionAt(-1));
        assertEquals(2, rows.sectionAt(99));
    }

    @Test
    public void tabsShareTheHeightOrShowThatThereAreMore() {
        assertEquals("enough room", 40, EmojiRows.tabHeight(440, 11), 0.01);
        assertEquals("not too far apart", 48, EmojiRows.tabHeight(900, 11), 0.01);
        for (final float room : new float[] {120, 200, 255, 300, 373}) {
            final float height = EmojiRows.tabHeight(room, 11);
            assertTrue(room + ": big enough to hit", height >= 34);
            assertEquals(room + ": half a tab at the end", 0.5, room / height % 1, 0.01);
        }
    }
}
