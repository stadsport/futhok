package dev.flowtype.ime;

import android.content.Context;
import android.view.inputmethod.EditorInfo;

import com.android.inputmethod.keyboard.Keyboard;
import com.android.inputmethod.latin.R;
import com.android.inputmethod.latin.common.Constants;

import java.util.ArrayList;
import java.util.List;

/**
 * The tune-up on the Typing page (docs/TYPING_EVAL.md, "Tune-up"): the user taps a few given sentences,
 * and as the keyboard knows what each tap was meant for, {@link TapTargets} learns from all of them at
 * once instead of over days. Only in a field of FlowType's own app that names a sentence. The taps are
 * held in memory until Enter and then dropped; only the averages are kept, as in everyday typing.
 *
 * <p>The page puts {@code dev.flowtype.tapTuning:INDEX} in the field's privateImeOptions. It runs in the
 * keyboard's process, and asks {@link #learned} what came of the sentence.
 */
public final class TapTuning {
    private static final String OPTION = "dev.flowtype.tapTuning:";
    /** More than any of the sentences needs. */
    private static final int MOST_TAPS = 200;
    /** At least this share of a sentence's letters must be right, or it was something else. */
    static final float ENOUGH = 0.5f;

    private static int sLearned;

    private final int mIndex;
    private final String mSentence;
    /** Code, x and y of each tap that is still in the field. */
    private final List<int[]> mTaps = new ArrayList<>();

    private TapTuning(final int index, final String sentence) {
        mIndex = index;
        mSentence = sentence;
    }

    /** The field options for sentence [index]. The mic key would only be in the way. */
    public static String option(final Context context, final int index) {
        return OPTION + index + "," + context.getPackageName() + "."
                + Constants.ImeOption.NO_MICROPHONE;
    }

    /** How many letters the last sentence taught; 0 if it didn't match or was swiped. */
    public static int learned() {
        return sLearned;
    }

    /** The sentence a field names, or -1 for any other field. */
    static int index(final String privateImeOptions, final String fieldPackage,
            final String ownPackage, final int sentences) {
        if (privateImeOptions == null || !ownPackage.equals(fieldPackage)) return -1;
        for (final String option : privateImeOptions.split(",")) {
            if (!option.startsWith(OPTION)) continue;
            final String index = option.substring(OPTION.length());
            if (index.matches("\\d{1,3}") && Integer.parseInt(index) < sentences) {
                return Integer.parseInt(index);
            }
        }
        return -1;
    }

    /** For a tuning field, else null. Keeps [current] if it still fits. */
    public static TapTuning forField(final Context context, final EditorInfo info,
            final TapTuning current) {
        if (info == null || info.privateImeOptions == null) return null;
        final String[] sentences = context.getResources().getStringArray(R.array.flow_tuning_sentences);
        final int index = index(info.privateImeOptions, info.packageName, context.getPackageName(),
                sentences.length);
        if (index < 0) return null;
        return current != null && current.mIndex == index ? current
                : new TapTuning(index, sentences[index]);
    }

    /** A key was tapped at (x, y), in the keyboard's coordinates. Enter ends the sentence. */
    public void onTap(final Context context, final Keyboard keyboard, final int code, final int x,
            final int y) {
        if (code == Constants.CODE_ENTER || code == Constants.CODE_ACTION_NEXT) {
            sLearned = keyboard == null ? 0 : learn(TapTargets.get(context), keyboard);
            mTaps.clear();
        } else if (code == Constants.CODE_DELETE) {
            if (!mTaps.isEmpty()) mTaps.remove(mTaps.size() - 1);
        } else if (code >= Constants.CODE_SPACE && mTaps.size() < MOST_TAPS) {
            mTaps.add(new int[] {code, x, y});
        }
    }

    private int learn(final TapTargets targets, final Keyboard keyboard) {
        final int[] typed = new int[mTaps.size()];
        for (int i = 0; i < typed.length; i++) typed[i] = Character.toLowerCase(mTaps.get(i)[0]);
        final int[] meant = meant(typed, mSentence);
        int learned = 0;
        for (int i = 0; i < meant.length; i++) {
            final int[] tap = mTaps.get(i);
            if (TapTargets.isLetter(meant[i]) && targets.learn(keyboard, meant[i], tap[1], tap[2])) {
                learned++;
            }
        }
        return learned;
    }

    /**
     * What each of the [typed] keys was meant to be, by lining them up with the sentence; 0 where that
     * isn't clear. Empty if too little of it matches.
     */
    static int[] meant(final int[] typed, final String sentence) {
        final int n = typed.length, m = sentence.length();
        final int[][] cost = new int[n + 1][m + 1];
        for (int i = 0; i <= n; i++) {
            for (int j = 0; j <= m; j++) {
                cost[i][j] = i == 0 || j == 0 ? i + j : Math.min(
                        cost[i - 1][j - 1] + (typed[i - 1] == sentence.charAt(j - 1) ? 0 : 1),
                        Math.min(cost[i - 1][j], cost[i][j - 1]) + 1);
            }
        }
        final int[] meant = new int[n];
        int right = 0;
        for (int i = n, j = m; i > 0 && j > 0; ) {
            final boolean same = typed[i - 1] == sentence.charAt(j - 1);
            if (cost[i][j] == cost[i - 1][j - 1] + (same ? 0 : 1)) {
                meant[--i] = sentence.charAt(--j);
                if (same) right++;
            } else if (cost[i][j] == cost[i - 1][j] + 1) {
                i--;
            } else {
                j--;
            }
        }
        return right >= ENOUGH * m ? meant : new int[0];
    }
}
