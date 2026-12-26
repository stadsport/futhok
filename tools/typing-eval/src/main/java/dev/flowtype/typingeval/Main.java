package dev.flowtype.typingeval;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Usage: typing-eval SENTENCES LIMIT SEED DICT...
 * The keyboard layout is the cover screen's unless the system property typingeval.layout names
 * another (cover, split, split-dup; see {@link Layout}).
 * Prints prediction and autocorrection numbers for each dictionary on the same sentences and
 * the same simulated touches. Prints only counts and rates, never the test text.
 */
public final class Main {
    /** Touch noise, in key sizes: a standard deviation of 0.2 key widths and 0.15 key heights. */
    public static final double SIGMA_X_KEYS = 0.2;
    public static final double SIGMA_Y_KEYS = 0.15;

    public static void main(String[] args) throws Exception {
        if (args.length < 4) {
            System.err.println("Usage: typing-eval SENTENCES LIMIT SEED DICT...");
            System.exit(2);
        }
        List<List<String>> sentences = Sentences.read(Path.of(args[0]), Integer.parseInt(args[1]));
        long seed = Long.parseLong(args[2]);
        Layout layout = Layout.chosen();
        // -Dtypingeval.sigma=X,Y: other touch noise, in key sizes.
        String[] sigma = System.getProperty("typingeval.sigma", SIGMA_X_KEYS + "," + SIGMA_Y_KEYS).split(",");
        double sigmaX = Double.parseDouble(sigma[0]) * layout.keyWidth, sigmaY = Double.parseDouble(sigma[1]) * layout.keyHeight;
        System.out.printf(Locale.ROOT, "%d sentences, %d words; layout %s; touch noise sd %.0f x %.0f px on %d x %d px keys; seed %d%n",
                sentences.size(), sentences.stream().mapToInt(List::size).sum(), layout.name, sigmaX, sigmaY,
                layout.keyWidth, layout.keyHeight, seed);
        System.out.println("dictionary\tkeystrokes_saved\tnext_word_top1\tnext_word_top3\t"
                + "letter_errors\ttypo_words\tfixed\tleft\tmiscorrected\tin_strip\tfalse_corrections\t"
                + "word_accuracy_before\tword_accuracy_after\tseconds\taccent_words\taccents_added\taccent_in_strip");
        for (int i = 3; i < args.length; i++) {
            File dict = new File(args[i]);
            long start = System.nanoTime();
            try (LatinSuggester suggester = new LatinSuggester(dict, layout, LatinSuggester.chosenThreshold())) {
                String dump = System.getProperty("typingeval.decisions");
                Measurements.Prediction p = dump != null ? new Measurements.Prediction() : Measurements.prediction(suggester, layout, sentences);
                if (dump != null) suggester.decisions = new java.util.ArrayList<>();
                if (dump != null) suggester.realWords = new java.util.ArrayList<>();
                Measurements.Autocorrect a = Measurements.autocorrect(suggester, layout, sentences, seed,
                        sigmaX, sigmaY);
                if (dump != null) TapWordsMain.write(dump, suggester);
                System.out.printf(Locale.ROOT,
                        "%s\t%.4f\t%.4f\t%.4f\t%.4f\t%.4f\t%.4f\t%.4f\t%.4f\t%.4f\t%.4f\t%.4f\t%.4f\t%.0f\t%.4f\t%.4f\t%.4f%n",
                        dict.getName(), p.keystrokeSavings(), p.top1Accuracy(), p.top3Accuracy(),
                        a.letterErrorRate(), a.typoRate(), a.correctionRate(),
                        (double) a.uncorrected / a.typos, (double) a.miscorrected / a.typos,
                        a.typoInStripRate(), a.falseCorrectionRate(), a.wordAccuracyBefore(),
                        a.wordAccuracyAfter(), (System.nanoTime() - start) / 1e9,
                        a.accentedRate(), a.accentRestoredRate(), a.accentInStripRate());
                // -Dtypingeval.accentwords=N: the N commonest words where an accent is added or left off, and how often each came out right.
                int listed = Integer.getInteger("typingeval.accentwords", 0);
                if (listed > 0) {
                    System.out.printf(Locale.ROOT, "accents wrongly added: %d of %d words typed without a slip%n", a.accentsWronglyAdded, a.clean);
                    a.accentWords.entrySet().stream()
                            .filter(e -> e.getValue()[0] > e.getValue()[1] || !e.getKey().equals(layout.plain(e.getKey())))
                            .sorted((x, y) -> Long.compare(y.getValue()[0], x.getValue()[0])).limit(listed)
                            .forEach(e -> System.out.printf(Locale.ROOT, "  %s\t%d\t%d%n", e.getKey(), e.getValue()[0], e.getValue()[1]));
                }
            }
        }
    }
}
