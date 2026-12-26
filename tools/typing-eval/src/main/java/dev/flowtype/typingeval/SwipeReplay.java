package dev.flowtype.typingeval;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Usage: swipe-replay RECORDINGS DICT [--errors]
 * Decodes swipes recorded on the phone's swipe practice screen (dev.flowtype.ime.SwipeRecorder)
 * with the engine on this computer, on the keyboard each was recorded on, without a previous
 * word. Prints top-1 and top-3 accuracy per screen. With --errors, also the misses: the
 * recordings hold only the practice screen's prompted words, never the owner's own text.
 */
public final class SwipeReplay {
    /** One recorded swipe. */
    public static final class Recording {
        public final int index;
        public final String word, screen;
        public final Layout layout;
        public final Swipes.Stroke stroke;

        Recording(int index, String word, String screen, Layout layout, Swipes.Stroke stroke) {
            this.index = index;
            this.word = word;
            this.screen = screen;
            this.layout = layout;
            this.stroke = stroke;
        }
    }

    private static int num(Object o) {
        return ((Number) o).intValue();
    }

    @SuppressWarnings("unchecked")
    private static List<int[]> rows(Object o) {
        List<int[]> out = new ArrayList<>();
        for (Object row : (List<Object>) o) {
            List<Object> r = (List<Object>) row;
            int[] a = new int[r.size()];
            for (int i = 0; i < a.length; i++) a[i] = num(r.get(i));
            out.add(a);
        }
        return out;
    }

    /**
     * Reads a recordings file. A word swiped more than once in a round (a pass through the list)
     * keeps its last swipe; a discard line drops the swipe saved before it for that word in that
     * round; damaged lines are skipped. In round, then word order.
     */
    @SuppressWarnings("unchecked")
    /** The practice round of a line; lines from before rounds are round 0. */
    private static long round(Map<String, Object> o) {
        return o.containsKey("round") ? num(o.get("round")) : 0;
    }

    public static List<Recording> read(List<String> lines) {
        Map<Long, Recording> byIndex = new TreeMap<>(); // round * 1,000,000 + index
        int damaged = 0;
        Map<String, Layout> layouts = new LinkedHashMap<>();
        for (String line : lines) {
            if (line.isBlank()) continue;
            Map<String, Object> o;
            try {
                o = (Map<String, Object>) Json.parse(line);
            } catch (RuntimeException e) {
                damaged++; // a line cut short by a crash or power loss while saving
                continue;
            }
            if (num(o.get("v")) != 1) throw new IllegalArgumentException("Unknown recording version: " + o.get("v"));
            if (o.containsKey("discard")) {
                byIndex.remove(round(o) * 1_000_000L + num(o.get("discard")));
                continue;
            }
            List<int[]> keys = rows(o.get("keys"));
            String screen = (String) o.get("screen");
            StringBuilder signature = new StringBuilder(screen).append(o.get("width")).append(o.get("height"));
            for (int[] k : keys) signature.append(java.util.Arrays.toString(k));
            // A screen whose keys were moved or resized between sittings is another layout: "cover 2".
            long sameScreen = layouts.values().stream().filter(l -> l.name.equals(screen) || l.name.startsWith(screen + " ")).count();
            String name = sameScreen == 0 ? screen : screen + " " + (sameScreen + 1);
            Layout layout = layouts.computeIfAbsent(signature.toString(), s -> Layout.recorded(name,
                    num(o.get("width")), num(o.get("height")), num(o.get("keyWidth")), num(o.get("keyHeight")), keys));
            List<int[]> points = rows(o.get("points"));
            int[] xs = new int[points.size()], ys = new int[points.size()], times = new int[points.size()];
            for (int i = 0; i < xs.length; i++) {
                xs[i] = points.get(i)[0];
                ys[i] = points.get(i)[1];
                times[i] = points.get(i)[2];
            }
            int index = num(o.get("index"));
            byIndex.put(round(o) * 1_000_000L + index, new Recording(index, (String) o.get("word"), screen, layout,
                    new Swipes.Stroke(xs, ys, times)));
        }
        if (damaged > 0) System.err.println("Skipped " + damaged + " damaged line(s)");
        return new ArrayList<>(byIndex.values());
    }

    public static void main(String[] args) throws IOException {
        if (args.length < 2) {
            System.err.println("Usage: swipe-replay RECORDINGS DICT [--errors]");
            System.exit(2);
        }
        boolean errors = args.length > 2 && args[2].equals("--errors");
        List<Recording> recordings = read(Files.readAllLines(Path.of(args[0]), StandardCharsets.UTF_8));
        File dict = new File(args[1]);
        // For tuning: -Dswipereplay.half=even (or odd) replays only the words at even (odd) places.
        String half = System.getProperty("swipereplay.half", "");
        if (!half.isEmpty()) {
            int parity = half.equals("odd") ? 1 : 0;
            recordings.removeIf(r -> r.index % 2 != parity);
        }
        Map<Layout, List<Recording>> byLayout = new LinkedHashMap<>();
        for (Recording r : recordings) byLayout.computeIfAbsent(r.layout, k -> new ArrayList<>()).add(r);
        System.out.println("screen\tswipes\ttop1\ttop3\tdecode_ms_median\tdecode_ms_p95");
        for (Map.Entry<Layout, List<Recording>> e : byLayout.entrySet()) {
            Measurements.Swipe s = new Measurements.Swipe();
            List<String> misses = new ArrayList<>();
            try (LatinSuggester suggester = new LatinSuggester(dict, e.getKey(), LatinSuggester.MODEST_THRESHOLD)) {
                for (Recording r : e.getValue()) {
                    s.words++;
                    long start = System.nanoTime();
                    List<String> found = suggester.swipe(null, r.stroke);
                    s.decodeNanos.add(System.nanoTime() - start);
                    if (Measurements.inTop(found, r.word, 1)) s.top1++;
                    else misses.add(r.word + " -> " + found.subList(0, Math.min(3, found.size())));
                    if (Measurements.inTop(found, r.word, Measurements.STRIP)) s.top3++;
                }
            }
            System.out.printf(Locale.ROOT, "%s\t%d\t%.4f\t%.4f\t%.2f\t%.2f%n", e.getKey().name, s.words,
                    s.top1Accuracy(), s.top3Accuracy(), s.decodeMillis(0.5), s.decodeMillis(0.95));
            if (errors) misses.forEach(m -> System.out.println("  " + m));
        }
    }
}
