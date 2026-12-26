package dev.flowtype.ime;

import android.content.Context;
import android.content.SharedPreferences;

import com.android.inputmethod.keyboard.Key;
import com.android.inputmethod.keyboard.Keyboard;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tap targets that follow the user's finger (docs/TYPING_EVAL.md, "Real taps"). It learns, from words
 * that were kept or corrected, how far off the middle of the keys taps land ({@link TapModel}), and
 * shifts each tap back by that before the key is looked up. Autocorrect gets the shifted place too.
 *
 * <p>Only letters shift, and only into letters: a tap on the spacebar, Shift or any other key stays
 * there. Swipes are not touched. Each of the Fold's screens, held each way, has its own offsets. Only
 * the averages are kept, on the phone; never what was typed, and nothing from password or private
 * fields. Used on the main thread.
 */
public final class TapTargets {
    /** The switch on the Typing page. On by default. */
    public static final String PREF = "flow_adapt_taps";
    private static final String PREF_OFFSETS = "flow_tap_offsets.";
    /** At most this many letters of a word may have hit a wrong key for it to be learned from. */
    static final int MOST_WRONG = 1;
    private static final int RECENT = 64;

    /** This much of a number's key, at the bottom, counts as the letter below in the middle of a word. */
    static final float SLIP = 0.1f;

    private static TapTargets sInstance;

    public static TapTargets get(final Context context) {
        if (sInstance == null) sInstance = new TapTargets(context.getApplicationContext());
        return sInstance;
    }

    /** Forgets every offset, as when the switch is turned off. */
    public static void forget(final Context context) {
        final SharedPreferences prefs = FlowPrefs.get(context);
        final SharedPreferences.Editor edit = prefs.edit();
        for (final String key : prefs.getAll().keySet()) if (key.startsWith(PREF_OFFSETS)) edit.remove(key);
        edit.apply();
        sInstance = null;
    }

    /** After the first unlock: the offsets saved on the phone can be read now. */
    public static void reload() {
        sInstance = null;
    }

    private final Context mContext;
    private final Map<String, TapModel> mModels = new HashMap<>();
    private String mScreen = "";
    private TapModel mModel = new TapModel();
    private boolean mOn;
    private boolean mAfterLetter;
    private boolean mChanged;

    /** The last taps, as passed on (shifted) and as they were. */
    private final int[][] mRecent = new int[RECENT][4];
    private int mNext;
    private Keyboard mKeyboard;

    private TapTargets(final Context context) {
        mContext = context;
    }

    /** The keyboard shows in a field. [paused]: the practice screen, which needs taps as they are. */
    public void onStart(final Context display, final boolean paused) {
        final SharedPreferences prefs = FlowPrefs.get(mContext);
        mOn = !paused && prefs.getBoolean(PREF, true);
        // Fingers land differently on tilted halves, so those are learned on their own.
        mScreen = SwipeRecorder.screen(display);
        mModel = mModels.computeIfAbsent(mScreen,
                screen -> TapModel.load(prefs.getString(PREF_OFFSETS + screen, null)));
    }

    /** The keyboard closes: keeps what was learned. */
    public void onFinish() {
        if (!mChanged) return;
        mChanged = false;
        FlowPrefs.get(mContext).edit().putString(PREF_OFFSETS + mScreen, mModel.save()).apply();
    }

    public static boolean isLetter(final int code) {
        return code >= 'a' && code <= 'z' || code >= 'A' && code <= 'Z';
    }

    /**
     * How far to move a tap at (x, y) that hits [plain], in pixels, or null to leave it alone. The
     * tap then counts for the letter it hits after the move, if it is one.
     */
    public int[] shift(final Keyboard keyboard, final Key plain, final int x, final int y) {
        if (!mOn || keyboard == null || plain == null || !isLetter(plain.getCode())
                || !keyboard.mId.isAlphabetKeyboard()) {
            return null;
        }
        final float[] o = mModel.at(x / (float) keyboard.mOccupiedWidth, down(keyboard, y));
        return new int[] {-Math.round(o[0] * plain.getWidth()), -Math.round(o[1] * plain.getHeight())};
    }

    /** Any key was typed. */
    public void onKey(final int code) {
        mAfterLetter = isLetter(code);
    }

    /**
     * How far down to look for a tap at [y] that hits [plain], a number, just above the letters while
     * a word is being typed: autocorrect never touches words with numbers in them. Otherwise 0.
     */
    public int slip(final Keyboard keyboard, final Key plain, final int y) {
        if (!mAfterLetter || keyboard == null || plain == null || !keyboard.mId.mNumberRow
                || !Character.isDigit(plain.getCode())) {
            return 0;
        }
        return slip(plain.getHitBox().top, plain.getHitBox().bottom, y);
    }

    static int slip(final int top, final int bottom, final int y) {
        return y >= bottom - SLIP * (bottom - top) && y <= bottom ? bottom - y + 1 : 0;
    }

    /** How far down the keyboard, not counting a number row: what was learned holds with and without it. */
    private static float down(final Keyboard keyboard, final int y) {
        final int row = keyboard.mId.mNumberRow ? NumberRow.partOf(keyboard.mOccupiedHeight) : 0;
        return (y - row) / (float) (keyboard.mOccupiedHeight - row);
    }

    /** The place to pass on for a tap at (x, y) that typed [key], and remembers where it really was. */
    public int[] passOn(final Keyboard keyboard, final Key key, final int x, final int y) {
        final int[] move = shift(keyboard, key, x, y);
        if (move == null) return new int[] {x, y};
        final int[] out = {x + move[0], y + move[1]};
        mKeyboard = keyboard;
        mRecent[mNext] = new int[] {out[0], out[1], x, y};
        mNext = (mNext + 1) % RECENT;
        return out;
    }

    /**
     * A word was put in the field: [typed] by tapping at [xs] and [ys] (as passed on), and [meant] in
     * the end, which is a word the keyboard knows.
     */
    public void learn(final String typed, final String meant, final int[] xs, final int[] ys, final int size) {
        if (!mOn || mKeyboard == null || !canLearn(typed, meant) || size < typed.length()) return;
        for (int i = 0; i < meant.length(); i++) {
            final int code = Character.toLowerCase(meant.charAt(i));
            final int[] tap = recent(xs[i], ys[i]);
            if (tap != null && isLetter(code)) learn(mKeyboard, code, tap[2], tap[3]);
        }
    }

    /** A tap that really was at (x, y) was meant for the letter [code]. Returns whether that helped. */
    boolean learn(final Keyboard keyboard, final int code, final int x, final int y) {
        final Key key = mOn ? nearest(keyboard.getSortedKeys(), code, x, y) : null;
        if (key == null) return false;
        mChanged = true;
        return mModel.learn(x / (float) keyboard.mOccupiedWidth, down(keyboard, y),
                (x - key.getX() - key.getWidth() / 2f) / key.getWidth(),
                (y - key.getY() - key.getHeight() / 2f) / key.getHeight());
    }

    /**
     * How far off the middle of the letters taps land on the screen the keyboard was last on, in
     * percent of a key: [to the right, down], or to the left and up below 0.
     */
    public int[] offsetPercent() {
        final float[] offset = mModel.overall();
        return new int[] {Math.round(100 * offset[0]), Math.round(100 * offset[1])};
    }

    /** Whether each letter of [typed] clearly stands for the one in its place in [meant]. */
    static boolean canLearn(final String typed, final String meant) {
        if (typed.length() != meant.length() || typed.length() < 2) return false;
        int wrong = 0;
        for (int i = 0; i < typed.length(); i++) {
            if (Character.toLowerCase(typed.charAt(i)) != Character.toLowerCase(meant.charAt(i))) wrong++;
        }
        return wrong <= MOST_WRONG;
    }

    private int[] recent(final int x, final int y) {
        for (int i = 1; i <= RECENT; i++) {
            final int[] tap = mRecent[(mNext - i + RECENT) % RECENT];
            // An empty slot is all zeros, which no letter's tap is.
            if (tap[0] == x && tap[1] == y && (tap[2] | tap[3]) != 0) return tap;
        }
        return null;
    }

    /** The key for [code]; the split keyboard has some letters on both halves. */
    private static Key nearest(final List<Key> keys, final int code, final int x, final int y) {
        Key best = null;
        for (final Key key : keys) {
            if (Character.toLowerCase(key.getCode()) == code && (best == null
                    || key.squaredDistanceToEdge(x, y) < best.squaredDistanceToEdge(x, y))) {
                best = key;
            }
        }
        return best;
    }
}
