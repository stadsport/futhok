package dev.flowtype.ime;

import java.util.ArrayList;
import java.util.List;

/**
 * The emoji panel's one long list, as rows: each section's emoji, a separator before every section
 * but the first, and an end that lets the last section reach the top. No Android code here.
 */
public final class EmojiRows {
    public enum Kind { EMOJI, SEPARATOR, EMPTY, END }

    public static final class Row {
        public final Kind kind;
        /** For a separator, the section it announces. */
        public final int section;
        /** The place in its section of the row's first emoji, and how many it has. */
        public final int from;
        public final int count;

        Row(final Kind kind, final int section, final int from, final int count) {
            this.kind = kind;
            this.section = section;
            this.from = from;
            this.count = count;
        }
    }

    private final List<Row> mRows = new ArrayList<>();
    private final int[] mStart;

    /** [sizes] and [columns] are per section. A section without emoji gets one row that says so. */
    public EmojiRows(final int[] sizes, final int[] columns) {
        mStart = new int[sizes.length];
        for (int s = 0; s < sizes.length; s++) {
            if (s > 0) mRows.add(new Row(Kind.SEPARATOR, s, 0, 0));
            mStart[s] = mRows.size();
            if (sizes[s] == 0) mRows.add(new Row(Kind.EMPTY, s, 0, 0));
            for (int from = 0; from < sizes[s]; from += columns[s]) {
                mRows.add(new Row(Kind.EMOJI, s, from, Math.min(columns[s], sizes[s] - from)));
            }
        }
        mRows.add(new Row(Kind.END, sizes.length - 1, 0, 0));
    }

    public int size() {
        return mRows.size();
    }

    public Row get(final int position) {
        return mRows.get(position);
    }

    /** Where a section's own rows start, after its separator. */
    public int startOf(final int section) {
        return mStart[section];
    }

    /** How many rows a section has, without its separator. */
    public int rowsIn(final int section) {
        return (section + 1 < mStart.length ? mStart[section + 1] : mRows.size()) - 1 - mStart[section];
    }

    /** The section that a row at the top of the list belongs to: a separator still to the one above. */
    public int sectionAt(final int position) {
        final Row row = mRows.get(Math.max(0, Math.min(position, mRows.size() - 1)));
        return row.kind == Kind.SEPARATOR ? row.section - 1 : row.section;
    }

    /** A tab's height in dp when [tabs] share [room]; when they can't, the last in view is cut in half. */
    public static float tabHeight(final float room, final int tabs) {
        final float least = 34;
        if (room >= least * tabs) return Math.min(48, room / tabs);
        final float whole = Math.max(1, (float) Math.floor(room / least - 0.5f));
        return room / (whole + 0.5f);
    }
}
