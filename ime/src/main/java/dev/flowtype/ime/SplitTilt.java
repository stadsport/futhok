package dev.flowtype.ime;

import android.content.Context;
import com.android.inputmethod.accessibility.AccessibilityUtils;
import com.android.inputmethod.keyboard.Key;
import com.android.inputmethod.keyboard.Keyboard;
import com.android.inputmethod.latin.R;
import com.android.inputmethod.latin.settings.Settings;

/**
 * The tilted split keyboard: each half of a split keyboard turned a little about its outer top
 * corner, the left one clockwise and the right one mirrored, so the rows fall towards the middle as
 * on an ergonomic keyboard. The keys keep their size; the keyboard gets taller instead.
 *
 * <p>The keyboard itself stays straight. Only drawing goes through {@link #toScreen}, and touches
 * come back through {@link #toKeysAcross} before anything reads them, so the key finder, what was learned
 * from taps and the typing engine see the straight layout.
 *
 * <p>The geometry is in {@link TiltMath}, which tools/typing-eval shares.
 */
public final class SplitTilt extends TiltMath {
    private SplitTilt(final float degrees, final float width, final float height, final float half,
            final float reach) {
        super(degrees, width, height, half, reach);
    }

    /**
     * The angle set for this screen: 0 with the split keyboard off, and while a screen reader
     * explores by touch, which gets the straight layout.
     */
    public static int chosen(final Context context) {
        return !FlowPrefs.get(context).getBoolean(Settings.PREF_ENABLE_SPLIT_KEYBOARD,
                        context.getResources().getBoolean(R.bool.flow_default_split_keyboard))
                || AccessibilityUtils.getInstance().isTouchExplorationEnabled()
                ? 0 : KeyboardPlacement.loadTilt(context);
    }

    /** The tilt for [keyboard], or null for none: a zero angle, or keys across the middle. */
    public static SplitTilt of(final Keyboard keyboard, final int degrees) {
        return of(keyboard, degrees, null);
    }

    /**
     * The tilt for [keyboard], a page of the keyboard whose letters page is [letters] (or null): as
     * high and as steep as the letters', so no key moves when the page changes.
     */
    public static SplitTilt of(final Keyboard keyboard, final int degrees, final Keyboard letters) {
        if (degrees <= 0) return null;
        final float half = halfWidth(keyboard);
        return half <= 0 ? null : new SplitTilt(degrees, keyboard.mOccupiedWidth,
                keyboard.mOccupiedHeight, half, reach(keyboard, letters));
    }

    /**
     * How far the widest half reaches on [keyboard] or on its [letters] page, whichever is further;
     * 0 if [keyboard] isn't in two halves.
     */
    public static float reach(final Keyboard keyboard, final Keyboard letters) {
        final float half = halfWidth(keyboard);
        return half <= 0 ? 0 : reachOf(half, keyboard.mOccupiedWidth,
                letters == null ? 0 : halfWidth(letters), letters == null ? 0 : letters.mOccupiedWidth);
    }

    /** [half] of a page [width] wide, or the letters' half at that width if that is further. */
    static float reachOf(final float half, final float width, final float lettersHalf,
            final float lettersWidth) {
        return lettersHalf <= 0 || lettersWidth <= 0 ? half
                : Math.max(half, lettersHalf * width / lettersWidth);
    }

    /** How far the wider half reaches from its outer edge; 0 if the keyboard isn't in two halves. */
    public static float halfWidth(final Keyboard keyboard) {
        final float width = keyboard.mOccupiedWidth, middle = width / 2;
        float left = 0, right = 0;
        for (final Key key : keyboard.getSortedKeys()) {
            if (key.isSpacer()) continue;
            final int start = key.getX(), end = start + key.getWidth();
            if (end <= middle) left = Math.max(left, end);
            else if (start >= middle) right = Math.max(right, width - start);
            else return 0;
        }
        final float half = Math.max(left, right);
        // Halves that nearly touch are an ordinary keyboard whose rows happen to meet there.
        return left == 0 || right == 0 || left + right > width * (1 - KeyWidths.SPLIT_GAP_FRACTION / 2)
                ? 0 : half;
    }

    /** The height of a panel in the keyboard's place, whose keys would be [height] tall. */
    public static int panelHeight(final Context context, final int width, final int height,
            final Keyboard letters) {
        return tiltedHeight(chosen(context), width, height, reachOf(HALF_WIDTH * width, width,
                letters == null ? 0 : halfWidth(letters), letters == null ? 0 : letters.mOccupiedWidth));
    }

    /** How far the middle of a key's top edge moved, in pixels: for what opens above it. */
    public int[] shiftOf(final Key key) {
        final float x = key.getX() + key.getWidth() / 2f, y = key.getY();
        final float[] at = toScreen(isLeft(x), x, y);
        return new int[] {Math.round(at[0] - x), Math.round(at[1] - y)};
    }
}
