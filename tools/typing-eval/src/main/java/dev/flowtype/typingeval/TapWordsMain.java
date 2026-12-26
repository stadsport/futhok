package dev.flowtype.typingeval;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/**
 * What the engine makes of words as they were really tapped (docs/TYPING_EVAL.md, "Real taps, word by
 * word"): reads the words that tools/typing-eval/tap_words.py wrote from a tap recording and commits each as
 * if space were pressed. Prints counts for each screen; with -Dtypingeval.show=true also each word that
 * ended wrong, which are words of the practice sentences, never anything the user wrote.
 */
public final class TapWordsMain {
    /** What happened to one word. */
    enum Outcome { RIGHT, FALSE_CORRECTION, FIXED, LEFT_REAL_WORD, LEFT_NOT_A_WORD, MISCORRECTED }

    static Outcome outcome(String target, String typed, String committed, boolean typedIsWord) {
        if (typed.equals(target)) return committed.equals(target) ? Outcome.RIGHT : Outcome.FALSE_CORRECTION;
        if (committed.equals(target)) return Outcome.FIXED;
        if (!committed.equals(typed)) return Outcome.MISCORRECTED;
        return typedIsWord ? Outcome.LEFT_REAL_WORD : Outcome.LEFT_NOT_A_WORD;
    }

    /** The numbers behind each decision, for trying rules without the engine: no words. */
    static void write(String file, LatinSuggester suggester) throws java.io.IOException {
        StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "U\t%d\t%d\t%d%n", suggester.undecided[0],
                suggester.undecided[1], suggester.undecided[2]));
        for (float[] d : suggester.decisions) {
            out.append(String.format(Locale.ROOT, "%d\t%.4f\t%.4f\t%d\t%d%n", (int) d[0], d[1], d[2], (int) d[3], (int) d[4]));
        }
        Files.writeString(Path.of(file), out);
        if (suggester.realWords == null) return;
        StringBuilder rows = new StringBuilder();
        for (float[] r : suggester.realWords) {
            for (int i = 0; i < r.length; i++) rows.append(i == 0 ? "" : "\t").append(i == 3 ? String.format(Locale.ROOT, "%.4f", r[i]) : Integer.toString((int) r[i]));
            rows.append('\n');
        }
        Files.writeString(Path.of(file + ".rw"), rows);
    }

    private static int[] ints(String list) {
        String[] parts = list.split(",");
        int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) out[i] = Integer.parseInt(parts[i]);
        return out;
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 2) {
            System.err.println("Usage: tap-words WORDS DICT");
            System.exit(2);
        }
        boolean show = Boolean.getBoolean("typingeval.show");
        File dict = new File(args[1]);
        LatinSuggester suggester = null;
        String screen = "";
        TreeMap<Outcome, Integer> counts = new TreeMap<>();
        int words = 0, wrongInStrip = 0, wrong = 0;
        List<String> lines = new ArrayList<>(Files.readAllLines(Path.of(args[0])));
        lines.add("L\tend");
        for (String line : lines) {
            String[] f = line.split("\t", -1);
            if (f[0].equals("L")) {
                if (suggester != null) {
                    if (suggester.decisions != null) write(System.getProperty("typingeval.decisions") + "." + screen, suggester);
                    suggester.close();
                    int right = counts.getOrDefault(Outcome.RIGHT, 0) + counts.getOrDefault(Outcome.FIXED, 0);
                    System.out.printf(Locale.ROOT, "%s\twords %d\twrong as typed %d\tright in the end %d (%.1f%%)\tright word in strip for %d of the %d typed wrong\t%s%n",
                            screen, words, wrong, right, 100.0 * right / words, wrongInStrip, wrong, counts);
                }
                if (f[1].equals("end")) break;
                screen = f[1];
                List<int[]> keys = new ArrayList<>();
                for (String key : f[6].split(";")) keys.add(ints(key));
                Layout layout = Layout.recorded(screen, Integer.parseInt(f[2]), Integer.parseInt(f[3]),
                        Integer.parseInt(f[4]), Integer.parseInt(f[5]), keys);
                suggester = new LatinSuggester(dict, layout, LatinSuggester.chosenThreshold());
                if (System.getProperty("typingeval.decisions") != null) suggester.decisions = new ArrayList<>();
                if (System.getProperty("typingeval.decisions") != null) suggester.realWords = new ArrayList<>();
                counts.clear();
                words = wrong = wrongInStrip = 0;
                continue;
            }
            String previous = f[1].isEmpty() ? null : f[1], target = f[2], typed = f[3];
            int[] xs = ints(f[4]), ys = ints(f[5]);
            suggester.truth = target;
            String committed = suggester.commit(previous, typed, xs, ys);
            if (suggester.decisions != null) {
                if (suggester.lastDecision != null) {
                    float[] d = suggester.decisions.remove(suggester.decisions.size() - 1);
                    suggester.decisions.add(new float[] {typed.equals(target) ? 0 : suggester.lastDecision.equalsIgnoreCase(target) ? 1 : 2, d[0], d[1], d[2], d[3]});
                } else {
                    suggester.undecided[typed.equals(target) ? 0 : committed.equalsIgnoreCase(target) ? 1 : 2]++;
                }
            }
            List<String> strip = suggester.suggest(previous, typed, xs, ys);
            Outcome outcome = outcome(target, typed, committed, strip.contains(typed));
            counts.merge(outcome, 1, Integer::sum);
            words++;
            if (!typed.equals(target)) {
                wrong++;
                if (Measurements.inTop(strip, target, 3)) wrongInStrip++;
            }
            if (show && outcome != Outcome.RIGHT && outcome != Outcome.FIXED) {
                System.out.printf("  %s: meant %s, typed %s, became %s; rank of the right word %d; strip %s%n", outcome, target,
                        typed, committed, strip.indexOf(target), strip.subList(0, Math.min(4, strip.size())));
            }
        }
    }
}
