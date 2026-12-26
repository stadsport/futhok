package dev.flowtype.ime;

import java.util.Locale;

/**
 * Where the user's fingers land compared with the middle of the key they meant, as shares of a key's
 * width and height. One average for the whole keyboard and one for each part of it (four rows by four
 * columns) that says how that part differs. Both start as if a few dozen taps had landed dead centre,
 * so little evidence moves them little, and older taps fade. The same rule as
 * tools/typing-eval/tap_replay.py, where the numbers were chosen on real taps.
 */
final class TapModel {
    static final int ROWS = 4;
    static final int COLUMNS = 4;
    private static final float WEIGHT = 40;
    private static final float PART_WEIGHT = 25;
    private static final float FADE = 1 - 1f / 1500;
    /** Never more than half a key. */
    static final float MOST = 0.5f;
    /** Further off than this is another word or a slip, not an offset. */
    static final float FAR_X = 1.6f;
    static final float FAR_Y = 1.2f;

    /** Sums of x and y offsets and the number of taps: the whole keyboard, then each part. */
    private final float[][] mSums = new float[1 + ROWS * COLUMNS][3];

    private static int part(final float x, final float y) {
        final int row = Math.max(0, Math.min(ROWS - 1, (int) (ROWS * y)));
        return 1 + row * COLUMNS + Math.max(0, Math.min(COLUMNS - 1, (int) (COLUMNS * x)));
    }

    /** The offset to expect at (x, y), as shares of the keyboard: [across, down] in shares of a key. */
    float[] at(final float x, final float y) {
        final float[] all = mSums[0], part = mSums[part(x, y)];
        final float[] out = new float[2];
        for (int i = 0; i < 2; i++) {
            final float o = all[i] / (all[2] + WEIGHT) + part[i] / (part[2] + PART_WEIGHT);
            out[i] = Math.max(-MOST, Math.min(MOST, o));
        }
        return out;
    }

    /** The average over the whole keyboard: [across, down] in shares of a key. */
    float[] overall() {
        final float[] all = mSums[0];
        return new float[] {all[0] / (all[2] + WEIGHT), all[1] / (all[2] + WEIGHT)};
    }

    /** A tap at (x, y) landed (dx, dy) from the middle of the key that was meant. False if too far off. */
    boolean learn(final float x, final float y, final float dx, final float dy) {
        if (!(Math.abs(dx) < FAR_X && Math.abs(dy) < FAR_Y)) return false;
        final float[] all = mSums[0], part = mSums[part(x, y)];
        final float ax = all[0] / (all[2] + WEIGHT), ay = all[1] / (all[2] + WEIGHT);
        add(all, dx, dy);
        add(part, dx - ax, dy - ay);
        return true;
    }

    private static void add(final float[] sums, final float x, final float y) {
        sums[0] = sums[0] * FADE + x;
        sums[1] = sums[1] * FADE + y;
        sums[2] = sums[2] * FADE + 1;
    }

    /** Numbers only: averages and how many taps they come from. */
    String save() {
        final StringBuilder out = new StringBuilder();
        for (final float[] sums : mSums) {
            for (final float v : sums) {
                if (out.length() > 0) out.append(' ');
                out.append(String.format(Locale.ROOT, "%.3f", v));
            }
        }
        return out.toString();
    }

    static TapModel load(final String saved) {
        final TapModel model = new TapModel();
        final String[] numbers = saved == null ? new String[0] : saved.split(" ");
        if (numbers.length != model.mSums.length * 3) return model;
        try {
            for (int i = 0; i < numbers.length; i++) {
                final float v = Float.parseFloat(numbers[i]);
                if (Float.isNaN(v) || Float.isInfinite(v) || (i % 3 == 2 && v < 0)) return new TapModel();
                model.mSums[i / 3][i % 3] = v;
            }
        } catch (NumberFormatException e) {
            return new TapModel();
        }
        return model;
    }
}
