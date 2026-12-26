package dev.flowtype.typingeval;

import dev.flowtype.ime.TiltMath;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Synthetic swipes (docs/TYPING_EVAL.md, "Swipe typing"). A swipe aims at each letter's key with
 * some error, moves between the aim points in a Fitts' law time with a smooth speed profile
 * (slower near keys, faster between them), cuts corners, and is then sampled the way LatinIME's
 * GestureStrokeRecognitionPoints keeps points: the touch-down point, then a point only once the
 * finger has moved more than a sixth of a key width from the last one kept.
 *
 * <p>Repeated letters ("ll" in "hello") are one aim point, as people swipe them. Times are in
 * milliseconds from touch-down, as the keyboard sends them.
 */
public final class Swipes {
    private Swipes() {}

    /** How a simulated person swipes. Sizes are in key widths (x) and key heights (y). */
    public static final class Params {
        /** Aim error: standard deviation around a key's centre. */
        public double aimSigmaX = 0.25, aimSigmaY = 0.2;
        /** Fitts' law movement time between aim points: a + b * log2(1 + distance / key width). */
        public double fittsA = 50, fittsB = 45;
        /** Touch events arrive every sampleMs (about 120 Hz). */
        public int sampleMs = 8;
        /** Corner cutting: the path is smoothed over time with a Gaussian of this width. */
        public double smoothMs = 24;
        /** Sensor jitter on each touch event, in key widths. */
        public double jitter = 0.01;
        /** The halves are turned and the finger moves straight on the turned keys; null for not. */
        public TiltMath tilt;
        /** The engine gets the keys where they are drawn, and the touches as they are. */
        public boolean engineSeesTurnedKeys;

        /** A perfect swipe: through every key centre, no jitter, corners kept. */
        public static Params exact() {
            Params p = new Params();
            p.aimSigmaX = p.aimSigmaY = p.jitter = 0;
            p.smoothMs = 0;
            return p;
        }
    }

    /** A stroke's touch points, in order. */
    public static final class Stroke {
        public final int[] xs, ys, times;

        public Stroke(int[] xs, int[] ys, int[] times) {
            this.xs = xs;
            this.ys = ys;
            this.times = times;
        }

        public int size() { return xs.length; }
    }

    /** The letters a swipe aims at: the word's a-z letters with repeats collapsed. */
    public static String aimLetters(String word) {
        return aimLetters(word, null);
    }

    /** The same on a layout: a letter with an accent is the key it is typed on (á on a). */
    public static String aimLetters(String word, Layout layout) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < word.length(); i++) {
            char c = layout == null ? word.charAt(i) : (char) layout.plain(word.charAt(i));
            if ((c < 'a' || c > 'z') && (layout == null || c < 0x80 || layout.keyFor(c) == null)) continue;
            if (out.length() == 0 || out.charAt(out.length() - 1) != c) out.append(c);
        }
        return out.toString();
    }

    /** The swipe for a word, as the keyboard would hand it to the engine. Null if it has no letters. */
    public static Stroke swipe(Layout layout, String word, Random random, Params p) {
        Stroke dense = path(layout, word, random, p);
        return dense == null ? null : sample(dense, layout.keyWidth / 6);
    }

    /** Every touch event of the swipe, before the keyboard's sampling. */
    public static Stroke path(Layout layout, String word, Random random, Params p) {
        String letters = aimLetters(word, layout);
        if (letters.isEmpty()) return null;
        List<double[]> aims = new ArrayList<>();
        for (int i = 0; i < letters.length(); i++) {
            Layout.Key key = layout.keyToAimAt(letters.charAt(i), random);
            if (key == null) continue;
            double x = key.centerX() + random.nextGaussian() * p.aimSigmaX * layout.keyWidth;
            double y = key.centerY() + random.nextGaussian() * p.aimSigmaY * layout.keyHeight;
            if (p.tilt != null) {
                float[] at = p.tilt.toScreen(p.tilt.isLeft(key.centerX()), (float) x, (float) y);
                x = at[0];
                y = at[1];
            }
            aims.add(new double[] {x, y});
        }
        if (aims.isEmpty()) return null;
        if (aims.size() == 1) {
            // A one-key swipe (a word like "aa"): a short nudge off the key and back.
            double[] a = aims.get(0);
            aims.add(new double[] {a[0] + 0.3 * layout.keyWidth, a[1]});
            aims.add(new double[] {a[0], a[1]});
        }
        List<double[]> points = new ArrayList<>(); // x, y, time
        double start = 0;
        points.add(new double[] {aims.get(0)[0], aims.get(0)[1], 0});
        for (int s = 1; s < aims.size(); s++) {
            double[] from = aims.get(s - 1), to = aims.get(s);
            double distance = Math.hypot(to[0] - from[0], to[1] - from[1]);
            double duration = p.fittsA + p.fittsB * Math.log(1 + distance / layout.keyWidth) / Math.log(2);
            for (double t = points.get(points.size() - 1)[2] + p.sampleMs; t < start + duration; t += p.sampleMs) {
                double u = profile((t - start) / duration);
                points.add(new double[] {from[0] + (to[0] - from[0]) * u, from[1] + (to[1] - from[1]) * u, t});
            }
            start += duration;
            points.add(new double[] {to[0], to[1], start});
        }
        double[][] smooth = smooth(points, p.smoothMs);
        int n = smooth.length;
        int[] xs = new int[n], ys = new int[n], times = new int[n];
        for (int i = 0; i < n; i++) {
            xs[i] = (int) Math.round(smooth[i][0] + random.nextGaussian() * p.jitter * layout.keyWidth);
            ys[i] = (int) Math.round(smooth[i][1] + random.nextGaussian() * p.jitter * layout.keyWidth);
            if (p.tilt != null && !p.engineSeesTurnedKeys) { // as TiltTouches does on the phone
                float[] at = p.tilt.toKeysAcross(xs[i], ys[i]);
                xs[i] = (int) at[0];
                ys[i] = (int) at[1];
            }
            times[i] = (int) Math.round(smooth[i][2]);
        }
        return new Stroke(xs, ys, times);
    }

    /** Progress along a segment at time fraction u: half constant speed, half minimum jerk. */
    static double profile(double u) {
        double minimumJerk = u * u * u * (10 - 15 * u + 6 * u * u);
        return 0.5 * u + 0.5 * minimumJerk;
    }

    /** Gaussian smoothing over time; the touch-down and lift-off points stay where they are. */
    private static double[][] smooth(List<double[]> points, double sigmaMs) {
        int n = points.size();
        double[][] out = new double[n][];
        for (int i = 0; i < n; i++) out[i] = points.get(i).clone();
        if (sigmaMs <= 0 || n < 3) return out;
        for (int i = 1; i < n - 1; i++) {
            double t = points.get(i)[2], sx = 0, sy = 0, sw = 0;
            for (double[] q : points) {
                double d = (q[2] - t) / sigmaMs;
                if (Math.abs(d) > 3) continue;
                double w = Math.exp(-0.5 * d * d);
                sx += w * q[0];
                sy += w * q[1];
                sw += w;
            }
            out[i][0] = sx / sw;
            out[i][1] = sy / sw;
        }
        return out;
    }

    /**
     * Keeps the points LatinIME's GestureStrokeRecognitionPoints.addEventPoint keeps: the first,
     * then each one farther than minDistance pixels (an integer distance, as upstream) from the
     * last one kept.
     */
    public static Stroke sample(Stroke dense, int minDistance) {
        List<Integer> kept = new ArrayList<>();
        kept.add(0);
        for (int i = 1; i < dense.size(); i++) {
            int last = kept.get(kept.size() - 1);
            int distance = (int) Math.hypot(dense.xs[i] - dense.xs[last], dense.ys[i] - dense.ys[last]);
            if (distance > minDistance) kept.add(i);
        }
        int[] xs = new int[kept.size()], ys = new int[kept.size()], times = new int[kept.size()];
        for (int i = 0; i < kept.size(); i++) {
            xs[i] = dense.xs[kept.get(i)];
            ys[i] = dense.ys[kept.get(i)];
            times[i] = dense.times[kept.get(i)];
        }
        return new Stroke(xs, ys, times);
    }
}
