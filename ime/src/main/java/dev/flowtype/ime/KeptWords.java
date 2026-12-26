package dev.flowtype.ime;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * Words the user took back from autocorrect: typed, changed by the keyboard, and restored with
 * backspace, or picked from the strip against a correction. Such a word isn't changed again
 * (docs/phases/phase-9.md, task 4). Picking another suggestion for it later lets it go.
 *
 * <p>These are learned words: they live in the app's files beside the typing history, are saved only
 * from fields that allow learning, and go with the learned words on export, import and delete
 * ({@link LearnedWordsArchive}). At most {@link #MOST}, the oldest making room.
 *
 * <p>Each language has its own: a word kept in English is still corrected in Spanish. In the file a
 * word of another language than English has the language before it, as in {@code es:solo}.
 */
public final class KeptWords {
    /** In the app's files. One word a line, oldest first. */
    public static final String FILE = "flowtype-kept-words.txt";
    static final int MOST = 300;
    static final int LONGEST = 48;

    private static final KeptWords NONE = new KeptWords(null);
    private static KeptWords sCurrent = NONE;

    private final File mFile;
    private final LinkedHashSet<String> mWords = new LinkedHashSet<>();
    private boolean mLoaded;

    KeptWords(final File file) {
        mFile = file;
    }

    /** The list for this phone, or an empty one that keeps nothing before the first unlock. */
    public static synchronized KeptWords get(final Context context) {
        if (!FlowPrefs.isUnlocked(context)) return NONE;
        if (sCurrent == NONE) {
            sCurrent = new KeptWords(new File(context.getApplicationContext().getFilesDir(), FILE));
        }
        return sCurrent;
    }

    /** The list last given out by {@link #get}; empty until then. For code without a context. */
    public static synchronized KeptWords current() {
        return sCurrent;
    }

    /** How a word is kept: in lowercase. Null for what is never kept. */
    static String key(final String typed) {
        if (typed == null) return null;
        final String word = typed.trim().toLowerCase(Locale.ROOT);
        if (word.isEmpty() || word.length() > LONGEST) return null;
        for (int i = 0; i < word.length(); ) {
            final int c = word.codePointAt(i);
            if (!Character.isLetter(c) && c != '\'' && c != '-') return null;
            i += Character.charCount(c);
        }
        return word;
    }

    /** What goes before a word of this language in the list: nothing for English or none. */
    static String tag(final Locale locale) {
        final String language = locale == null ? "" : locale.getLanguage();
        return language.matches("[a-z]{2,3}") && !language.equals("en") ? language + ":" : "";
    }

    static String key(final String typed, final Locale locale) {
        final String word = key(typed);
        return word == null ? null : tag(locale) + word;
    }

    /** A line of the file, which may name a language. Null for what is never kept. */
    static String line(final String line) {
        final String text = line == null ? "" : line.trim();
        final int colon = text.indexOf(':');
        if (colon < 0) return key(text);
        final String language = text.substring(0, colon), word = key(text.substring(colon + 1));
        return word == null || !language.matches("[a-z]{2,3}") || language.equals("en")
                ? null : language + ":" + word;
    }

    private void load() {
        if (mLoaded || mFile == null) return;
        mLoaded = true;
        mWords.clear();
        try {
            if (!mFile.isFile()) return;
            for (final String line : Files.readAllLines(mFile.toPath(), StandardCharsets.UTF_8)) {
                final String word = line(line);
                if (word != null) mWords.add(word);
            }
            trim();
        } catch (IOException | RuntimeException e) {
            mWords.clear();
        }
    }

    private void trim() {
        final Iterator<String> oldest = mWords.iterator();
        while (mWords.size() > MOST) {
            oldest.next();
            oldest.remove();
        }
    }

    private void save() {
        if (mFile == null) return;
        try {
            if (mWords.isEmpty()) {
                Files.deleteIfExists(mFile.toPath());
                return;
            }
            final File next = new File(mFile.getPath() + ".new");
            Files.write(next.toPath(), mWords, StandardCharsets.UTF_8);
            Files.move(next.toPath(), mFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            // Kept for this session only.
        }
    }

    public boolean has(final String typed) {
        return has(typed, null);
    }

    public void keep(final String typed) {
        keep(typed, null);
    }

    public void forget(final String typed) {
        forget(typed, null);
    }

    /** Whether the word is kept in this language; null is English. */
    public synchronized boolean has(final String typed, final Locale locale) {
        final String word = key(typed, locale);
        if (word == null || mFile == null) return false;
        load();
        return mWords.contains(word);
    }

    /** Keeps the word, as the newest. */
    public synchronized void keep(final String typed, final Locale locale) {
        final String word = key(typed, locale);
        if (word == null || mFile == null) return;
        load();
        mWords.remove(word);
        mWords.add(word);
        trim();
        save();
    }

    /** Lets the word be corrected again. */
    public synchronized void forget(final String typed, final Locale locale) {
        final String word = key(typed, locale);
        if (word == null || mFile == null) return;
        load();
        if (mWords.remove(word)) save();
    }

    /** Adds the words of an export to those here. */
    public synchronized void addAll(final List<String> lines) {
        if (mFile == null) return;
        load();
        for (final String line : lines) {
            final String word = line(line);
            if (word != null && !mWords.contains(word)) mWords.add(word);
        }
        trim();
        save();
    }

    /** Reads the file again, after it was deleted or replaced. */
    public synchronized void reload() {
        mLoaded = false;
        mWords.clear();
    }

    synchronized List<String> all() {
        load();
        return new ArrayList<>(mWords);
    }
}
