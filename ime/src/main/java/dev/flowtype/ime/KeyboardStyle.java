package dev.flowtype.ime;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Typeface;
import android.preference.PreferenceManager;
import android.util.Log;
import android.util.TypedValue;

import com.android.inputmethod.latin.R;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * The keyboard's style settings (Settings, Appearance): a theme; light, dark, black or following
 * the system; an accent colour for the classic theme; the key font; and the size of the key labels.
 *
 * <p>The mode picks LatinIME's light or dark theme. The predefined themes
 * (res/values/materialflow_flowthemes.xml), the accents and the black surface
 * (materialflow_overlays.xml) are theme overlays over it, which Material Flow's drawables and
 * colours read as {@code ?attr/flowKey}, {@code ?attr/flowAccent} and friends.
 */
public final class KeyboardStyle {
    private static final String TAG = "KeyboardStyle";

    public static final String PREF_MODE = "flow_theme_mode";
    public static final String PREF_THEME = "flow_theme";
    public static final String PREF_ACCENT = "flow_accent";
    public static final String PREF_FONT = "flow_key_font";
    public static final String PREF_LABEL_SIZE = "flow_label_size";

    public static final String MODE_SYSTEM = "system";
    public static final String MODE_LIGHT = "light";
    public static final String MODE_DARK = "dark";
    public static final String MODE_BLACK = "black";
    public static final String DEFAULT_MODE = MODE_DARK;

    /** Neutral greys with the accent colour the user picks; the others bring their own colours. */
    public static final String THEME_CLASSIC = "classic";
    static final String[] THEMES = {THEME_CLASSIC, "golden_age", "winter", "harvest", "spring",
            "ragnarok"};

    public static final String DEFAULT_ACCENT = "red";
    static final String[] ACCENTS = {"red", "blue", "green", "purple", "orange", "teal"};

    /** The theme's own font (LatinIME's default). */
    public static final String FONT_DEFAULT = "default";
    static final String[] FONTS = {FONT_DEFAULT, "roboto", "roboto_condensed", "serif", "mono",
            "space_grotesk", "space_mono", "inter", "atkinson", "nunito"};

    public static final int DEFAULT_LABEL_PERCENT = 100;
    public static final int MIN_LABEL_PERCENT = 70;
    public static final int MAX_LABEL_PERCENT = 150;

    /** LatinIME's theme ids (KeyboardTheme.THEME_ID_LXX_LIGHT and _DARK). */
    public static final int THEME_ID_LIGHT = 3;
    public static final int THEME_ID_DARK = 4;

    private static final Map<String, Typeface> sTypefaces = new HashMap<>();

    private KeyboardStyle() {}

    // ---- Theme mode ----

    static String mode(String stored) {
        if (MODE_SYSTEM.equals(stored) || MODE_LIGHT.equals(stored) || MODE_DARK.equals(stored)
                || MODE_BLACK.equals(stored)) {
            return stored;
        }
        return DEFAULT_MODE;
    }

    /** Whether the keyboard is light, for a mode and whether the system is in dark mode. */
    static boolean isLight(String mode, boolean systemNight) {
        switch (mode(mode)) {
            case MODE_LIGHT: return true;
            case MODE_SYSTEM: return !systemNight;
            default: return false;
        }
    }

    static boolean systemNight(Context context) {
        return (context.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    private static SharedPreferences prefs(Context context) {
        return FlowPrefs.get(context); // defaults before the first unlock
    }

    /** LatinIME's theme id for the user's mode: light or dark (black is dark underneath). */
    public static int themeId(Context context) {
        String mode = prefs(context).getString(PREF_MODE, DEFAULT_MODE);
        return isLight(mode, systemNight(context)) ? THEME_ID_LIGHT : THEME_ID_DARK;
    }

    // ---- Theme, accent and black surface ----

    public static String theme(String stored) {
        for (String t : THEMES) {
            if (t.equals(stored)) return t;
        }
        return THEME_CLASSIC;
    }

    /** A predefined theme's overlay in its light or dark variant; 0 for the classic theme. */
    static int themeOverlay(String theme, boolean light) {
        switch (theme(theme)) {
            case "golden_age": return light ? R.style.FlowTheme_GoldenAge_Light : R.style.FlowTheme_GoldenAge_Dark;
            case "winter": return light ? R.style.FlowTheme_Winter_Light : R.style.FlowTheme_Winter_Dark;
            case "harvest": return light ? R.style.FlowTheme_Harvest_Light : R.style.FlowTheme_Harvest_Dark;
            case "spring": return light ? R.style.FlowTheme_Spring_Light : R.style.FlowTheme_Spring_Dark;
            case "ragnarok": return light ? R.style.FlowTheme_Ragnarok_Light : R.style.FlowTheme_Ragnarok_Dark;
            default: return 0;
        }
    }

    static String accent(String stored) {
        for (String a : ACCENTS) {
            if (a.equals(stored)) return a;
        }
        return DEFAULT_ACCENT;
    }

    /** The accent overlay for an accent on the light or dark theme. */
    static int accentOverlay(String accent, boolean light) {
        switch (accent(accent)) {
            case "blue": return light ? R.style.FlowAccent_Blue_Light : R.style.FlowAccent_Blue_Dark;
            case "green": return light ? R.style.FlowAccent_Green_Light : R.style.FlowAccent_Green_Dark;
            case "purple": return light ? R.style.FlowAccent_Purple_Light : R.style.FlowAccent_Purple_Dark;
            case "orange": return light ? R.style.FlowAccent_Orange_Light : R.style.FlowAccent_Orange_Dark;
            case "teal": return light ? R.style.FlowAccent_Teal_Light : R.style.FlowAccent_Teal_Dark;
            default: return light ? R.style.FlowAccent_Red_Light : R.style.FlowAccent_Red_Dark;
        }
    }

    /**
     * A string that changes whenever the theme the keyboard needs changes, so the keyboard
     * rebuilds its themed views: the mode as resolved (light, dark or black), the theme
     * and the accent.
     */
    public static String themeSignature(Context context) {
        SharedPreferences p = prefs(context);
        return surface(p.getString(PREF_MODE, DEFAULT_MODE), systemNight(context)) + "/"
                + theme(p.getString(PREF_THEME, THEME_CLASSIC)) + "/"
                + accent(p.getString(PREF_ACCENT, DEFAULT_ACCENT));
    }

    /**
     * The surface a stored mode resolves to, given whether the system is in dark mode:
     * {@link #MODE_LIGHT}, {@link #MODE_DARK} or {@link #MODE_BLACK}. The settings screen uses it
     * too, so it always matches the keyboard.
     */
    public static String surface(String storedMode, boolean systemNight) {
        String mode = mode(storedMode);
        if (isLight(mode, systemNight)) return MODE_LIGHT;
        return MODE_BLACK.equals(mode) ? MODE_BLACK : MODE_DARK;
    }

    /** Applies the user's theme or accent and, for black, the black surface over a keyboard theme. */
    public static void applyOverlays(Context themeContext, int themeId) {
        SharedPreferences p = prefs(themeContext);
        boolean light = themeId == THEME_ID_LIGHT;
        applyOverlays(themeContext.getTheme(), p.getString(PREF_THEME, THEME_CLASSIC),
                p.getString(PREF_ACCENT, DEFAULT_ACCENT), light,
                !light && MODE_BLACK.equals(mode(p.getString(PREF_MODE, DEFAULT_MODE))));
    }

    private static void applyOverlays(Resources.Theme over, String theme, String accent,
            boolean light, boolean black) {
        int overlay = themeOverlay(theme, light);
        over.applyStyle(overlay != 0 ? overlay : accentOverlay(accent, light), true);
        if (black) over.applyStyle(R.style.FlowSurface_Black, true);
    }

    /**
     * The keyboard's theme as it would be with these settings, for the settings screens to read
     * their colours and previews from. {@code surface} is from {@link #surface}.
     */
    public static Resources.Theme keyboardTheme(Context context, String theme, String accent,
            String surface) {
        boolean light = MODE_LIGHT.equals(surface);
        Resources.Theme t = context.getResources().newTheme();
        t.applyStyle(light ? R.style.KeyboardTheme_LXX_Light : R.style.KeyboardTheme_LXX_Dark, true);
        applyOverlays(t, theme, accent, light, MODE_BLACK.equals(surface));
        return t;
    }

    /** One of a keyboard theme's colours (res/values/flowtype_attrs.xml); [fallback] elsewhere. */
    public static int color(Resources.Theme theme, int attr, int fallback) {
        TypedValue v = new TypedValue();
        if (theme.resolveAttribute(attr, v, true)
                && v.type >= TypedValue.TYPE_FIRST_COLOR_INT
                && v.type <= TypedValue.TYPE_LAST_COLOR_INT) {
            return v.data;
        }
        return fallback;
    }

    /** What panels are drawn on in a themed context. */
    public static int backdrop(Context themed) {
        return color(themed.getTheme(), R.attr.flowBackground, 0xFF1A1A1B);
    }

    /** The backdrop a little lighter, for what lies on it. */
    public static int raisedBackdrop(Context themed) {
        int base = backdrop(themed);
        return blend(0xFFFFFFFF, base, isLightColor(base) ? 0.45f : 0.07f);
    }

    static boolean isLightColor(int color) {
        return ((color >> 16) & 0xFF) * 3 + ((color >> 8) & 0xFF) * 6 + (color & 0xFF) > 1280;
    }

    /** Labels of the function keys: shift, delete, ?123. */
    public static int functionKeyTextColor(Context themed) {
        return color(themed.getTheme(), R.attr.flowKeyTextFn, 0xFFD9D9D9);
    }

    /** A panel's outline. */
    public static int panelBorder(Context themed) {
        return color(themed.getTheme(), R.attr.flowPanelBorder, 0xFF6C6C6C);
    }

    /** The accent colour of a themed context, or Material Flow's red. */
    public static int accentColor(Context themed) {
        return color(themed.getTheme(), R.attr.flowAccent, 0xFFE53935);
    }

    static final int WARNING_ON_DARK = 0xFFFF5449;
    static final int WARNING_ON_LIGHT = 0xFFC62828;

    /** Red on the board in every theme, whatever its accent: the next press closes. */
    public static int warningColor(Context themed) {
        return isLightColor(backdrop(themed)) ? WARNING_ON_LIGHT : WARNING_ON_DARK;
    }

    /** Text and icons on the accent. */
    public static int onAccentColor(Context themed) {
        return color(themed.getTheme(), R.attr.flowOnAccent, 0xFFFFFFFF);
    }

    /** The accent on the keys, which can be darker than the board, and on the layout editor. */
    public static int keyAccentColor(Context themed) {
        return color(themed.getTheme(), R.attr.flowKeyAccent, accentColor(themed));
    }

    /** Text and marks on the keys' accent. */
    public static int onKeyAccentColor(Context themed) {
        return color(themed.getTheme(), R.attr.flowOnKeyAccent, 0xFFFFFFFF);
    }

    /** Whether icons take the text's colour instead of LatinIME's grey. */
    public static boolean tintsIcons(Context themed) {
        TypedValue v = new TypedValue();
        return themed.getTheme().resolveAttribute(R.attr.flowTintIcons, v, true) && v.data != 0;
    }

    /** {@code color} over {@code base}, both opaque, at a strength from 0 to 1. */
    static int blend(int color, int base, float strength) {
        int out = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            int b = (base >> shift) & 0xFF;
            out = out << 8 | Math.round(b + (((color >> shift) & 0xFF) - b) * strength);
        }
        return out;
    }

    // ---- Label size ----

    /** A key's width over its height at which labels are as big as the theme makes them for its height. */
    static final float FULL_LABEL_SHAPE = 0.75f;

    /**
     * How much smaller labels are on keys narrower than that. The theme sizes them by a key's height
     * alone, so tall, narrow keys, as on the Fold's outer screen, got bigger labels than the wider
     * ones inside. This makes them follow the key's area instead. Never bigger than the theme's.
     */
    public static float labelShapeScale(int keyWidth, int keyHeight) {
        if (keyWidth <= 0 || keyHeight <= 0) return 1f;
        return Math.min(1f, (float) Math.sqrt(keyWidth / (FULL_LABEL_SHAPE * keyHeight)));
    }

    /** The key label size the user picked, in percent. */
    public static int labelPercent(Context context) {
        return labelPercent(prefs(context).getString(PREF_LABEL_SIZE,
                Integer.toString(DEFAULT_LABEL_PERCENT)));
    }

    static int labelPercent(String stored) {
        try {
            int p = Integer.parseInt(stored);
            return Math.max(MIN_LABEL_PERCENT, Math.min(MAX_LABEL_PERCENT, p));
        } catch (NumberFormatException | NullPointerException e) {
            return DEFAULT_LABEL_PERCENT;
        }
    }

    /** The key labels' size as a multiple of the theme's. */
    public static float labelScale(Context context) {
        return labelPercent(prefs(context).getString(PREF_LABEL_SIZE,
                Integer.toString(DEFAULT_LABEL_PERCENT))) / 100f;
    }

    // ---- Font ----

    static String font(String stored) {
        for (String f : FONTS) {
            if (f.equals(stored)) return f;
        }
        return FONT_DEFAULT;
    }

    /** The bundled font file for a font, in assets, or null for a font the phone has. */
    static String fontAsset(String font) {
        switch (font) {
            case "space_grotesk": return "fonts/SpaceGrotesk-wght.ttf";
            case "space_mono": return "fonts/SpaceMono-Regular.ttf";
            case "inter": return "fonts/Inter-opsz-wght.ttf";
            case "atkinson": return "fonts/AtkinsonHyperlegible-Regular.ttf";
            case "nunito": return "fonts/Nunito-wght.ttf";
            default: return null;
        }
    }

    /** Whether a bundled font has a weight axis, to set to regular (400). */
    static boolean isVariable(String asset) {
        return asset.contains("wght");
    }

    /** The user's key font, or null for the theme's own. */
    public static Typeface typeface(Context context) {
        return typefaceFor(context, prefs(context).getString(PREF_FONT, FONT_DEFAULT));
    }

    /** A font's typeface, or null for the theme's own; the settings show each font in itself. */
    public static Typeface typefaceFor(Context context, String stored) {
        String font = font(stored);
        if (FONT_DEFAULT.equals(font)) return null;
        synchronized (sTypefaces) {
            Typeface t = sTypefaces.get(font);
            if (t == null) {
                t = load(context, font);
                sTypefaces.put(font, t);
            }
            return t;
        }
    }

    private static Typeface load(Context context, String font) {
        switch (font) {
            case "roboto": {
                // The phone's Roboto itself: "sans-serif" may be a font the user picked.
                File roboto = new File("/system/fonts/Roboto-Regular.ttf");
                if (roboto.canRead()) {
                    Typeface t = new Typeface.Builder(roboto)
                            .setFontVariationSettings("'wght' 400").build();
                    if (t != null) return t;
                }
                return Typeface.create("sans-serif", Typeface.NORMAL);
            }
            case "roboto_condensed": return Typeface.create("sans-serif-condensed", Typeface.NORMAL);
            case "serif": return Typeface.SERIF;
            case "mono": return Typeface.MONOSPACE;
            default: {
                String asset = fontAsset(font);
                if (asset == null) return Typeface.DEFAULT;
                Typeface.Builder b = new Typeface.Builder(context.getAssets(), asset);
                if (isVariable(asset)) b.setFontVariationSettings("'wght' 400");
                Typeface t = b.build();
                if (t == null) {
                    Log.w(TAG, "Could not load " + asset);
                    return Typeface.DEFAULT;
                }
                return t;
            }
        }
    }
}
