package dev.flowtype.ime;

import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The names and terms the user wants dictation to spell right (docs/phases/phase-4.md, task 7), each
 * with how it sounds if its spelling doesn't show that. Kept in the keyboard's settings, one a line:
 * the term, then a tab and how it sounds. The voice process gets the list with each dictation.
 */
public final class VocabularyList {
    private VocabularyList() {}

    public static final String PREF = "flow_vocabulary";
    public static final int MAX = 100;
    public static final int MAX_LENGTH = 40;

    public static final class Entry {
        public final String term;
        /** One or more ways it sounds, with commas between them; may be empty. */
        public final String sounds;

        public Entry(final String term, final String sounds) {
            this.term = clean(term);
            this.sounds = clean(sounds);
        }

        String line() {
            return sounds.isEmpty() ? term : term + "\t" + sounds;
        }
    }

    static String clean(final String text) {
        final String one = text.replaceAll("[\\p{Cntrl}\\s]+", " ").trim();
        return one.length() <= MAX_LENGTH ? one : one.substring(0, MAX_LENGTH).trim();
    }

    public static List<Entry> load(final SharedPreferences prefs) {
        return parse(prefs.getString(PREF, ""));
    }

    public static void save(final SharedPreferences prefs, final List<Entry> entries) {
        prefs.edit().putString(PREF, format(entries)).apply();
    }

    /** What the voice process gets: one line for each entry. */
    public static ArrayList<String> lines(final SharedPreferences prefs) {
        final ArrayList<String> out = new ArrayList<>();
        for (final Entry entry : load(prefs)) out.add(entry.line());
        return out;
    }

    /** [text] may come from a file: anything odd or too much is left out. */
    public static List<Entry> parse(final String text) {
        List<Entry> out = new ArrayList<>();
        for (final String line : text.split("\n")) {
            final String[] part = line.split("\t", 2);
            out = with(out, new Entry(part[0], part.length > 1 ? part[1] : ""));
        }
        return out;
    }

    public static String format(final List<Entry> entries) {
        final StringBuilder out = new StringBuilder();
        for (final Entry entry : entries) out.append(entry.line()).append('\n');
        return out.toString();
    }

    /** [entries] with [added], in place of one for the same term. No change once the list is full. */
    public static List<Entry> with(final List<Entry> entries, final Entry added) {
        final List<Entry> out = new ArrayList<>(entries);
        if (added.term.isEmpty()) return out;
        for (int i = 0; i < out.size(); i++) {
            if (same(out.get(i), added)) {
                out.set(i, added);
                return out;
            }
        }
        if (out.size() < MAX) out.add(added);
        return out;
    }

    public static List<Entry> without(final List<Entry> entries, final Entry removed) {
        final List<Entry> out = new ArrayList<>(entries);
        out.removeIf(e -> same(e, removed));
        return out;
    }

    private static boolean same(final Entry a, final Entry b) {
        return a.term.toLowerCase(Locale.ROOT).equals(b.term.toLowerCase(Locale.ROOT));
    }
}
