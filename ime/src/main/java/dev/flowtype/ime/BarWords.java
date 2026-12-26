package dev.flowtype.ime;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.LinearLayout;
import java.util.ArrayList;
import java.util.List;

/**
 * The suggestions in the bar, around the keys the user put there (KeyWidths).
 *
 * <p>The keys divide the bar into stretches of free places. With one stretch this is an ordinary
 * row, as wide as the stretch. With more, the words are shared out in order: each goes to the
 * stretch that holds its middle if all stretches were laid end to end, so a wider stretch gets
 * more words, and a single word gets the widest. Stretches too narrow for a word
 * ({@link #usable}) stay empty.
 */
public final class BarWords extends LinearLayout {
    private float[][] mStretches;
    /** Where the children were measured to go, for laying them out. */
    private float[][] mPlaced;

    public BarWords(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    /** The free stretches, each {left, width} in this view; null or one for an ordinary row. */
    public void setStretches(float[][] stretches) {
        mStretches = stretches != null && stretches.length > 1 ? stretches : null;
        requestLayout();
    }

    public boolean isDivided() {
        return mStretches != null;
    }

    /** How wide the [index]th of words with these weights will be. */
    public float wordWidth(float[] weights, int index) {
        if (mStretches == null) return getWidth() * weights[index] / sum(weights);
        return place(weights, new float[weights.length], mStretches)[index][1];
    }

    /** The widest stretch's width. */
    public float widest() {
        if (mStretches == null) return getWidth();
        return mStretches[widest(mStretches)][1];
    }

    // Plain logic

    /**
     * The stretches of free places as {left, width}, from which places are taken: those at least
     * [minPlaces] wide, or the widest alone if none is. None if every place is taken.
     */
    public static float[][] usable(boolean[] taken, float left, float placeWidth, int minPlaces) {
        List<float[]> all = new ArrayList<>();
        int start = -1;
        for (int i = 0; i <= taken.length; i++) {
            boolean free = i < taken.length && !taken[i];
            if (free && start < 0) start = i;
            if (!free && start >= 0) {
                all.add(new float[] {left + start * placeWidth, (i - start) * placeWidth});
                start = -1;
            }
        }
        List<float[]> wide = new ArrayList<>();
        for (float[] s : all) if (s[1] >= minPlaces * placeWidth - 0.01f) wide.add(s);
        if (wide.isEmpty() && !all.isEmpty()) {
            float[][] every = all.toArray(new float[0][]);
            wide.add(every[widest(every)]);
        }
        return wide.toArray(new float[0][]);
    }

    static int widest(float[][] stretches) {
        int best = 0;
        for (int i = 1; i < stretches.length; i++) if (stretches[i][1] > stretches[best][1]) best = i;
        return best;
    }

    private static float sum(float[] values) {
        float s = 0;
        for (float v : values) s += v;
        return s;
    }

    /**
     * Where each child goes, as {left, width}. A child with a weight is a word and shares its
     * stretch with the other words there by weight; one without has the width [fixed] gives it: a
     * divider, shown only between two words of one stretch, or else something as wide as it likes,
     * which is centred in the widest stretch.
     */
    public static float[][] place(float[] weights, float[] fixed, float[][] stretches) {
        int n = weights.length;
        float[][] out = new float[n][2];
        float total = sum(weights), room = 0;
        for (float[] s : stretches) room += s[1];
        int[] in = new int[n];
        int words = 0;
        for (float w : weights) if (w > 0) words++;
        if (words == 0) {
            float[] s = stretches[widest(stretches)];
            float used = Math.min(s[1], sum(fixed)), x = s[0] + (s[1] - used) / 2;
            for (int i = 0; i < n; i++) {
                float w = sum(fixed) > 0 ? fixed[i] * used / sum(fixed) : 0;
                out[i][0] = x;
                out[i][1] = w;
                x += w;
            }
            return out;
        }
        float before = 0;
        for (int i = 0; i < n; i++) {
            if (weights[i] <= 0) continue;
            float middle = (before + weights[i] / 2) / total * room;
            before += weights[i];
            int at = stretches.length - 1;
            float end = 0;
            for (int s = 0; s < stretches.length; s++) {
                end += stretches[s][1];
                if (middle < end) {
                    at = s;
                    break;
                }
            }
            in[i] = words == 1 ? widest(stretches) : at;
        }
        for (int s = 0; s < stretches.length; s++) {
            // A divider stays if the words on both sides of it are in this stretch.
            float weight = 0, dividers = 0;
            int last = -1;
            boolean[] shown = new boolean[n];
            for (int i = 0; i < n; i++) {
                if (weights[i] <= 0 || in[i] != s) continue;
                if (last >= 0) {
                    for (int d = last + 1; d < i; d++) {
                        shown[d] = true;
                        dividers += fixed[d];
                    }
                }
                weight += weights[i];
                last = i;
            }
            float x = stretches[s][0], share = Math.max(0, stretches[s][1] - dividers);
            for (int i = 0; i < n; i++) {
                float w;
                if (weights[i] > 0 && in[i] == s) w = share * weights[i] / weight;
                else if (shown[i]) w = fixed[i];
                else continue;
                out[i][0] = x;
                out[i][1] = w;
                x += w;
            }
        }
        return out;
    }

    // Layout, when divided

    private float[][] placeChildren(int widthSpec, int heightSpec) {
        int n = getChildCount();
        float[] weights = new float[n], fixed = new float[n];
        for (int i = 0; i < n; i++) {
            View child = getChildAt(i);
            LayoutParams lp = (LayoutParams) child.getLayoutParams();
            weights[i] = lp.weight;
            if (lp.weight <= 0) {
                measureChildWithMargins(child, widthSpec, 0, heightSpec, 0);
                fixed[i] = child.getMeasuredWidth() + lp.leftMargin + lp.rightMargin;
            }
        }
        return place(weights, fixed, mStretches);
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        if (mStretches == null) {
            super.onMeasure(widthSpec, heightSpec);
            return;
        }
        int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
        setMeasuredDimension(width, height);
        float[][] at = mPlaced = placeChildren(widthSpec, heightSpec);
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            LayoutParams lp = (LayoutParams) child.getLayoutParams();
            int w = Math.max(0, Math.round(at[i][1]) - lp.leftMargin - lp.rightMargin);
            int h = Math.max(0, height - lp.topMargin - lp.bottomMargin);
            int hSpec = lp.height >= 0 ? MeasureSpec.makeMeasureSpec(Math.min(h, lp.height), MeasureSpec.EXACTLY)
                    : MeasureSpec.makeMeasureSpec(h, lp.height == LayoutParams.MATCH_PARENT
                            ? MeasureSpec.EXACTLY : MeasureSpec.AT_MOST);
            child.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), hSpec);
        }
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        if (mStretches == null) {
            super.onLayout(changed, l, t, r, b);
            return;
        }
        float[][] at = mPlaced;
        if (at == null || at.length != getChildCount()) return;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            LayoutParams lp = (LayoutParams) child.getLayoutParams();
            int left = Math.round(at[i][0]) + lp.leftMargin;
            int top = (b - t - child.getMeasuredHeight()) / 2;
            if (at[i][1] <= 0) {
                child.layout(0, 0, 0, 0);
            } else {
                child.layout(left, top, left + child.getMeasuredWidth(), top + child.getMeasuredHeight());
            }
        }
    }
}
