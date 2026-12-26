package dev.flowtype.typingeval;

import java.io.File;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * Usage: swipe-eval SENTENCES LIMIT SEED DICT...
 * Swipe typing accuracy on synthetic swipes ({@link Swipes}), on the layout the system property
 * typingeval.layout names (cover, split, split-dup; default cover). typingeval.tilt turns a split
 * layout's halves by that many degrees; with typingeval.turnedkeys=true the engine is given the
 * turned keys instead of touches turned back into the straight layout. Decode times are this
 * computer's, not the phone's. Prints only counts and rates, never the test text.
 */
public final class SwipeMain {
    public static void main(String[] args) throws Exception {
        if (args.length < 4) {
            System.err.println("Usage: swipe-eval SENTENCES LIMIT SEED DICT...");
            System.exit(2);
        }
        List<List<String>> sentences = Sentences.read(Path.of(args[0]), Integer.parseInt(args[1]));
        long seed = Long.parseLong(args[2]);
        Layout layout = Layout.chosen();
        Swipes.Params params = new Swipes.Params();
        float degrees = Float.parseFloat(System.getProperty("typingeval.tilt", "0"));
        if (degrees > 0) {
            params.tilt = layout.tilt(degrees);
            params.engineSeesTurnedKeys = Boolean.getBoolean("typingeval.turnedkeys");
            System.out.printf(Locale.ROOT, "halves turned by %.2f degrees; the engine sees %s%n",
                    params.tilt.degrees, params.engineSeesTurnedKeys ? "the turned keys" : "the straight layout");
        }
        Layout engineLayout = params.engineSeesTurnedKeys ? layout.turned(params.tilt) : layout;
        System.out.printf(Locale.ROOT, "%d sentences; layout %s; aim sd %.2f x %.2f keys; seed %d%n",
                sentences.size(), layout.name, params.aimSigmaX, params.aimSigmaY, seed);
        System.out.println("dictionary\tswiped_words\ttop1\ttop3\tdecode_ms_median\tdecode_ms_p95\tseconds");
        for (int i = 3; i < args.length; i++) {
            File dict = new File(args[i]);
            long start = System.nanoTime();
            try (LatinSuggester suggester = new LatinSuggester(dict, engineLayout, LatinSuggester.MODEST_THRESHOLD)) {
                Measurements.Swipe s = Measurements.swipe(suggester, layout, sentences, seed, params);
                System.out.printf(Locale.ROOT, "%s\t%d\t%.4f\t%.4f\t%.2f\t%.2f\t%.0f%n", dict.getName(), s.words,
                        s.top1Accuracy(), s.top3Accuracy(), s.decodeMillis(0.5), s.decodeMillis(0.95),
                        (System.nanoTime() - start) / 1e9);
            }
        }
    }
}
