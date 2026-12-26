package dev.flowtype.ime;

import android.content.Context;

import com.android.inputmethod.keyboard.KeyboardId;

/**
 * The number and phone pads on the Fold's main screen (docs/phases/phase-5.md, task 1b): as wide as
 * half of the split keyboard, on the side the user chose, so one thumb reaches all of it. A key at the
 * other edge, under the other thumb, brings the pad over there. The cover screen's pads fill its width.
 */
public final class NumberPad {
    /** The pad's side; the right unless the user moved it. */
    private static final String PREF_LEFT = "flow_number_pad_left";
    /** The pad's share of the keyboard's width: that of a half of the split keyboard. */
    static final float WIDTH = 0.4f;
    /** The width of the key that moves it: a column of the pad. */
    static final float SIDE_KEY_WIDTH = 0.1f;

    private NumberPad() {}

    /** Whether the keyboard [id] is a pad on one side of this screen. */
    public static boolean isFor(final Context context, final KeyboardId id) {
        return isPad(id.mElementId) && NumberRow.isMainScreen(
                context.getResources().getConfiguration().smallestScreenWidthDp);
    }

    static boolean isPad(final int element) {
        return element == KeyboardId.ELEMENT_NUMBER || element == KeyboardId.ELEMENT_PHONE
                || element == KeyboardId.ELEMENT_PHONE_SYMBOLS;
    }

    public static boolean isOnLeft(final Context context) {
        return FlowPrefs.get(context).getBoolean(PREF_LEFT, false);
    }

    public static void changeSide(final Context context) {
        FlowPrefs.get(context).edit().putBoolean(PREF_LEFT, !isOnLeft(context)).apply();
    }

    /** The empty space on the pad's inner side, [width] being the keyboard's between its paddings. */
    public static int emptyWidth(final int width) {
        return width - Math.round(width * WIDTH);
    }

    public static int sideKeyWidth(final int width) {
        return Math.round(width * SIDE_KEY_WIDTH);
    }
}
