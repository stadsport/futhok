package dev.flowtype.typingeval;

import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * The typing measurements (docs/TYPING_EVAL.md). Words are lowercase; the keyboard's answers
 * are compared ignoring case, since the keyboard may capitalize a name or "I".
 */
public final class Measurements {
    /** Suggestions a user sees and can tap: the suggestion strip's three slots. */
    public static final int STRIP = 3;

    private Measurements() {}

    static boolean sameWord(String a, String b) {
        return a.toLowerCase(Locale.ROOT).equals(b.toLowerCase(Locale.ROOT));
    }

    public static boolean inTop(List<String> words, String target, int n) {
        for (int i = 0; i < Math.min(n, words.size()); i++) if (sameWord(words.get(i), target)) return true;
        return false;
    }

    /** Prediction: keystrokes saved and next-word accuracy, typing exactly. */
    public static final class Prediction {
        public long words, keystrokesWithout, keystrokesWith;
        public long predictionsChecked, top1, top3;

        public double keystrokeSavings() { return 1.0 - (double) keystrokesWith / keystrokesWithout; }
        public double top1Accuracy() { return (double) top1 / predictionsChecked; }
        public double top3Accuracy() { return (double) top3 / predictionsChecked; }
    }

    /**
     * Replays sentences key by key. Before each letter, if the word is among the strip's
     * suggestions (predictions before the first letter), the user taps it: one keystroke, and the
     * keyboard adds the space. Otherwise the user types the letter. A word typed in full costs its
     * letters plus a space. Next-word accuracy counts words that follow another word.
     */
    public static Prediction prediction(Suggester suggester, Layout layout, List<List<String>> sentences) {
        Prediction p = new Prediction();
        for (List<String> sentence : sentences) {
            String previous = null;
            for (String word : sentence) {
                p.words++;
                p.keystrokesWithout += word.length() + 1;
                long cost = 0;
                boolean done = false;
                for (int typedCount = 0; typedCount < word.length() && !done; typedCount++) {
                    List<String> shown;
                    if (typedCount == 0) {
                        shown = suggester.predict(previous);
                        if (previous != null) {
                            p.predictionsChecked++;
                            if (inTop(shown, word, 1)) p.top1++;
                            if (inTop(shown, word, 3)) p.top3++;
                        }
                    } else {
                        String typed = layout.plain(word.substring(0, typedCount));
                        int[][] touches = LatinSuggester.exactTouches(layout, typed);
                        shown = suggester.suggest(previous, typed, touches[0], touches[1]);
                    }
                    if (inTop(shown, word, STRIP)) {
                        cost += 1;
                        done = true;
                    } else {
                        cost += 1; // the next letter
                    }
                }
                if (!done) cost += 1; // the space after the last letter
                p.keystrokesWith += cost;
                previous = word;
            }
        }
        return p;
    }

    /** Swipe typing: how often the swiped word comes first, or among the strip's three. */
    public static final class Swipe {
        public long words, top1, top3;
        public final List<Long> decodeNanos = new java.util.ArrayList<>();

        public double top1Accuracy() { return (double) top1 / words; }
        public double top3Accuracy() { return (double) top3 / words; }

        /** A decode time percentile in milliseconds, e.g. 0.5 for the median. */
        public double decodeMillis(double percentile) {
            List<Long> sorted = new java.util.ArrayList<>(decodeNanos);
            java.util.Collections.sort(sorted);
            if (sorted.isEmpty()) return 0;
            int i = (int) Math.min(sorted.size() - 1, Math.floor(percentile * sorted.size()));
            return sorted.get(i) / 1e6;
        }
    }

    /**
     * Swipes every word of two or more letters with {@link Swipes} and checks the
     * engine's answer. The previous word is the true one. A word the layout lacks a key for is
     * skipped.
     */
    public static Swipe swipe(Suggester suggester, Layout layout, List<List<String>> sentences, long seed,
                              Swipes.Params params) {
        Swipe s = new Swipe();
        Random random = new Random(seed);
        for (List<String> sentence : sentences) {
            String previous = null;
            for (String word : sentence) {
                if (Sentences.letters(word)) {
                    Swipes.Stroke stroke = Swipes.swipe(layout, word, random, params);
                    if (stroke != null) {
                        s.words++;
                        long start = System.nanoTime();
                        List<String> found = suggester.swipe(previous, stroke);
                        s.decodeNanos.add(System.nanoTime() - start);
                        if (inTop(found, word, 1)) s.top1++;
                        if (inTop(found, word, STRIP)) s.top3++;
                    }
                }
                previous = word;
            }
        }
        return s;
    }

    /** Autocorrection: how noisy typing comes out after the keyboard commits each word. */
    public static final class Autocorrect {
        public long words, letters, letterErrors;
        public long typos, corrected, uncorrected, miscorrected;
        public long clean, falseCorrections;
        public long typosInStrip;
        /** Words with an accent whose keys were all hit: the keyboard has to add the accent ("esta" to "está"). */
        public long accented, accentsRestored, accentsInStrip;
        /** Words without an accent, typed without a slip, that the keyboard put an accent on ("esta" to "está"). */
        public long accentsWronglyAdded;
        /** By word meant, for words typed without a slip whose keys spell a word with or without an accent: {times, times right}. */
        public final java.util.Map<String, long[]> accentWords = new java.util.TreeMap<>();

        public double letterErrorRate() { return (double) letterErrors / letters; }
        public double typoRate() { return (double) typos / words; }
        public double correctionRate() { return (double) corrected / typos; }
        public double falseCorrectionRate() { return (double) falseCorrections / clean; }
        public double wordAccuracyBefore() { return (double) clean / words; }
        public double wordAccuracyAfter() { return (double) (clean - falseCorrections + corrected + accentsRestored) / words; }
        public double accentedRate() { return (double) accented / words; }
        public double accentRestoredRate() { return accented == 0 ? 0 : (double) accentsRestored / accented; }
        public double accentInStripRate() { return accented == 0 ? 0 : (double) accentsInStrip / accented; }
        public double typoInStripRate() { return (double) typosInStrip / typos; }
    }

    /** Where a touch aimed at a key lands: Gaussian noise around the key centre. */
    public static int[] touch(Layout.Key key, Random random, double sigmaX, double sigmaY) {
        return new int[] {
            (int) Math.round(key.centerX() + random.nextGaussian() * sigmaX),
            (int) Math.round(key.centerY() + random.nextGaussian() * sigmaY),
        };
    }

    /**
     * Types every word of two or more letters (a to z only) with noisy touches, then lets the
     * keyboard commit it. The previous word is the true one, as if earlier words came out right.
     */
    public static Autocorrect autocorrect(Suggester suggester, Layout layout, List<List<String>> sentences,
                                          long seed, double sigmaX, double sigmaY) {
        Autocorrect a = new Autocorrect();
        Random random = new Random(seed);
        for (List<String> sentence : sentences) {
            String previous = null;
            for (String word : sentence) {
                if (Sentences.letters(word) && layout.types(word)) {
                    a.words++;
                    int[] xs = new int[word.length()], ys = new int[word.length()];
                    StringBuilder typed = new StringBuilder();
                    for (int i = 0; i < word.length(); i++) {
                        int[] point = touch(layout.keyToAimAt(word.charAt(i), random), random, sigmaX, sigmaY);
                        xs[i] = point[0];
                        ys[i] = point[1];
                        char hit = (char) layout.keyTyped(point[0], point[1], i > 0).code;
                        typed.append(hit);
                        a.letters++;
                        if (hit != layout.plain(word.charAt(i))) a.letterErrors++;
                    }
                    String t = typed.toString();
                    String plain = layout.plain(word);
                    if (suggester instanceof LatinSuggester) ((LatinSuggester) suggester).truth = word;
                    String committed = suggester.commit(previous, t, xs, ys);
                    if (suggester instanceof LatinSuggester && ((LatinSuggester) suggester).decisions != null) {
                        LatinSuggester s = (LatinSuggester) suggester;
                        // Marks the last entry with what the correction would be: 0 a change to a word typed as meant, 1 the word meant, 2 another word.
                        if (s.lastDecision != null) {
                            float[] d = s.decisions.remove(s.decisions.size() - 1);
                            s.decisions.add(new float[] {t.equals(word) ? 0 : sameWord(s.lastDecision, word) ? 1 : 2, d[0], d[1], d[2], d[3]});
                        } else {
                            s.undecided[t.equals(word) ? 0 : sameWord(committed, word) ? 1 : 2]++;
                        }
                    }
                    if (t.equals(word)) {
                        a.clean++;
                        if (!sameWord(committed, word)) a.falseCorrections++;
                        if (layout.plain(committed.toLowerCase(java.util.Locale.ROOT)).equals(word)) {
                            if (!sameWord(committed, word)) a.accentsWronglyAdded++;
                            long[] n = a.accentWords.computeIfAbsent(word, k -> new long[2]);
                            n[0]++;
                            if (sameWord(committed, word)) n[1]++;
                        }
                    } else if (t.equals(plain)) {
                        a.accented++;
                        long[] n = a.accentWords.computeIfAbsent(word, k -> new long[2]);
                        n[0]++;
                        if (sameWord(committed, word)) n[1]++;
                        if (sameWord(committed, word)) a.accentsRestored++;
                        if (inTop(suggester.suggest(previous, t, xs, ys), word, STRIP)) a.accentsInStrip++;
                    } else {
                        a.typos++;
                        if (inTop(suggester.suggest(previous, t, xs, ys), word, STRIP)) a.typosInStrip++;
                        if (sameWord(committed, word)) a.corrected++;
                        else if (committed.equals(t)) a.uncorrected++;
                        else a.miscorrected++;
                    }
                }
                previous = word;
            }
        }
        return a;
    }
}
