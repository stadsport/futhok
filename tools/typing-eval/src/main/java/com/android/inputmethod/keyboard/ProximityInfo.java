package com.android.inputmethod.keyboard;

import com.android.inputmethod.latin.common.Constants;
import dev.flowtype.typingeval.Layout;
import java.util.Arrays;

/**
 * Builds LatinIME's native keyboard geometry for a {@link Layout}. Mirrors upstream
 * ProximityInfo.createNativeProximityInfo and computeNearestNeighbors: a 32x16 grid (upstream's
 * config_keyboard_grid_width/height) whose cells list the keys within 1.2 key widths. No touch
 * position correction, as when a keyboard has no correction data. Replaces dicttool's stub of the
 * same class; the native methods are registered under this class name.
 */
public final class ProximityInfo {
    public static final int MAX_PROXIMITY_CHARS_SIZE = 16;
    private static final float SEARCH_DISTANCE = 1.2f;
    public static final int GRID_WIDTH = 32;
    public static final int GRID_HEIGHT = 16;

    private ProximityInfo() {}

    public static long create(Layout layout) {
        // The number row's keys are not for the engine, as on the phone.
        java.util.List<Layout.Key> seen = new java.util.ArrayList<>();
        for (Layout.Key key : layout.keys) if (key.code < '0' || key.code > '9') seen.add(key);
        int cellWidth = (layout.width + GRID_WIDTH - 1) / GRID_WIDTH;
        int cellHeight = (layout.height + GRID_HEIGHT - 1) / GRID_HEIGHT;
        int threshold = (int) (layout.keyWidth * SEARCH_DISTANCE);
        long thresholdSquared = (long) threshold * threshold;
        int[] proximity = new int[GRID_WIDTH * GRID_HEIGHT * MAX_PROXIMITY_CHARS_SIZE];
        Arrays.fill(proximity, Constants.NOT_A_CODE);
        for (int gy = 0; gy < GRID_HEIGHT; gy++) {
            for (int gx = 0; gx < GRID_WIDTH; gx++) {
                int cx = gx * cellWidth + cellWidth / 2;
                int cy = gy * cellHeight + cellHeight / 2;
                int index = (gy * GRID_WIDTH + gx) * MAX_PROXIMITY_CHARS_SIZE;
                int count = 0;
                for (Layout.Key key : seen) {
                    if (count < MAX_PROXIMITY_CHARS_SIZE && key.squaredDistanceTo(cx, cy) < thresholdSquared) {
                        proximity[index + count++] = key.code;
                    }
                }
            }
        }
        int n = seen.size();
        int[] xs = new int[n], ys = new int[n], ws = new int[n], hs = new int[n], codes = new int[n];
        for (int i = 0; i < n; i++) {
            Layout.Key key = seen.get(i);
            xs[i] = key.x;
            ys[i] = key.y;
            ws[i] = key.width;
            hs[i] = key.height;
            codes[i] = key.code;
        }
        return setProximityInfoNative(layout.width, layout.height, GRID_WIDTH, GRID_HEIGHT,
                layout.keyWidth, layout.keyHeight, proximity, n, xs, ys, ws, hs, codes,
                null, null, null);
    }

    public static void release(long handle) {
        releaseProximityInfoNative(handle);
    }

    private static native long setProximityInfoNative(int displayWidth, int displayHeight,
            int gridWidth, int gridHeight, int mostCommonKeyWidth, int mostCommonKeyHeight,
            int[] proximityCharsArray, int keyCount, int[] keyXCoordinates, int[] keyYCoordinates,
            int[] keyWidths, int[] keyHeights, int[] keyCharCodes, float[] sweetSpotCenterXs,
            float[] sweetSpotCenterYs, float[] sweetSpotRadii);

    private static native void releaseProximityInfoNative(long nativeProximityInfo);
}
