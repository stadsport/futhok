package dev.flowtype.ime;

import android.content.Context;
import android.view.inputmethod.EditorInfo;

import com.android.inputmethod.keyboard.Key;
import com.android.inputmethod.keyboard.Keyboard;
import com.android.inputmethod.latin.BuildConfig;
import com.android.inputmethod.latin.common.Constants;

import java.io.File;
import java.io.IOException;

/**
 * Saves where taps land on FlowType's own typing practice screen (debug builds only), to find out
 * how much tap targets that follow the user's finger would help (docs/TYPING_EVAL.md, "Real taps").
 * As with {@link SwipeRecorder}, only in a field of FlowType's own app that names a practice
 * sentence: never anything typed anywhere else.
 *
 * <p>The practice screen puts {@code dev.flowtype.tapPractice:INDEX:ROUND} in the field's
 * privateImeOptions; INDEX is a line of the practice sentences. One line of JSON per sentence, saved
 * when Enter is pressed.
 */
public final class TapRecorder {
    public static final String OPTION = "dev.flowtype.tapPractice";
    public static final String FILE = "tap-practice.jsonl";
    static final int VERSION = 1;
    /** More than any practice sentence needs. */
    private static final int MOST_TAPS = 400;

    private final String mPrompt;
    private final StringBuilder mTaps = new StringBuilder();
    private int mCount;

    private TapRecorder(final String prompt) {
        mPrompt = prompt;
    }

    /** "INDEX:ROUND" of a practice field, or null for any other field. */
    static String practicePrompt(final String privateImeOptions, final String fieldPackage,
            final String ownPackage, final boolean debugBuild) {
        if (!debugBuild || privateImeOptions == null || !ownPackage.equals(fieldPackage)) return null;
        for (final String option : privateImeOptions.split(",")) {
            final String trimmed = option.trim();
            if (!trimmed.startsWith(OPTION + ":")) continue;
            final String prompt = trimmed.substring(OPTION.length() + 1);
            return prompt.matches("\\d{1,4}:\\d{1,3}") ? prompt : null;
        }
        return null;
    }

    /** A recorder for this field if it is a practice field, else null. Keeps [current] if it still fits. */
    public static TapRecorder forField(final Context context, final EditorInfo info,
            final TapRecorder current) {
        final String prompt = info == null ? null : practicePrompt(info.privateImeOptions,
                info.packageName, context.getPackageName(), BuildConfig.DEBUG);
        if (prompt == null) return null;
        return current != null && current.mPrompt.equals(prompt) ? current : new TapRecorder(prompt);
    }

    /** A key was tapped at (x, y), in the keyboard's coordinates. Enter ends and saves the sentence. */
    public void onTap(final Context context, final Keyboard keyboard, final int code, final int x,
            final int y, final long timeMs) {
        if (keyboard == null) return;
        if (code == Constants.CODE_ENTER || code == Constants.CODE_ACTION_NEXT) {
            if (mCount > 0) save(context, keyboard);
            mTaps.setLength(0);
            mCount = 0;
            return;
        }
        if (mCount >= MOST_TAPS) return;
        if (mCount++ > 0) mTaps.append(',');
        mTaps.append('[').append(code).append(',').append(x).append(',').append(y).append(',')
                .append(timeMs).append(']');
    }

    private void save(final Context context, final Keyboard keyboard) {
        final StringBuilder keys = new StringBuilder();
        for (final Key key : keyboard.getSortedKeys()) {
            if (keys.length() > 0) keys.append(',');
            keys.append('[').append(key.getCode()).append(',').append(key.getX()).append(',')
                    .append(key.getY()).append(',').append(key.getWidth()).append(',')
                    .append(key.getHeight()).append(']');
        }
        try {
            SwipeRecorder.append(new File(context.getFilesDir(), FILE), toJson(mPrompt,
                    SwipeRecorder.screen(context), keyboard.mOccupiedWidth, keyboard.mOccupiedHeight,
                    keys.toString(), mTaps.toString()));
        } catch (IOException e) {
            // A lost practice sentence is not worth disturbing typing for.
        }
    }

    static String toJson(final String prompt, final String screen, final int width, final int height,
            final String keys, final String taps) {
        final String[] part = prompt.split(":");
        return "{\"v\":" + VERSION + ",\"index\":" + Integer.parseInt(part[0]) + ",\"round\":"
                + Integer.parseInt(part[1]) + ",\"screen\":\"" + screen + "\",\"width\":" + width
                + ",\"height\":" + height + ",\"keys\":[" + keys + "],\"taps\":[" + taps + "]}";
    }
}
