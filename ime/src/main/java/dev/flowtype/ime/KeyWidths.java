package dev.flowtype.ime;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The user's changes to the letters keyboard from the placement editor, and how a row of keys
 * makes room for them: key widths, keys removed, and keys moved within their row.
 *
 * <p>Widths: letters all share one width (the {@link #LETTERS} entry); any other key has its own
 * entry, by its row and what it is. A change is kept as a fraction of the keyboard's width, so it
 * survives resizing the keyboard. Only keys that are not letters or the spacebar ({@link
 * Item#movable}) may be removed or moved, and only within their own row.
 *
 * <p>Making room: on a split row each half is laid out from its outer edge and the gap between
 * them takes the difference, down to {@link #MIN_GAP_FRACTION}. On a whole row, the other
 * non-letter keys without a width of their own give way, in proportion to their widths (mostly
 * the spacebar); a row of letters alone shrinks or grows about its middle, within the keyboard.
 * Letters never give way. No key gets narrower than {@link #MIN_KEY_FRACTION} of its own width.
 *
 * <p>The bar above the keys (the suggestion strip) is a row of key-sized places ({@link #barGrid}).
 * Its buttons, and the Globe key, are extra keys ({@link #EXTRAS}): each is in a place of the bar,
 * in a row of the keyboard as a guest, or removed. A key of the keyboard that may move may also
 * go up into the bar ({@link #mayGoInBar}). The suggestions take the places left over ({@link
 * BarWords}).
 * Plain logic, no Android, except storage.
 */
public final class KeyWidths {
    /** The entry for all letters. */
    public static final String LETTERS = "letters";
    /** In a row's order: where a split row's gap is. */
    public static final String GAP = "|";
    /** The number row's index; the rows below count from 0, with or without it. */
    public static final int NUMBER_ROW = -1;
    /** The extra keys: the bar's buttons and the Globe key. Not part of any layout file. */
    public static final String EXTRA_LAYOUT = "x:layout", EXTRA_CLIPBOARD = "x:clipboard",
            EXTRA_TRANSLATOR = "x:translator", EXTRA_MIC = "x:mic", EXTRA_GLOBE = "x:globe";
    /** All of them, in the order they come as guests of a row. */
    public static final List<String> EXTRAS = Collections.unmodifiableList(java.util.Arrays.asList(
            EXTRA_LAYOUT, EXTRA_CLIPBOARD, EXTRA_TRANSLATOR, EXTRA_MIC, EXTRA_GLOBE));
    /** Key codes of the bar's buttons as keys of the keyboard (the mic is the shortcut key, -7). */
    public static final int CODE_LAYOUT = -17, CODE_CLIPBOARD = -18, CODE_TRANSLATOR = -19;
    /** No key narrower than this fraction of its width in the layout. */
    public static final float MIN_KEY_FRACTION = 0.7f;
    /** A space between keys this wide (fraction of the keyboard) splits the row in two. */
    public static final float SPLIT_GAP_FRACTION = 0.1f;
    /** The split gap shrinks no further than this (fraction of the keyboard). */
    public static final float MIN_GAP_FRACTION = 0.12f;

    private KeyWidths() {}

    /** A key as the layout files place it. Slots include the gap around the key. */
    public static final class Item {
        public final String id;
        public final boolean letter;
        /** May be removed and moved: not a letter, not the spacebar. */
        public final boolean movable;
        public final float left, width;
        /** A short name to draw: the key's label, or a symbol for an icon key. */
        public final String label;
        /** An extra key in this row: not in the layout, so it has no place of its own there. */
        public final boolean guest;
        /** The key's code, 0 if not known; what it types if that is a text (".com"), else null. */
        public final int code;
        public final String text;
        /** The keyboard's icon for the key (its icon set's number), 0 for none. */
        public final int icon;

        public Item(String id, boolean letter, boolean movable, float left, float width,
                String label) {
            this(id, letter, movable, left, width, label, false, 0, null, 0);
        }

        public Item(String id, boolean letter, boolean movable, float left, float width,
                String label, boolean guest, int code, String text, int icon) {
            this.id = id;
            this.letter = letter;
            this.movable = movable && !letter;
            this.left = left;
            this.width = width;
            this.label = label;
            this.guest = guest;
            this.code = code;
            this.text = text;
            this.icon = icon;
        }

        public float right() {
            return left + width;
        }
    }

    /** A row of keys, left to right, between the keyboard's inner edges. */
    public static final class Row {
        public final int index;
        public final List<Item> items;
        public final float left, right, top, height;

        public Row(int index, List<Item> items, float left, float right, float top, float height) {
            this.index = index;
            this.items = Collections.unmodifiableList(new ArrayList<>(items));
            this.left = left;
            this.right = right;
            this.top = top;
            this.height = height;
        }

        public int indexOf(String id) {
            for (int i = 0; i < items.size(); i++) if (items.get(i).id.equals(id)) return i;
            return -1;
        }

        /** How many of the items the layout has; guests come after them. */
        int layoutCount() {
            int n = 0;
            while (n < items.size() && !items.get(n).guest) n++;
            return n;
        }
    }

    /**
     * The user's changes: widths, removed keys, the order of rows whose keys moved, and the keys
     * in the bar.
     */
    public static final class Edits {
        public final Map<String, Float> deltas;
        public final Set<String> removed;
        /**
         * Row index to its keys' ids left to right, with {@link #GAP} in a split row. An extra key
         * named here is a guest of that row.
         */
        public final Map<Integer, List<String>> orders;
        /** Place in the bar to the key there, for the keys the user put somewhere in the bar. */
        public final Map<Integer, String> bar;

        public Edits() {
            this(new HashMap<>(), new LinkedHashSet<>(), new HashMap<>());
        }

        public Edits(Map<String, Float> deltas, Set<String> removed,
                Map<Integer, List<String>> orders) {
            this(deltas, removed, orders, new java.util.TreeMap<>());
        }

        public Edits(Map<String, Float> deltas, Set<String> removed,
                Map<Integer, List<String>> orders, Map<Integer, String> bar) {
            this.deltas = deltas;
            this.removed = removed;
            this.orders = orders;
            this.bar = bar;
        }

        public Edits copy() {
            Map<Integer, List<String>> orders = new HashMap<>();
            for (Map.Entry<Integer, List<String>> e : this.orders.entrySet()) {
                orders.put(e.getKey(), new ArrayList<>(e.getValue()));
            }
            return new Edits(new HashMap<>(deltas), new LinkedHashSet<>(removed), orders,
                    new java.util.TreeMap<>(bar));
        }

        public boolean isEmpty() {
            return deltas.isEmpty() && removed.isEmpty() && orders.isEmpty() && bar.isEmpty();
        }

        /** Whether the key is not in its row: removed, or up in the bar. */
        public boolean gone(String id) {
            return removed.contains(id) || bar.containsValue(id);
        }

        /** The row an extra key is a guest of, or null. */
        public Integer rowOfGuest(String id) {
            if (gone(id)) return null;
            Integer found = null;
            for (Map.Entry<Integer, List<String>> o : orders.entrySet()) {
                if (o.getKey() != NUMBER_ROW && o.getValue().contains(id)
                        && (found == null || o.getKey() < found)) {
                    found = o.getKey();
                }
            }
            return found;
        }

        public static Edits ofDeltas(Map<String, Float> deltas) {
            return new Edits(deltas, new LinkedHashSet<>(), new HashMap<>());
        }
    }

    /** What a key is, for its entry: its lower-case letter, code, or label. */
    public static String baseId(int code, String label, boolean outputText) {
        if (code > 0 && Character.isLetter(code)) {
            return new String(Character.toChars(Character.toLowerCase(code)));
        }
        if (!outputText && code != 0) return "c" + code;
        return "t" + (label == null ? "" : label);
    }

    /**
     * The key whose changes this one takes on. Some fields put another key in a key's place: in web and
     * email address fields "/" or "@" for the comma and ".com" for the emoji key, in password fields "!"
     * for the emoji key, and elsewhere Enter in its other forms. They go where the user put the usual key, at its width.
     */
    public static String standsFor(String baseId, boolean addressField,
            boolean passwordField) {
        if (baseId.equals("c-8") || baseId.equals("c-9") || baseId.equals("c-12")) return "c10"; // Enter
        if (passwordField && baseId.equals("c33")) return "c-11"; // "!": the emoji key
        if (!addressField) return baseId;
        if (baseId.equals("c47") || baseId.equals("c64")) return "c44"; // "/" and "@": the comma
        return baseId.startsWith("t.") ? "c-11" : baseId; // ".com": the emoji key
    }

    /** A key's entry: its row, what it is, and which of that kind in the row (g twice). */
    public static String id(int row, String baseId, int occurrence) {
        return row + ":" + baseId + "#" + occurrence;
    }

    /** What to draw on a key in the editor: its label, or a symbol for an icon key. */
    public static String glyph(int code, String label) {
        switch (code) {
            case -1: return "\u21E7"; // ⇧
            case -5: return "\u232B"; // ⌫
            case '\n': return "\u21B5"; // ↵
            case ' ': return "space";
            case -10: return "\u25CE"; // ◎, a plain globe (the emoji is in colour)
            case -11: return "\u263A"; // ☺
            case -6: return "\u2699"; // ⚙
            case -7: return "\u25C9"; // ◉
            case CODE_LAYOUT: return "\u2328"; // ⌨
            case CODE_CLIPBOARD: return "\u2398"; // ⎘
            case CODE_TRANSLATOR: return "\u6587"; // 文
            default: return label == null ? "" : label;
        }
    }

    /** A key's name for the width readout. */
    public static String name(Item item) {
        if (item.letter) return "All letters";
        switch (item.label) {
            case "\u21E7": return "Shift";
            case "\u232B": return "Backspace";
            case "\u21B5": return "Enter";
            case "space": return "Space";
            case "\u25CE": return "Keyboard switcher";
            case "\u263A": return "Emoji";
            case "\u2699": return "Settings";
            case "\u25C9": return "Microphone";
            case "\u2328": return "Layout and settings";
            case "\u2398": return "Clipboard";
            case "\u6587": return "Translator";
            default: return item.label;
        }
    }

    public static boolean isLetter(int code) {
        return code > 0 && Character.isLetter(code);
    }

    /** Whether a key may be removed and moved: not a letter, not the spacebar. */
    public static boolean isMovable(int code) {
        return !isLetter(code) && code != ' ';
    }

    /** An extra key's code. */
    public static int extraCode(String id) {
        switch (id) {
            case EXTRA_LAYOUT: return CODE_LAYOUT;
            case EXTRA_CLIPBOARD: return CODE_CLIPBOARD;
            case EXTRA_TRANSLATOR: return CODE_TRANSLATOR;
            case EXTRA_MIC: return -7;
            case EXTRA_GLOBE: return -10;
            default: return 0;
        }
    }

    public static boolean isExtra(String id) {
        return EXTRAS.contains(id);
    }

    /** An extra key as an item, [width] wide wherever it is a guest. */
    public static Item extra(String id, float width) {
        int code = extraCode(id);
        return new Item(id, false, true, 0, width, glyph(code, null), true, code, null, 0);
    }

    /** Whether a key may be removed. The layout button may not: it is the way back to the editor. */
    public static boolean removable(Item item) {
        return item.movable && !EXTRA_LAYOUT.equals(item.id);
    }

    /**
     * Whether a key may go up into the bar: one that may move, except Shift and the symbols key,
     * which show the keyboard's state, and the number row's keys.
     */
    public static boolean mayGoInBar(Item item) {
        if (!item.movable) return false;
        if (item.guest) return true;
        return item.code != -1 && item.code != -3 && !item.id.startsWith(NUMBER_ROW + ":");
    }

    /**
     * [row] with the extra keys that are its guests after its own: those of [offered] that the
     * row's order names.
     */
    public static Row withGuests(Row row, Edits edits, List<String> offered, float guestWidth) {
        if (row.index == NUMBER_ROW) return row;
        List<String> order = edits.orders.get(row.index);
        if (order == null) return row;
        List<Item> items = null;
        for (String id : EXTRAS) {
            Integer at = offered.contains(id) ? edits.rowOfGuest(id) : null;
            if (at == null || at != row.index || row.indexOf(id) >= 0) continue;
            if (items == null) items = new ArrayList<>(row.items);
            items.add(extra(id, guestWidth));
        }
        return items == null ? row : new Row(row.index, items, row.left, row.right, row.top, row.height);
    }

    /** {@link #withGuests(Row, Edits, List, float)} for every row. */
    public static List<Row> withGuests(List<Row> rows, Edits edits, List<String> offered,
            float guestWidth) {
        List<Row> out = new ArrayList<>();
        for (Row row : rows) out.add(withGuests(row, edits, offered, guestWidth));
        return out;
    }

    // The bar

    /**
     * The bar's places: {left edge, width of a place, how many}, as many key-sized places as fit
     * between [left] and [right].
     */
    public static float[] barGrid(float left, float right, float keyWidth) {
        int n = keyWidth <= 0 ? 10 : Math.round((right - left) / keyWidth);
        n = Math.max(4, Math.min(40, n));
        return new float[] {left, (right - left) / n, n};
    }

    /** The place nearest to [want] that [taken] doesn't hold, or -1. */
    static int freePlace(Map<Integer, String> taken, int want, int places) {
        for (int d = 0; d < places; d++) {
            if (want - d >= 0 && want - d < places && !taken.containsKey(want - d)) return want - d;
            if (want + d >= 0 && want + d < places && !taken.containsKey(want + d)) return want + d;
        }
        return -1;
    }

    /**
     * What is in the bar: place to key. First the keys the user put there, then the extra keys
     * that are nowhere else, in their usual places: the layout button and the clipboard from the
     * left end, the translator and the mic at the right end. The Globe key has no usual place.
     *
     * @param offered the extra keys there are now (the clipboard only while its history is on)
     * @param known the ids of the keyboard's keys, which may be in the bar too
     */
    public static Map<Integer, String> barPlaces(Edits edits, List<String> offered,
            Set<String> known, int places) {
        Map<Integer, String> out = new java.util.TreeMap<>();
        for (Map.Entry<Integer, String> e : edits.bar.entrySet()) {
            String id = e.getValue();
            if (out.containsValue(id) || edits.removed.contains(id)) continue;
            if (isExtra(id) ? !offered.contains(id) : !known.contains(id)) continue;
            int at = freePlace(out, Math.max(0, Math.min(places - 1, e.getKey())), places);
            if (at >= 0) out.put(at, id);
        }
        String[] fromLeft = {EXTRA_LAYOUT, EXTRA_CLIPBOARD}, fromRight = {EXTRA_MIC, EXTRA_TRANSLATOR};
        for (int side = 0; side < 2; side++) {
            int next = side == 0 ? 0 : places - 1;
            for (String id : side == 0 ? fromLeft : fromRight) {
                if (!offered.contains(id) || edits.removed.contains(id) || out.containsValue(id)
                        || edits.rowOfGuest(id) != null) {
                    continue;
                }
                while (next >= 0 && next < places && out.containsKey(next)) next += side == 0 ? 1 : -1;
                int at = next >= 0 && next < places ? next : freePlace(out, next, places);
                if (at >= 0) out.put(at, id);
            }
        }
        return out;
    }

    /** [edits] without the key anywhere: not in the bar, a row's order or the removed keys. */
    private static Edits without(Edits edits, String id) {
        Edits e = edits.copy();
        e.bar.values().remove(id);
        e.removed.remove(id);
        for (List<String> order : e.orders.values()) order.remove(id);
        return e;
    }

    /** With the bar as it is now written down, so that a change to it leaves the rest in place. */
    private static Edits barWritten(Edits edits, List<String> offered, Set<String> known,
            int places) {
        Edits e = edits.copy();
        Map<Integer, String> now = barPlaces(edits, offered, known, places);
        // Keys that are not there now (a button whose feature is off) keep what was written.
        for (Map.Entry<Integer, String> old : edits.bar.entrySet()) {
            if (!now.containsValue(old.getValue()) && !now.containsKey(old.getKey())) {
                now.put(old.getKey(), old.getValue());
            }
        }
        e.bar.clear();
        e.bar.putAll(now);
        return e;
    }

    /**
     * [edits] with the key in the bar's place [place]. A key already there changes places with it
     * if it came from the bar, and otherwise moves to the nearest free place. Null if there is no room.
     */
    public static Edits toBar(Edits edits, String id, int place, List<String> offered,
            Set<String> known, int places) {
        if (place < 0 || place >= places) return null;
        Edits written = barWritten(edits, offered, known, places);
        Integer from = null;
        for (Map.Entry<Integer, String> b : written.bar.entrySet()) {
            if (b.getValue().equals(id)) from = b.getKey();
        }
        Edits e = without(written, id);
        String there = e.bar.get(place);
        e.bar.put(place, id);
        if (there != null) {
            int to = from != null ? from : freePlace(e.bar, place, places);
            if (to < 0) return null;
            e.bar.put(to, there);
        }
        return e;
    }

    /**
     * [edits] with the key in the row [row] (with its guests as [edits] has them), before the
     * [position]th of the keys and gap now there. Null if the key may not be there or doesn't fit.
     */
    public static Edits toRow(List<Row> rows, Row row, String id, int position, Edits edits,
            List<String> offered, Set<String> known, int places, float guestWidth,
            float keyboardWidth) {
        if (row.index == NUMBER_ROW) return null;
        if (!isExtra(id) && row.indexOf(id) < 0) return null; // a key of another row
        Edits e = without(barWritten(edits, offered, known, places), id);
        Row bare = withGuests(strip(row), e, offered, guestWidth);
        e.removed.add(id); // the others, as they are without it
        List<String> order = orderOf(bare, sequence(bare, e, keyboardWidth));
        e.removed.remove(id);
        order.add(Math.max(0, Math.min(order.size(), position)), id);
        e.orders.put(row.index, order);
        return fits(withGuests(stripAll(rows), e, offered, guestWidth), e, keyboardWidth) ? e : null;
    }

    /** [edits] with the key removed; null if it may not be, or the rest doesn't fit without it. */
    public static Edits toTray(List<Row> rows, Item item, Edits edits, List<String> offered,
            Set<String> known, int places, float guestWidth, float keyboardWidth) {
        if (!removable(item)) return null;
        Edits e = without(barWritten(edits, offered, known, places), item.id);
        // The Globe key is away unless it is put somewhere; the others are away once removed.
        if (!EXTRA_GLOBE.equals(item.id)) e.removed.add(item.id);
        return fits(withGuests(stripAll(rows), e, offered, guestWidth), e, keyboardWidth) ? e : null;
    }

    /**
     * [edits] with the key taken out of wherever it is, for seeing where the others are without
     * it. A key of the keyboard counts as removed; an extra key is just nowhere.
     */
    public static Edits lifted(Edits edits, String id, List<String> offered, Set<String> known,
            int places) {
        Edits e = without(barWritten(edits, offered, known, places), id);
        e.removed.add(id);
        return e;
    }

    /**
     * [edits] with a key of the keyboard back in its row, next to its neighbour in the layout;
     * null if it doesn't fit.
     */
    public static Edits toOwnRow(List<Row> rows, String id, Edits edits, List<String> offered,
            Set<String> known, int places, float guestWidth, float keyboardWidth) {
        if (isExtra(id)) return null;
        Edits e = without(barWritten(edits, offered, known, places), id);
        return fits(withGuests(stripAll(rows), e, offered, guestWidth), e, keyboardWidth) ? e : null;
    }

    /** The extra keys that are away: removed, or the Globe key never put anywhere. */
    public static List<String> extrasAway(Edits edits, List<String> offered, Set<String> known,
            int places) {
        List<String> out = new ArrayList<>();
        Map<Integer, String> bar = barPlaces(edits, offered, known, places);
        for (String id : EXTRAS) {
            if (offered.contains(id) && !bar.containsValue(id) && edits.rowOfGuest(id) == null) {
                out.add(id);
            }
        }
        return out;
    }

    /** [row] as the layout has it, without guests. */
    public static Row strip(Row row) {
        int n = row.layoutCount();
        return n == row.items.size() ? row
                : new Row(row.index, row.items.subList(0, n), row.left, row.right, row.top, row.height);
    }

    public static List<Row> stripAll(List<Row> rows) {
        List<Row> out = new ArrayList<>();
        for (Row row : rows) out.add(strip(row));
        return out;
    }

    static float delta(Item item, Map<String, Float> deltas) {
        Float d = deltas.get(item.letter ? LETTERS : item.id);
        return d == null ? 0f : d;
    }

    /**
     * The keys of a row left to right, as indices into its items with -1 for the split gap:
     * the user's order if it still names exactly the keys left, otherwise the layout's.
     */
    public static List<Integer> sequence(Row row, Edits edits, float keyboardWidth) {
        int split = splitAfter(row, keyboardWidth);
        int own = row.layoutCount();
        List<String> order = edits.orders.get(row.index);
        if (order != null) {
            List<Integer> seq = new ArrayList<>();
            Set<Integer> seen = new HashSet<>();
            int gaps = 0;
            for (String id : order) {
                if (GAP.equals(id)) {
                    gaps++;
                    seq.add(-1);
                    continue;
                }
                // A key that is no longer there, or away, leaves the rest as the user has it.
                int i = row.indexOf(id);
                if (i < 0 || edits.gone(id) || !seen.add(i)) continue;
                seq.add(i);
            }
            if (gaps == (split >= 0 ? 1 : 0)) {
                // A key of the row the order doesn't name goes next to its neighbour in the layout.
                for (int i = 0; i < own; i++) {
                    if (edits.gone(row.items.get(i).id) || seen.contains(i)) continue;
                    int at = split >= 0 && i > split ? seq.indexOf(-1) + 1 : 0;
                    for (int k = i - 1; k >= 0; k--) {
                        int there = seq.indexOf(k);
                        if (there >= 0) {
                            at = Math.max(at, there + 1);
                            break;
                        }
                    }
                    seq.add(at, i);
                }
                return seq;
            }
        }
        List<Integer> seq = new ArrayList<>();
        for (int i = 0; i < own; i++) {
            if (!edits.gone(row.items.get(i).id)) seq.add(i);
            if (i == split) seq.add(-1);
        }
        return seq;
    }

    /** {@link #sequence} as ids, for storing a row's order. */
    public static List<String> orderOf(Row row, List<Integer> seq) {
        List<String> out = new ArrayList<>();
        for (int i : seq) out.add(i < 0 ? GAP : row.items.get(i).id);
        return out;
    }

    /**
     * [edits] with the key [id] one place further to the right ([by] 1) or left (-1), over the split
     * gap too; null if it is at the end or doesn't fit there.
     */
    public static Edits moved(List<Row> rows, Row row, String id, int by, Edits edits, float keyboardWidth) {
        List<Integer> seq = sequence(row, edits, keyboardWidth);
        int from = seq.indexOf(row.indexOf(id)), to = from + by;
        if (from < 0 || to < 0 || to >= seq.size()) return null;
        Collections.swap(seq, from, to);
        Edits e = edits.copy();
        e.orders.put(row.index, orderOf(row, seq));
        return fits(rows, e, keyboardWidth) ? e : null;
    }

    /** [edits] with the removed key [id] back where the layout has it, or null if it doesn't fit. */
    public static Edits putBack(List<Row> rows, Row row, String id, Edits edits, float keyboardWidth) {
        Edits e = edits.copy();
        if (!e.removed.remove(id)) return null;
        List<String> order = e.orders.get(row.index);
        if (order != null) {
            // Next to its neighbour in the layout; the rest stays as the user has it.
            int i = row.indexOf(id), at = 0;
            for (int k = i - 1; k >= 0; k--) {
                int there = order.indexOf(row.items.get(k).id);
                if (there >= 0) {
                    at = there + 1;
                    break;
                }
            }
            order.add(at, id);
        }
        return fits(rows, e, keyboardWidth) ? e : null;
    }

    /**
     * Lays out a row with the user's changes.
     *
     * @return the keys left, left to right, each {item index, left, width}; or null if they
     *     don't fit (a key too narrow, the gap too small, the row past the keyboard's edges).
     */
    public static float[][] arrange(Row row, Edits edits, float keyboardWidth) {
        return arrange(row, sequence(row, edits, keyboardWidth), edits.deltas, keyboardWidth);
    }

    /** {@link #arrange(Row, Edits, float)} for a given sequence. */
    public static float[][] arrange(Row row, List<Integer> seq, Map<String, Float> deltas,
            float keyboardWidth) {
        List<Item> items = row.items;
        int n = items.size();
        float[] w = new float[n];
        for (int i = 0; i < n; i++) {
            Item it = items.get(i);
            w[i] = it.width + delta(it, deltas) * keyboardWidth;
            if (w[i] < it.width * MIN_KEY_FRACTION - 0.01f) return null;
        }
        int gapAt = seq.indexOf(-1);
        int own = row.layoutCount();
        if (own == 0) return null;
        List<float[]> out = new ArrayList<>();
        if (gapAt >= 0) {
            // Left half from the row's start, right half from its end; the gap between.
            float x = items.get(0).left;
            int prev = -1;
            for (int k = 0; k < gapAt; k++) {
                int i = seq.get(k);
                if (prev >= 0) x += spaceBetween(items, prev, i);
                out.add(new float[] {i, x, w[i]});
                x += w[i];
                prev = i;
            }
            float leftEnd = x;
            List<float[]> right = new ArrayList<>();
            x = items.get(own - 1).right();
            prev = -1;
            for (int k = seq.size() - 1; k > gapAt; k--) {
                int i = seq.get(k);
                if (prev >= 0) x -= spaceBetween(items, i, prev);
                x -= w[i];
                right.add(0, new float[] {i, x, w[i]});
                prev = i;
            }
            out.addAll(right);
            return x - leftEnd >= MIN_GAP_FRACTION * keyboardWidth - 0.01f
                    ? out.toArray(new float[0][]) : null;
        }
        // A whole row: the other non-letter keys without their own width give way.
        Set<Integer> present = new HashSet<>(seq);
        float change = 0, absorbing = 0;
        for (int i = 0; i < n; i++) {
            Item it = items.get(i);
            // A guest takes room the layout never gave it, and gives none.
            change += (present.contains(i) ? w[i] : 0) - (it.guest ? 0 : it.width);
            if (present.contains(i) && !it.letter && !it.guest && !deltas.containsKey(it.id)) {
                absorbing += it.width;
            }
        }
        if (absorbing > 0 && Math.abs(change) > 0.001f) {
            for (int i : seq) {
                Item it = items.get(i);
                if (it.letter || it.guest || deltas.containsKey(it.id)) continue;
                w[i] -= change * it.width / absorbing;
                if (w[i] < it.width * MIN_KEY_FRACTION - 0.01f) return null;
            }
            change = 0;
        }
        // Whatever is left (a row of letters) is shared by both sides.
        float x = items.get(0).left - change / 2;
        int prev = -1;
        for (int i : seq) {
            if (prev >= 0) x += spaceBetween(items, prev, i);
            out.add(new float[] {i, x, w[i]});
            x += w[i];
            prev = i;
        }
        if (out.isEmpty()) return new float[0][];
        boolean inside = out.get(0)[1] >= row.left - 0.5f && x <= row.right + 0.5f;
        return inside ? out.toArray(new float[0][]) : null;
    }

    /** The space the layout put between two keys if they were neighbours; else none. */
    private static float spaceBetween(List<Item> items, int a, int b) {
        return b == a + 1 && !items.get(b).guest
                ? Math.max(0, items.get(b).left - items.get(a).right()) : 0;
    }

    /**
     * Lays out a row with widths only, each item's {left, width} in the row's order; null if
     * they don't fit.
     */
    public static float[][] layout(Row row, Map<String, Float> deltas, float keyboardWidth) {
        float[][] arranged = arrange(row, Edits.ofDeltas(deltas), keyboardWidth);
        if (arranged == null) return null;
        float[][] out = new float[row.items.size()][];
        for (float[] a : arranged) out[(int) a[0]] = new float[] {a[1], a[2]};
        return out;
    }

    /** Index of the last item of the left half, if the row is split; else -1. */
    static int splitAfter(Row row, float keyboardWidth) {
        int best = -1;
        float widest = SPLIT_GAP_FRACTION * keyboardWidth;
        for (int i = 0; i + 1 < row.layoutCount(); i++) {
            float gap = row.items.get(i + 1).left - row.items.get(i).right();
            if (gap >= widest) {
                widest = gap;
                best = i;
            }
        }
        return best;
    }

    /** Whether every row fits these changes. */
    public static boolean fits(List<Row> rows, Edits edits, float keyboardWidth) {
        for (Row row : rows) {
            // The number row follows the letters if it can and otherwise stays as laid out.
            if (row.index != NUMBER_ROW && arrange(row, edits, keyboardWidth) == null) return false;
        }
        return true;
    }

    /**
     * Brings a key's change in width as near to [want] as every row still fits, from what it is.
     * Changes [edits]; returns whether it got all the way.
     */
    public static boolean widthTowards(List<Row> rows, Edits edits, String key, float want,
            float keyboardWidth) {
        Float now = edits.deltas.get(key);
        if (tryWidth(rows, edits, key, want, keyboardWidth)) return true;
        float lo = now == null ? 0f : now, hi = want;
        for (int i = 0; i < 12; i++) {
            float mid = (lo + hi) / 2;
            if (tryWidth(rows, edits, key, mid, keyboardWidth)) lo = mid;
            else hi = mid;
        }
        tryWidth(rows, edits, key, lo, keyboardWidth);
        return false;
    }

    /** Gives a key this change in width if every row then fits; otherwise leaves it. */
    public static boolean tryWidth(List<Row> rows, Edits edits, String key, float delta,
            float keyboardWidth) {
        Float before = edits.deltas.get(key);
        if (Math.abs(delta) < 1e-5f) edits.deltas.remove(key);
        else edits.deltas.put(key, delta);
        if (fits(rows, edits, keyboardWidth)) return true;
        if (before == null) edits.deltas.remove(key);
        else edits.deltas.put(key, before);
        return false;
    }

    /**
     * [edits] themselves if every row fits. Otherwise a copy in which the widened keys of the
     * rows that don't fit are narrowed, all by the same share, until every row does: saved
     * changes are then shown as near as they can be, where they would not be shown at all
     * (a keyboard a few pixels narrower than the one they were made on is enough). Null if
     * narrowing them is not enough.
     */
    public static Edits fitted(List<Row> rows, Edits edits, float keyboardWidth) {
        Set<String> wide = new HashSet<>();
        for (Row row : rows) {
            if (row.index == NUMBER_ROW || arrange(row, edits, keyboardWidth) != null) continue;
            for (Item item : row.items) {
                String key = item.letter ? LETTERS : item.id;
                Float d = edits.deltas.get(key);
                if (d != null && d > 0) wide.add(key);
            }
        }
        if (wide.isEmpty()) return fits(rows, edits, keyboardWidth) ? edits : null;
        Edits e = edits.copy();
        if (!fits(rows, shared(e, edits, wide, 0f), keyboardWidth)) return null;
        float lo = 0f, hi = 1f;
        for (int i = 0; i < 12; i++) {
            float mid = (lo + hi) / 2;
            if (fits(rows, shared(e, edits, wide, mid), keyboardWidth)) lo = mid;
            else hi = mid;
        }
        // A little narrower than the most that fits, so that a pixel's rounding can't undo it.
        return shared(e, edits, wide, Math.max(0f, lo - 0.02f));
    }

    private static Edits shared(Edits into, Edits from, Set<String> keys, float share) {
        for (String key : keys) {
            float d = from.deltas.get(key) * share;
            if (d < 1e-5f) into.deltas.remove(key);
            else into.deltas.put(key, d);
        }
        return into;
    }

    /** Whether every row fits these widths. */
    public static boolean fits(List<Row> rows, Map<String, Float> deltas, float keyboardWidth) {
        return fits(rows, Edits.ofDeltas(deltas), keyboardWidth);
    }

    // Storage, per screen and orientation, split or not: widths as "entry=change;...", removed
    // keys as "id,id", each moved row's order as "id,|,id", the bar as "place=id,place=id".

    static String encode(Map<String, Float> deltas) {
        StringBuilder sb = new StringBuilder();
        List<String> keys = new ArrayList<>(deltas.keySet());
        Collections.sort(keys);
        for (String k : keys) {
            float v = deltas.get(k);
            if (v == 0 || k.indexOf(';') >= 0 || k.indexOf('=') >= 0) continue;
            if (sb.length() > 0) sb.append(';');
            sb.append(k).append('=').append(v);
        }
        return sb.toString();
    }

    static Map<String, Float> decode(String s) {
        Map<String, Float> out = new HashMap<>();
        if (s == null || s.isEmpty()) return out;
        for (String part : s.split(";")) {
            int eq = part.lastIndexOf('=');
            if (eq <= 0) continue;
            try {
                float v = Float.parseFloat(part.substring(eq + 1));
                if (!Float.isNaN(v) && !Float.isInfinite(v) && v != 0) out.put(part.substring(0, eq), v);
            } catch (NumberFormatException ignored) {
                // A damaged entry is dropped.
            }
        }
        return out;
    }

    static String encodeList(List<String> ids) {
        StringBuilder sb = new StringBuilder();
        for (String id : ids) {
            if (id.isEmpty() || id.indexOf(',') >= 0) continue;
            if (sb.length() > 0) sb.append(',');
            sb.append(id);
        }
        return sb.toString();
    }

    static List<String> decodeList(String s) {
        List<String> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String id : s.split(",")) if (!id.isEmpty()) out.add(id);
        return out;
    }

    private static final String PREFS = "flowtype_key_widths";
    private static final String REMOVED = ".removed", ORDER = ".order", BAR = ".bar";
    /** The Globe key as a key of the layout, which it was until the bar's buttons could move. */
    private static final java.util.regex.Pattern OLD_GLOBE =
            java.util.regex.Pattern.compile("\\d+:c-10#\\d+");

    static String encodeBar(Map<Integer, String> bar) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<Integer, String> e : new java.util.TreeMap<>(bar).entrySet()) {
            parts.add(e.getKey() + "=" + e.getValue());
        }
        return encodeList(parts);
    }

    static Map<Integer, String> decodeBar(String s) {
        Map<Integer, String> out = new java.util.TreeMap<>();
        for (String part : decodeList(s)) {
            int eq = part.indexOf('=');
            if (eq <= 0 || eq == part.length() - 1) continue;
            try {
                int place = Integer.parseInt(part.substring(0, eq));
                String id = part.substring(eq + 1);
                if (place >= 0 && !out.containsValue(id)) out.put(place, id);
            } catch (NumberFormatException ignored) {
                // A damaged entry is dropped.
            }
        }
        return out;
    }

    /**
     * Changes saved while the Globe key was part of the layout: where the user moved it, it stays,
     * as a guest of that row; its width stays too. Where it was never touched it is gone, as it
     * now is for everyone.
     *
     * <p>On a split keyboard the spacebar beside it took over its width. Where the user had
     * removed or moved the Globe key, that row was saved against the narrower spacebar and may
     * no longer fit (the gap has a minimum): the spacebar gives the width back.
     */
    static Edits withoutOldGlobe(Edits edits, boolean split) {
        Set<String> rows = new HashSet<>();
        for (List<String> order : edits.orders.values()) {
            for (int i = 0; i < order.size(); i++) {
                if (!OLD_GLOBE.matcher(order.get(i)).matches()) continue;
                rows.add(order.get(i).substring(0, order.get(i).indexOf(':')));
                order.set(i, EXTRA_GLOBE);
            }
        }
        for (String id : edits.removed) {
            if (OLD_GLOBE.matcher(id).matches()) rows.add(id.substring(0, id.indexOf(':')));
        }
        for (String row : rows) {
            if (!split) break;
            String space = row + ":c32#0";
            Float had = edits.deltas.get(space);
            float now = (had == null ? 0f : had) - (SPLIT_SPACE - OLD_SPLIT_SPACE) - OLD_GLOBE_SLACK;
            edits.deltas.put(space, Math.max(now, -(1 - MIN_KEY_FRACTION) * SPLIT_SPACE + 0.0005f));
        }
        for (String id : new ArrayList<>(edits.deltas.keySet())) {
            if (OLD_GLOBE.matcher(id).matches()) edits.deltas.put(EXTRA_GLOBE, edits.deltas.remove(id));
        }
        for (String id : new ArrayList<>(edits.removed)) {
            if (OLD_GLOBE.matcher(id).matches()) edits.removed.remove(id);
        }
        return edits;
    }

    /** The left spacebar of a split keyboard, as a fraction of it: now, and beside the Globe key. */
    private static final float SPLIT_SPACE = 0.218f, OLD_SPLIT_SPACE = 0.146f;
    /**
     * A little more than the Globe key's width is given back: keys are whole pixels wide, and a row
     * saved with its gap at the least must not miss fitting by one of them.
     */
    private static final float OLD_GLOBE_SLACK = 0.003f;

    static String storageKey(int screenWidthDp, int orientation, boolean split) {
        return KeyboardPlacement.screenKey(screenWidthDp, orientation) + (split ? "s" : "");
    }

    private static SharedPreferences prefs(Context context) {
        return context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String key(Context context, boolean split) {
        Configuration c = context.getResources().getConfiguration();
        return storageKey(c.screenWidthDp, c.orientation, split);
    }

    public static Edits load(Context context, boolean split) {
        SharedPreferences p = prefs(context);
        String k = key(context, split);
        Map<Integer, List<String>> orders = new HashMap<>();
        for (Map.Entry<String, ?> e : p.getAll().entrySet()) {
            if (!e.getKey().startsWith(k + ORDER) || !(e.getValue() instanceof String)) continue;
            try {
                int row = Integer.parseInt(e.getKey().substring((k + ORDER).length()));
                orders.put(row, decodeList((String) e.getValue()));
            } catch (NumberFormatException ignored) {
                // Not one of ours.
            }
        }
        return withoutOldGlobe(new Edits(decode(p.getString(k, "")),
                new LinkedHashSet<>(decodeList(p.getString(k + REMOVED, ""))), orders,
                decodeBar(p.getString(k + BAR, ""))), split);
    }

    /** Whether, on any screen, one of the extra keys is among the keys of the keyboard. */
    public static boolean anyGuests(Context context) {
        for (Map.Entry<String, ?> e : prefs(context).getAll().entrySet()) {
            if (!e.getKey().contains(ORDER) || !(e.getValue() instanceof String)) continue;
            for (String id : decodeList((String) e.getValue())) {
                if (isExtra(id) || OLD_GLOBE.matcher(id).matches()) return true;
            }
        }
        return false;
    }

    public static void save(Context context, boolean split, Edits edits) {
        SharedPreferences p = prefs(context);
        String k = key(context, split);
        SharedPreferences.Editor e = p.edit();
        for (String name : p.getAll().keySet()) {
            if (name.startsWith(k + ORDER)) e.remove(name);
        }
        String widths = encode(edits.deltas);
        if (widths.isEmpty()) e.remove(k);
        else e.putString(k, widths);
        String removed = encodeList(new ArrayList<>(edits.removed));
        if (removed.isEmpty()) e.remove(k + REMOVED);
        else e.putString(k + REMOVED, removed);
        for (Map.Entry<Integer, List<String>> o : edits.orders.entrySet()) {
            e.putString(k + ORDER + o.getKey(), encodeList(o.getValue()));
        }
        String bar = encodeBar(edits.bar);
        if (bar.isEmpty()) e.remove(k + BAR);
        else e.putString(k + BAR, bar);
        e.apply();
    }
}
