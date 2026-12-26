package dev.flowtype.typingeval;

import dev.flowtype.ime.TiltMath;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A QWERTY letter layout in pixels. Only letter keys: the measurements type lowercase words.
 *
 * <ul>
 *   <li>{@code cover}: sized like the Fold7 cover screen's keyboard, 10 keys across 1080 px,
 *       rows 160 px high.
 *   <li>{@code split}: FlowType's split layout on the main screen (ime/src/flowlayout), 1968 px
 *       wide, keys 7.2% of the width, the left half within 0-40% and the right within 60-100%.
 *   <li>{@code split-dup}: the same with the right half's extra g and v keys.
 *   <li>{@code cover-es}, {@code split-es}: the Spanish layouts, with ñ after l. The middle row
 *       has ten keys, so on the cover screen it starts at the edge; the split one has the extra
 *       v but no room for the extra g.
 * </ul>
 *
 * <p>A letter with an accent is typed on its plain letter's key, as on the phone, where the
 * dictionary then puts the accent back: {@link #plain}.
 */
public final class Layout {
    public final String name;
    public final int width;
    public final int height;
    /** The usual key size, as LatinIME's "most common key width/height". */
    public final int keyWidth;
    public final int keyHeight;
    public final List<Key> keys = new ArrayList<>();

    public static final class Key {
        public final int code, x, y, width, height;

        Key(int code, int x, int y, int width, int height) {
            this.code = code;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }

        public float centerX() { return x + width / 2f; }
        public float centerY() { return y + height / 2f; }

        /** Squared distance from a point to this key's rectangle (0 inside it). */
        public long squaredDistanceTo(int px, int py) {
            long dx = Math.max(0, Math.max(x - px, px - (x + width - 1)));
            long dy = Math.max(0, Math.max(y - py, py - (y + height - 1)));
            return dx * dx + dy * dy;
        }
    }

    private Layout(String name, int width, int keyWidth, int keyHeight) {
        this(name, width, 3 * keyHeight, keyWidth, keyHeight);
    }

    private Layout(String name, int width, int height, int keyWidth, int keyHeight) {
        this.name = name;
        this.width = width;
        this.height = height;
        this.keyWidth = keyWidth;
        this.keyHeight = keyHeight;
    }

    /**
     * A keyboard as recorded on the phone (SwipeReplay): every key LatinIME gives its engine,
     * which is those with a code from the space up (letters, space, punctuation). Each key is
     * {code, x, y, width, height}.
     */
    public static Layout recorded(String name, int width, int height, int keyWidth, int keyHeight,
                                  List<int[]> keys) {
        Layout l = new Layout(name, width, height, keyWidth, keyHeight);
        for (int[] k : keys) {
            if (k[0] >= ' ') l.keys.add(new Key(k[0], k[1], k[2], k[3], k[4]));
        }
        return l;
    }

    public static Layout named(String name) {
        switch (name) {
            case "cover": return cover();
            case "split": return split(false);
            case "split-dup": return split(true);
            case "cover-es": return coverSpanish();
            case "split-es": return splitSpanish();
            default: throw new IllegalArgumentException(
                    "Unknown layout: " + name + " (cover, split, split-dup, cover-es, split-es)");
        }
    }

    /** 10 keys across 1080 px, rows 160 px high; rows offset by half a key and a key and a half. */
    public static Layout cover() {
        Layout l = new Layout("cover", 1080, 108, 160);
        String[] rows = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        int[] offsets = {0, 54, 162};
        for (int row = 0; row < rows.length; row++) {
            for (int i = 0; i < rows[row].length(); i++) {
                l.add(rows[row].charAt(i), offsets[row] + i * 108, row, 108);
            }
        }
        return l;
    }

    /** The cover screen's Spanish layout: ñ after l, the middle row from edge to edge. */
    public static Layout coverSpanish() {
        Layout l = new Layout("cover-es", 1080, 108, 160);
        String[] rows = {"qwertyuiop", "asdfghjkl\u00f1", "zxcvbnm"};
        int[] offsets = {0, 0, 162};
        for (int row = 0; row < rows.length; row++) {
            for (int i = 0; i < rows[row].length(); i++) {
                l.add(rows[row].charAt(i), offsets[row] + i * 108, row, 108);
            }
        }
        return l;
    }

    /** The split Spanish layout (ime/src/flowlayout, rows_spanish.xml): h j k l ñ under y u i o p. */
    public static Layout splitSpanish() {
        Layout l = new Layout("split-es", 1968, pct(1968, 7.2), 160);
        l.addRun("qwert", 0, 0);
        l.addRun("yuiop", 0, 64);
        l.addRun("asdfg", 1, 3.6);
        l.addRun("hjkl\u00f1", 1, 64);
        l.addRun("zxcv", 2, 7.2);
        l.addRun("v", 2, 62.2);
        l.addRun("bnm", 2, 69.4);
        return l;
    }

    /** FlowType's split layout: positions in percent of the width, as in its XML. */
    public static Layout split(boolean duplicates) {
        Layout l = new Layout(duplicates ? "split-dup" : "split", 1968, pct(1968, 7.2), 160);
        l.addRun("qwert", 0, 0);
        l.addRun("yuiop", 0, 64);
        l.addRun("asdfg", 1, 3.6);
        // The right half's middle row starts half a key into the gap, where the extra g sits.
        if (duplicates) l.addRun("g", 1, 60.4);
        l.addRun("hjkl", 1, 67.6);
        l.addRun("zxcv", 2, 7.2);
        // With the extra v, the row sits a quarter key left so Delete can be wider.
        if (duplicates) l.addRun("v", 2, 62.2);
        l.addRun("bnm", 2, duplicates ? 69.4 : 64);
        return l;
    }

    /** This layout with FlowType's number row above it: ten keys 80% of a row high, over the letters. */
    public Layout withNumberRow() {
        int row = Math.round(0.8f * keyHeight);
        Layout l = new Layout(name + "+numbers", width, height + row, keyWidth, keyHeight);
        String top = "qwertyuiop", digits = "1234567890";
        for (int i = 0; i < top.length(); i++) {
            Key below = keyFor(top.charAt(i));
            l.keys.add(new Key(digits.charAt(i), below.x, 0, below.width, row));
        }
        for (Key k : keys) l.keys.add(new Key(k.code, k.x, k.y + row, k.width, k.height));
        return l;
    }

    /** The layout the system properties typingeval.layout and typingeval.numberrow ask for. */
    public static Layout chosen() {
        Layout l = named(System.getProperty("typingeval.layout", "cover"));
        return Boolean.getBoolean("typingeval.numberrow") ? l.withNumberRow() : l;
    }

    /** How a split layout's halves are turned by [degrees], as on the phone. */
    public TiltMath tilt(float degrees) {
        return new TiltMath(degrees, width, height, 0.4f * width);
    }

    /** This layout with every key's middle where a tilt draws it; the keys' boxes stay upright. */
    public Layout turned(TiltMath tilt) {
        Layout l = new Layout(name + "-turned", width, tilt.height(), keyWidth, keyHeight);
        for (Key k : keys) {
            float[] at = tilt.toScreen(tilt.isLeft(k.centerX()), k.centerX(), k.centerY());
            l.keys.add(new Key(k.code, Math.round(at[0] - k.width / 2f), Math.round(at[1] - k.height / 2f), k.width, k.height));
        }
        return l;
    }

    private void addRun(String letters, int row, double startPercent) {
        for (int i = 0; i < letters.length(); i++) {
            int x = pct(width, startPercent + 7.2 * i);
            add(letters.charAt(i), x, row, pct(width, startPercent + 7.2 * (i + 1)) - x);
        }
    }

    private void add(char code, int x, int row, int keyW) {
        keys.add(new Key(code, x, row * keyHeight, keyW, keyHeight));
    }

    private static int pct(int total, double percent) {
        return (int) Math.round(total * percent / 100);
    }

    /** The first key for a letter, or null if the layout has none (apostrophes, hyphens). */
    public Key keyFor(int code) {
        int typed = plain(code);
        for (Key key : keys) if (key.code == typed) return key;
        return null;
    }

    /**
     * The letter typed for a letter: itself if it has a key (ñ on a Spanish layout), otherwise
     * the letter without its accent (á is typed on a, and ñ on n where there is no ñ key).
     */
    public int plain(int code) {
        if (code < 0x80) return code;
        for (Key key : keys) if (key.code == code) return code;
        String parts = java.text.Normalizer.normalize(new String(Character.toChars(code)), java.text.Normalizer.Form.NFD);
        return parts.codePointAt(0);
    }

    /** Whether every letter of a word has a key here, its own or its plain letter's; "ø" has none. */
    public boolean types(String word) {
        return word.codePoints().allMatch(c -> keyFor(c) != null);
    }

    /** A word as its keys spell it: {@link #plain} of every letter. */
    public String plain(String word) {
        StringBuilder out = new StringBuilder();
        word.codePoints().forEach(c -> out.appendCodePoint(plain(c)));
        return out.toString();
    }

    /**
     * The key a typist aims at for a letter. A letter with several keys gets one of them at
     * random; the random source is used only then, so layouts without repeats type exactly as
     * before.
     */
    public Key keyToAimAt(int code, Random random) {
        List<Key> copies = new ArrayList<>();
        int typed = plain(code);
        for (Key key : keys) if (key.code == typed) copies.add(key);
        if (copies.size() <= 1) return copies.isEmpty() ? null : copies.get(0);
        return copies.get(random.nextInt(copies.size()));
    }

    /**
     * {@link #keyAt}, but in the middle of a word the bottom tenth of a number's key counts as the letter
     * below, as in FlowType's TapTargets.
     */
    public Key keyTyped(int px, int py, boolean afterLetter) {
        Key key = keyAt(px, py);
        if (!afterLetter || !Character.isDigit(key.code) || py < key.y + 0.9f * key.height) return key;
        return keyAt(px, key.y + key.height);
    }

    /** The key a touch lands on: the nearest one, so touches off the edge still hit a key. */
    public Key keyAt(int px, int py) {
        Key best = null;
        long bestDistance = Long.MAX_VALUE;
        for (Key key : keys) {
            long d = key.squaredDistanceTo(px, py);
            if (d < bestDistance) {
                best = key;
                bestDistance = d;
            }
        }
        return best;
    }
}
