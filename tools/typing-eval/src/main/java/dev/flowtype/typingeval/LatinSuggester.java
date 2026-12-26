package dev.flowtype.typingeval;

import com.android.inputmethod.keyboard.ProximityInfo;
import com.android.inputmethod.latin.BinaryDictionary;
import com.android.inputmethod.latin.Dictionary;
import com.android.inputmethod.latin.NgramContext;
import com.android.inputmethod.latin.SuggestedWords.SuggestedWordInfo;
import com.android.inputmethod.latin.common.ComposedData;
import com.android.inputmethod.latin.common.InputPointers;
import com.android.inputmethod.latin.settings.SettingsValuesForSuggestion;
import com.android.inputmethod.latin.utils.AutoCorrectionUtils;
import com.android.inputmethod.latin.utils.SuggestionResults;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * LatinIME's suggestion engine with one main dictionary, as FlowType runs it: the native engine
 * through BinaryDictionary, upstream's SuggestionResults ranking and AutoCorrectionUtils
 * threshold, and the conditions of Suggest.getSuggestedWordsForNonBatchInput that apply to
 * lowercase typing with no user or contacts dictionaries.
 */
public final class LatinSuggester implements Suggester, AutoCloseable {
    /** The "Modest" autocorrection threshold, upstream's default (auto_correction_threshold_values). */
    public static final float MODEST_THRESHOLD = 0.185f;

    /** The threshold to measure with: -Dtypingeval.threshold=VALUE, else the default. */
    public static float chosenThreshold() {
        return Float.parseFloat(System.getProperty("typingeval.threshold", Float.toString(MODEST_THRESHOLD)));
    }
    private static final int SESSION_ID = 0;

    private final BinaryDictionary dictionary;
    private final long proximity;
    private final Layout layout;
    private final float threshold;
    private final SettingsValuesForSuggestion settings = new SettingsValuesForSuggestion(true /* block offensive */);

    public LatinSuggester(File dictFile, Layout layout, float threshold) {
        this.layout = layout;
        this.threshold = threshold;
        dictionary = new BinaryDictionary(dictFile.getAbsolutePath(), 0, dictFile.length(),
                false /* useFullEditDistance, as on the device */, Sentences.locale(), Dictionary.TYPE_MAIN,
                false /* isUpdatable */);
        if (!dictionary.isValidDictionary()) throw new IllegalArgumentException("Not a dictionary: " + dictFile);
        proximity = ProximityInfo.create(layout);
    }

    private static NgramContext context(String previousWord) {
        return previousWord == null ? NgramContext.BEGINNING_OF_SENTENCE
                : new NgramContext(new NgramContext.WordInfo(previousWord));
    }

    private SuggestionResults results(String previousWord, String typed, int[] xs, int[] ys) {
        InputPointers pointers = new InputPointers(48);
        for (int i = 0; i < typed.length(); i++) pointers.addPointer(xs[i], ys[i], 0, i * 150);
        return results(previousWord, new ComposedData(pointers, false /* not a gesture */, typed));
    }

    private SuggestionResults results(String previousWord, ComposedData composed) {
        NgramContext ngram = context(previousWord);
        SuggestionResults results = new SuggestionResults(
                com.android.inputmethod.latin.SuggestedWords.MAX_SUGGESTIONS,
                ngram.isBeginningOfSentenceContext(), false);
        ArrayList<SuggestedWordInfo> found = dictionary.getSuggestions(composed, ngram, proximity, settings,
                SESSION_ID, 1.0f /* weight for the only locale */,
                new float[] {Dictionary.NOT_A_WEIGHT_OF_LANG_MODEL_VS_SPATIAL_MODEL});
        if (found != null) results.addAll(found);
        return results;
    }

    /** A swipe as the keyboard sends it: one pointer, batch mode, no typed word. */
    @Override
    public List<String> swipe(String previousWord, Swipes.Stroke stroke) {
        InputPointers pointers = new InputPointers(Math.max(48, stroke.size()));
        for (int i = 0; i < stroke.size(); i++) pointers.addPointer(stroke.xs[i], stroke.ys[i], 0, stroke.times[i]);
        return words(results(previousWord, new ComposedData(pointers, true /* a gesture */, "")));
    }

    /** Words in rank order, without duplicates (as SuggestedWordInfo.removeDups does). */
    private static List<String> words(SuggestionResults results) {
        List<String> out = new ArrayList<>();
        for (SuggestedWordInfo info : results) if (!out.contains(info.mWord)) out.add(info.mWord);
        return out;
    }

    @Override
    public List<String> predict(String previousWord) {
        return words(results(previousWord, "", new int[0], new int[0]));
    }

    @Override
    public List<String> suggest(String previousWord, String typed, int[] xs, int[] ys) {
        return words(results(previousWord, typed, xs, ys));
    }

    @Override
    public String commit(String previousWord, String typed, int[] xs, int[] ys) {
        lastDecision = null;
        if (realWords != null && truth != null) {
            // The word after: how likely this word is after the one before as typed, and after each word it could have been.
            if (previousWord != null) {
                for (int i = 0; i < pendingRows.size(); i++) {
                    float[] row = pendingRows.get(i);
                    row[13] = dictionary.getNgramProbability(context(pendingTyped), truth);
                    row[14] = dictionary.getNgramProbability(context(pendingWords.get(i)), truth);
                    row[15] = dictionary.getFrequency(truth);
                }
            }
            pendingRows.clear();
            pendingWords.clear();
        }
        SuggestionResults results = results(previousWord, typed, xs, ys);
        String contraction = dev.flowtype.ime.Apostrophes.fix(typed, previousWord);
        if (contraction != null && !results.isEmpty()) return contraction;
        boolean foundInDictionary = false;
        for (SuggestedWordInfo info : results) {
            if (typed.equals(info.mWord)) {
                foundInDictionary = true;
                break;
            }
        }
        // Suggest: SHOULD_AUTO_CORRECT_USING_NON_WHITE_LISTED_SUGGESTION is false and there is no
        // allowlist beyond Apostrophes, so only a word of two or more letters that the dictionary lacks may change.
        // A word with a digit in it is never changed (WordComposer.hasDigits).
        if (realWords != null && foundInDictionary && typed.length() > 1 && truth != null) {
            // Numbers only: what a rule for changing one real word into another could go by.
            NgramContext ngram = context(previousWord);
            int typedScore = 0, rank = 0;
            for (SuggestedWordInfo info : results) if (typed.equals(info.mWord)) typedScore = info.mScore;
            realWordId++;
            for (SuggestedWordInfo info : results) {
                if (info.mWord.length() != typed.length() || info.mWord.equalsIgnoreCase(typed)) continue;
                if (info.isKindOf(SuggestedWordInfo.KIND_SHORTCUT) || rank++ >= 4) continue;
                pendingTyped = typed;
                pendingWords.add(info.mWord);
                pendingRows.add(realWords.size() < 0 ? null : (pendingRow = new float[16]));
                pendingRow[13] = pendingRow[14] = pendingRow[15] = -2;
                realWords.add(pendingRow);
                System.arraycopy(new float[] {
                    realWordId, typed.equals(truth) ? 0 : info.mWord.equalsIgnoreCase(truth) ? 1 : 2, rank,
                    dev.flowtype.ime.TapFit.gap(typed, info.mWord, xs, ys, this::key), typedScore, info.mScore,
                    dictionary.getNgramProbability(ngram, typed), dictionary.getNgramProbability(ngram, info.mWord),
                    dictionary.getFrequency(typed), dictionary.getFrequency(info.mWord), typed.length(),
                    differing(typed, info.mWord), info.mWord.equals(info.mWord.toLowerCase(Locale.ROOT)) ? 0 : 1,
                }, 0, pendingRow, 0, 13);
            }
            if (rank == 0) realWords.add(new float[] {realWordId, typed.equals(truth) ? 0 : 3, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
        }
        // As Suggest does: a word typed without its accent where both spellings are words.
        // -Dtypingeval.accenttwins=false: as before.
        if (foundInDictionary && typed.length() > 1 && Boolean.parseBoolean(System.getProperty("typingeval.accenttwins", "true"))) {
            NgramContext ngram = context(previousWord);
            List<String> words = new ArrayList<>();
            for (SuggestedWordInfo info : results) if (!info.isKindOf(SuggestedWordInfo.KIND_SHORTCUT)) words.add(info.mWord);
            String twin = dev.flowtype.ime.AccentTwins.pick(typed, words, new dev.flowtype.ime.AccentTwins.Words() {
                @Override public int after(String word) { return dictionary.getNgramProbability(ngram, word); }
                @Override public int alone(String word) { return dictionary.getFrequency(word); }
            }, Integer.getInteger("typingeval.accentneed", dev.flowtype.ime.AccentTwins.NEED),
                    Integer.getInteger("typingeval.accentnopair", dev.flowtype.ime.AccentTwins.NO_PAIR),
                    Integer.getInteger("typingeval.accentalone", dev.flowtype.ime.AccentTwins.NEED_ALONE));
            if (twin != null) return twin;
        }
        // As Suggest does: one real word typed for another. -Dtypingeval.realwords=false: as before.
        if (foundInDictionary && typed.length() > 1 && Boolean.parseBoolean(System.getProperty("typingeval.realwords", "true"))) {
            NgramContext ngram = context(previousWord);
            List<String> words = new ArrayList<>();
            for (SuggestedWordInfo info : results) if (!info.isKindOf(SuggestedWordInfo.KIND_SHORTCUT)) words.add(info.mWord);
            String picked = dev.flowtype.ime.RealWords.pick(typed, words, new dev.flowtype.ime.RealWords.Words() {
                @Override public float gap(String other) { return dev.flowtype.ime.TapFit.gap(typed, other, xs, ys, LatinSuggester.this::key); }
                @Override public int after(String word) { return dictionary.getNgramProbability(ngram, word); }
                @Override public int alone(String word) { return dictionary.getFrequency(word); }
            });
            if (picked != null) return picked;
        }
        // As Suggest does: a space that landed on a letter. -Dtypingeval.spaceslips=false: as before.
        spaceSlip = false;
        if (!foundInDictionary && !results.isEmpty() && typed.equals(typed.toLowerCase(Locale.ROOT))
                && Boolean.parseBoolean(System.getProperty("typingeval.spaceslips", "true"))) {
            String split = dev.flowtype.ime.SpaceSlips.pick(typed, xs, ys, this::key, new dev.flowtype.ime.SpaceSlips.Words() {
                @Override public int alone(String word) { return dictionary.getFrequency(word); }
                @Override public int after(String first, String second) { return dictionary.getNgramProbability(context(first), second); }
            });
            if (split != null) {
                spaceSlip = true;
                return split;
            }
        }
        boolean allowed = typed.length() > 1 && !foundInDictionary && typed.chars().noneMatch(Character::isDigit);
        if (!allowed || results.isEmpty()) return typed;
        SuggestedWordInfo first = results.first();
        if (first.isKindOf(SuggestedWordInfo.KIND_SHORTCUT)) return typed;
        if (decisions != null && first.isAprapreateForAutoCorrection()) {
            // Numbers only: what a rule for the threshold could go by.
            decisions.add(new float[] {
                com.android.inputmethod.latin.utils.BinaryDictionaryUtils.calcNormalizedScore(typed, first.mWord, first.mScore),
                dev.flowtype.ime.TapFit.gap(typed, first.mWord, xs, ys, this::key), typed.length(),
                first.mWord.length() == typed.length() ? differing(typed, first.mWord) : -1,
            });
            lastDecision = first.mWord;
        }
        // English has no limit on corrections containing spaces (isAllowedByAutoCorrectionWithSpaceFilter).
        // As Suggest does: the threshold follows how well the taps fit the correction. -Dtypingeval.tapfit=false: as before.
        float fitted = Boolean.parseBoolean(System.getProperty("typingeval.tapfit", "true"))
                ? dev.flowtype.ime.TapFit.threshold(threshold, dev.flowtype.ime.TapFit.gap(typed, first.mWord, xs, ys, this::key))
                : threshold;
        return AutoCorrectionUtils.suggestionExceedsThreshold(first, typed, fitted) ? first.mWord : typed;
    }

    /** With a list here, commit() adds {normalized score, tap gap, length, letters that differ} for every word it weighs. */
    public List<float[]> decisions;
    /** The correction weighed by the last commit(), or null if it weighed none. */
    public String lastDecision;
    /** Whether the last commit() split the word at a space that landed on a letter. */
    public boolean spaceSlip;
    /** For the dumps only: the word meant by the next commit(). */
    public String truth;
    /** With a list here, commit() adds a row for each word of the same length that a typed dictionary word could become. */
    public List<float[]> realWords;
    private int realWordId;
    private String pendingTyped;
    private float[] pendingRow;
    private final List<float[]> pendingRows = new ArrayList<>();
    private final List<String> pendingWords = new ArrayList<>();
    /** Words commit() didn't weigh: typed as meant, right in the end anyway, and wrong. */
    public final int[] undecided = new int[3];

    private static int differing(String a, String b) {
        int n = 0;
        for (int i = 0; i < a.length(); i++) if (Character.toLowerCase(a.charAt(i)) != Character.toLowerCase(b.charAt(i))) n++;
        return n;
    }

    /** The layout's keys for {@link dev.flowtype.ime.TapFit}. */
    private boolean key(int codePoint, int x, int y, float[] out) {
        Layout.Key best = null;
        for (Layout.Key k : layout.keys) {
            if (k.code == codePoint && (best == null || Math.abs(k.centerX() - x) < Math.abs(best.centerX() - x))) best = k;
        }
        if (best == null) return false;
        out[0] = best.centerX();
        out[1] = best.centerY();
        out[2] = best.width;
        out[3] = best.height;
        return true;
    }

    /** Touch points at the key centres: exact typing. Letters without a key get none (-1). */
    public static int[][] exactTouches(Layout layout, String word) {
        int[] xs = new int[word.length()], ys = new int[word.length()];
        for (int i = 0; i < word.length(); i++) {
            Layout.Key key = layout.keyFor(word.charAt(i));
            xs[i] = key == null ? -1 : Math.round(key.centerX());
            ys[i] = key == null ? -1 : Math.round(key.centerY());
        }
        return new int[][] {xs, ys};
    }

    @Override
    public void close() {
        dictionary.close();
        ProximityInfo.release(proximity);
    }
}
