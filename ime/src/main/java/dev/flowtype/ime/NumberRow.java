package dev.flowtype.ime;

import android.content.Context;
import android.text.InputType;
import android.view.inputmethod.EditorInfo;

import com.android.inputmethod.latin.utils.InputTypeUtils;
import com.android.inputmethod.latin.utils.ResourceUtils;

/**
 * The optional row of 1 to 0 above the letters. Each of the Fold's screens has its own switch, off by
 * default. The row makes the keyboard taller: the other keys keep their size, and pages without the row
 * (symbols, emoji) are as tall as the letters, so the keyboard doesn't jump between them.
 */
public final class NumberRow {
    /** The row's height as a share of the keyboard without it: 80% of one of its four rows. */
    static final float SHARE = 0.2f;
    /** From this smallest width, in dp, a screen is the large one. */
    private static final int MAIN_DP = 600;

    private NumberRow() {}

    /** The switch for a screen, by its smallest width in dp. */
    public static String prefKey(final int smallestWidthDp) {
        return isMainScreen(smallestWidthDp) ? "flow_number_row_main" : "flow_number_row_cover";
    }

    static boolean isMainScreen(final int smallestWidthDp) {
        return smallestWidthDp >= MAIN_DP;
    }

    /** Whether the row shows on the screen the keyboard is on. */
    public static boolean isOn(final Context context) {
        return FlowPrefs.get(context).getBoolean(
                prefKey(context.getResources().getConfiguration().smallestScreenWidthDp), false);
    }

    /** Whether the row shows in [field]: in password fields always, as passwords often need digits. */
    public static boolean isOn(final Context context, final EditorInfo field) {
        return isPassword(field == null ? 0 : field.inputType) || isOn(context);
    }

    /** A password typed with letters; PIN fields have the number pad. */
    static boolean isPassword(final int inputType) {
        return (inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT
                && (InputTypeUtils.isPasswordInputType(inputType)
                        || InputTypeUtils.isVisiblePasswordInputType(inputType));
    }

    /** The standard height of the keys on this screen, with the row if it is on. */
    public static int defaultKeyboardHeight(final Context context) {
        return defaultKeyboardHeight(context, isOn(context));
    }

    public static int defaultKeyboardHeight(final Context context, final boolean row) {
        final int plain = ResourceUtils.getDefaultKeyboardHeight(context.getResources());
        return row ? withRow(plain) : plain;
    }

    static int withRow(final int plainHeight) {
        return Math.round(plainHeight * (1 + SHARE));
    }

    /** The part of a keyboard's height, row included, that is the row's. */
    public static int partOf(final int height) {
        return height - Math.round(height / (1 + SHARE));
    }
}
