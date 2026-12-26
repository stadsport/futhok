package dev.flowtype.ime;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;

/**
 * Where the keyboard sits and how big it is, set by the user in the placement editor. Kept
 * separately for each screen width, so the Fold's cover and main screens (and each orientation)
 * remember their own. Values are fractions, so they survive density and size changes.
 */
public final class KeyboardPlacement {
    public static final float MIN_HEIGHT_SCALE = 0.6f;
    public static final float MAX_HEIGHT_SCALE = 1.6f;
    public static final float MIN_WIDTH_FRACTION = 0.4f;

    public static final KeyboardPlacement DEFAULT = new KeyboardPlacement(1f, 1f, 0.5f, 0f);

    /** Keyboard height (keys only) as a multiple of LatinIME's default. */
    public final float heightScale;
    /** Keyboard width as a fraction of the available width. */
    public final float widthFraction;
    /** Horizontal position: 0 at the left edge, 1 at the right, 0.5 centred. */
    public final float horizontalBias;
    /** Gap between the keyboard and the bottom of the screen, as a fraction of the screen height. */
    public final float liftFraction;

    public KeyboardPlacement(float heightScale, float widthFraction, float horizontalBias, float liftFraction) {
        this.heightScale = clamp(heightScale, MIN_HEIGHT_SCALE, MAX_HEIGHT_SCALE);
        this.widthFraction = clamp(widthFraction, MIN_WIDTH_FRACTION, 1f);
        this.horizontalBias = clamp(horizontalBias, 0f, 1f);
        this.liftFraction = clamp(liftFraction, 0f, 0.9f);
    }

    static float clamp(float v, float min, float max) {
        return Float.isNaN(v) ? min : Math.max(min, Math.min(max, v));
    }

    /** Keyboard width in pixels for an available width. */
    public int widthPx(int availableWidth) {
        return Math.round(availableWidth * widthFraction);
    }

    /** Left edge in pixels for an available width. */
    public int leftPx(int availableWidth) {
        return Math.round((availableWidth - widthPx(availableWidth)) * horizontalBias);
    }

    /** Keys' height in pixels for LatinIME's default height. */
    public int heightPx(int defaultKeyboardHeight) {
        return Math.round(defaultKeyboardHeight * heightScale);
    }

    /**
     * Gap below the keyboard in pixels, kept small enough that the whole keyboard (keys and the
     * suggestion strip, totalHeight) stays on screen above the bottom inset.
     */
    public int liftPx(int screenHeight, int bottomInset, int totalHeight) {
        int max = Math.max(0, screenHeight - bottomInset - totalHeight);
        return Math.min(max, Math.round(screenHeight * liftFraction));
    }

    /**
     * The placement that puts the keyboard where a rectangle is, as drawn in the editor.
     * Coordinates are in the input view; the rectangle's height includes the suggestion strip.
     */
    public static KeyboardPlacement fromRect(float left, float top, float right, float bottom,
            int availableWidth, int bottomEdge, int screenHeight, int stripHeight,
            int defaultKeyboardHeight) {
        float width = right - left;
        float widthFraction = width / availableWidth;
        float free = availableWidth - width;
        float bias = free <= 0.5f ? 0.5f : left / free;
        float heightScale = (bottom - top - stripHeight) / defaultKeyboardHeight;
        float lift = (bottomEdge - bottom) / screenHeight;
        return new KeyboardPlacement(heightScale, widthFraction, bias, lift);
    }

    // Storage

    private static final String PREFS = "flowtype_keyboard_placement";

    /** Per screen: the width in dp, plus the orientation. */
    static String screenKey(int screenWidthDp, int orientation) {
        return "w" + screenWidthDp + (orientation == Configuration.ORIENTATION_LANDSCAPE ? "l" : "p");
    }

    private static SharedPreferences prefs(Context context) {
        // Device-protected storage, so the keyboard can read it before the phone is unlocked.
        return context.createDeviceProtectedStorageContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    private static String key(Context context) {
        Configuration c = context.getResources().getConfiguration();
        return screenKey(c.screenWidthDp, c.orientation);
    }

    public static KeyboardPlacement load(Context context) {
        SharedPreferences p = prefs(context);
        String k = key(context);
        return new KeyboardPlacement(p.getFloat(k + ".height", DEFAULT.heightScale),
                p.getFloat(k + ".width", DEFAULT.widthFraction),
                p.getFloat(k + ".bias", DEFAULT.horizontalBias),
                p.getFloat(k + ".lift", DEFAULT.liftFraction));
    }

    public static void save(Context context, KeyboardPlacement placement) {
        String k = key(context);
        prefs(context).edit()
                .putFloat(k + ".height", placement.heightScale)
                .putFloat(k + ".width", placement.widthFraction)
                .putFloat(k + ".bias", placement.horizontalBias)
                .putFloat(k + ".lift", placement.liftFraction)
                .apply();
    }

    /** The tilt of the split keyboard's halves on this screen ({@link SplitTilt}), in degrees. */
    public static int loadTilt(Context context) {
        return clampTilt(prefs(context).getInt(key(context) + ".tilt", 0));
    }

    public static void saveTilt(Context context, int degrees) {
        SharedPreferences.Editor edit = prefs(context).edit();
        String k = key(context) + ".tilt";
        if (clampTilt(degrees) == 0) edit.remove(k);
        else edit.putInt(k, clampTilt(degrees));
        edit.apply();
    }

    static int clampTilt(int degrees) {
        return Math.max(0, Math.min(SplitTilt.MAX_DEGREES, degrees));
    }

    public static void reset(Context context) {
        String k = key(context);
        prefs(context).edit().remove(k + ".height").remove(k + ".width").remove(k + ".bias")
                .remove(k + ".lift").remove(k + ".tilt").apply();
    }

    /** Forgets the size and position on every screen, as the settings' reset button does. */
    public static void resetAll(Context context) {
        prefs(context).edit().clear().apply();
    }

    /** Whether the size or position was changed on any screen. */
    public static boolean anyChanged(Context context) {
        return !prefs(context).getAll().isEmpty();
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof KeyboardPlacement)) return false;
        KeyboardPlacement p = (KeyboardPlacement) o;
        return p.heightScale == heightScale && p.widthFraction == widthFraction
                && p.horizontalBias == horizontalBias && p.liftFraction == liftFraction;
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(heightScale, widthFraction, horizontalBias, liftFraction);
    }
}
