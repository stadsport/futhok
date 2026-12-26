package dev.flowtype.ime;

import android.content.Context;
import android.content.res.Configuration;
import android.view.inputmethod.EditorInfo;
import com.android.inputmethod.keyboard.Key;
import com.android.inputmethod.keyboard.Keyboard;
import com.android.inputmethod.latin.BuildConfig;
import com.android.inputmethod.latin.common.InputPointers;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;

/**
 * Saves swipes made on FlowType's own swipe practice screen (debug builds only, Phase 1 task
 * 10d), for tuning the swipe decoder on real swipes. It saves a swipe only in a field of
 * FlowType's own app that names the prompted word, and then only the finger's path, the
 * keyboard's keys and the prompted word: never anything typed anywhere else.
 *
 * <p>The practice screen puts {@code dev.flowtype.swipePractice:INDEX:WORD} in the field's
 * privateImeOptions. Records go to {@link #FILE} in the app's private files, one JSON object per
 * line, and are read over USB with {@code adb shell run-as}.
 */
public final class SwipeRecorder {
    public static final String OPTION = "dev.flowtype.swipePractice";
    public static final String FILE = "swipe-practice.jsonl";
    public static final int VERSION = 1;

    private SwipeRecorder() {}

    /**
     * The prompt of a practice field: {index, word, round}, or null for any other field. The
     * option is "index:word", or "index:word:round" from the second pass through the list on.
     */
    static String[] practicePrompt(String privateImeOptions, String fieldPackage, String ownPackage,
                                   boolean debugBuild) {
        if (!debugBuild || privateImeOptions == null) return null;
        if (!ownPackage.equals(fieldPackage)) return null;
        for (String option : privateImeOptions.split(",")) {
            String trimmed = option.trim();
            if (!trimmed.startsWith(OPTION + ":")) continue;
            String[] parts = trimmed.substring(OPTION.length() + 1).split(":", -1);
            if (parts.length < 2 || parts.length > 3 || !parts[0].matches("\\d{1,6}")
                    || !parts[1].matches("[a-z']{1,48}")
                    || (parts.length == 3 && !parts[2].matches("\\d{1,3}"))) {
                return null;
            }
            return new String[] {parts[0], parts[1], parts.length == 3 ? parts[2] : "0"};
        }
        return null;
    }

    public static String[] practicePrompt(Context context, EditorInfo info) {
        if (info == null) return null;
        return practicePrompt(info.privateImeOptions, info.packageName, context.getPackageName(),
                BuildConfig.DEBUG);
    }

    /** One swipe as a line of JSON. The word is a-z and apostrophes only, so needs no escaping. */
    static String toJson(String[] prompt, int[] xs, int[] ys, int[] times, int size, KeyRect[] keys,
                         int width, int height, int keyWidth, int keyHeight, String screen) {
        StringBuilder o = new StringBuilder();
        o.append("{\"v\":").append(VERSION)
                .append(",\"index\":").append(Integer.parseInt(prompt[0]))
                .append(",\"word\":\"").append(prompt[1]).append('"');
        int round = prompt.length > 2 ? Integer.parseInt(prompt[2]) : 0;
        if (round > 0) o.append(",\"round\":").append(round);
        o
                .append(",\"screen\":\"").append(screen).append('"')
                .append(",\"width\":").append(width)
                .append(",\"height\":").append(height)
                .append(",\"keyWidth\":").append(keyWidth)
                .append(",\"keyHeight\":").append(keyHeight)
                .append(",\"keys\":[");
        for (int i = 0; i < keys.length; i++) {
            KeyRect k = keys[i];
            if (i > 0) o.append(',');
            o.append('[').append(k.code).append(',').append(k.x).append(',').append(k.y).append(',')
                    .append(k.width).append(',').append(k.height).append(']');
        }
        o.append("],\"points\":[");
        for (int i = 0; i < size; i++) {
            if (i > 0) o.append(',');
            o.append('[').append(xs[i]).append(',').append(ys[i]).append(',').append(times[i]).append(']');
        }
        return o.append("]}").toString();
    }

    /** A key's code and rectangle in keyboard coordinates. */
    static final class KeyRect {
        final int code, x, y, width, height;

        KeyRect(int code, int x, int y, int width, int height) {
            this.code = code;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }
    }

    /** Saves the swipe the keyboard just finished in the practice field with this prompt. */
    public static void record(Context context, String[] prompt, Keyboard keyboard, InputPointers pointers) {
        if (prompt == null || keyboard == null || pointers.getPointerSize() == 0) return;
        try {
            KeyRect[] keys = new KeyRect[keyboard.getSortedKeys().size()];
            int i = 0;
            for (Key key : keyboard.getSortedKeys()) {
                keys[i++] = new KeyRect(key.getCode(), key.getX(), key.getY(), key.getWidth(), key.getHeight());
            }
            String screen = screen(context);
            String line = toJson(prompt, pointers.getXCoordinates(), pointers.getYCoordinates(),
                    pointers.getTimes(), pointers.getPointerSize(), keys, keyboard.mOccupiedWidth,
                    keyboard.mOccupiedHeight, keyboard.mMostCommonKeyWidth, keyboard.mMostCommonKeyHeight, screen);
            append(new File(context.getFilesDir(), FILE), line);
        } catch (IOException e) {
            // A lost practice swipe is not worth disturbing typing for.
        }
    }

    /** Which of the Fold's screens the keyboard is on, and how it is held. */
    static String screen(Context context) {
        Configuration config = context.getResources().getConfiguration();
        return (config.smallestScreenWidthDp >= 600 ? "main" : "cover")
                + (config.orientation == Configuration.ORIENTATION_LANDSCAPE ? "-land" : "")
                + (SplitTilt.chosen(context) > 0 ? "-tilted" : "");
    }

    static void append(File file, String line) throws IOException {
        try (Writer w = new OutputStreamWriter(new FileOutputStream(file, true), StandardCharsets.UTF_8)) {
            w.write(line);
            w.write('\n');
        }
    }
}
