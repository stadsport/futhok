package dev.flowtype.ime;

/**
 * Whether the taps of a word fit a correction about as well as what was typed (docs/phases/phase-9.md,
 * task 2). A slip lands near the edge of the key that was meant; a word typed with care, such as a name
 * the dictionary lacks, lands on its own keys. Autocorrect is bolder for the first and holds back for
 * the second ({@link #threshold}). Plain numbers only, so the measuring harness runs the same code.
 */
public final class TapFit {
    private TapFit() {}

    /** The keys of the keyboard in use. */
    public interface Keys {
        /**
         * Puts the middle and size of the key for this letter that is nearest to (x, y) into
         * out as {centre x, centre y, width, height}; false if the keyboard has no such key.
         */
        boolean key(int codePoint, int x, int y, float[] out);
    }

    /** No answer: the words differ in length, a tap or a key is missing. */
    public static final float UNKNOWN = Float.NaN;

    /**
     * How much further the taps are from the correction's keys than from the typed ones, over the
     * letters that differ: the average of (distance to the correction's key)² - (distance to the typed
     * key)², in key sizes. About 0 when each such tap is at the border between the two keys, about 1
     * when it is in the middle of the typed key and the other key is its neighbour.
     */
    public static float gap(final CharSequence typed, final CharSequence correction, final int[] xs, final int[] ys,
            final Keys keys) {
        final int length = typed.length();
        if (length != correction.length() || xs.length < length || ys.length < length) return UNKNOWN;
        final float[] a = new float[4], b = new float[4];
        float sum = 0;
        int differing = 0;
        for (int i = 0; i < length; i++) {
            final int was = Character.toLowerCase(typed.charAt(i)), now = Character.toLowerCase(correction.charAt(i));
            if (was == now) continue;
            if (xs[i] < 0 || ys[i] < 0 || !keys.key(was, xs[i], ys[i], a) || !keys.key(now, xs[i], ys[i], b)) return UNKNOWN;
            sum += squared(xs[i], ys[i], b) - squared(xs[i], ys[i], a);
            differing++;
        }
        return differing == 0 ? UNKNOWN : sum / differing;
    }

    /** Up to this gap the taps fit the correction as well as the typed word: any correction ranked first is made. */
    static final float BOLD_GAP = 0.3f;
    /** From this gap on the taps were on the typed keys: the threshold is raised by {@link #CAREFUL}. */
    static final float CAREFUL_GAP = 0.6f;
    static final float CAREFUL = 0.25f / 0.185f;

    /**
     * The autocorrection threshold for a correction whose taps have this {@link #gap}: none while they
     * fit it, rising evenly to more than usual once they clearly don't. Unchanged without a gap, and
     * when autocorrect is off or set to always correct.
     */
    public static float threshold(final float usual, final float gap) {
        if (Float.isNaN(gap) || usual <= 0 || usual > 1) return usual;
        if (gap <= BOLD_GAP) return 0;
        final float careful = usual * CAREFUL;
        return gap >= CAREFUL_GAP ? careful : careful * (gap - BOLD_GAP) / (CAREFUL_GAP - BOLD_GAP);
    }

    private static float squared(final int x, final int y, final float[] key) {
        final float dx = (x - key[0]) / key[2], dy = (y - key[1]) / key[3];
        return dx * dx + dy * dy;
    }
}
