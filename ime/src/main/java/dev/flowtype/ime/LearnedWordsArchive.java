package dev.flowtype.ime;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * The file side of exporting, importing and wiping learned words (task 7). Learned words are
 * LatinIME's typing-history dictionaries: a folder per language in the app's private files,
 * {@code UserHistoryDictionary.<locale>.dict/}. An export is a zip of those folders plus a marker
 * file. Nothing here knows about open dictionaries; {@code PersonalizationHelper} coordinates.
 *
 * <p>Imports are untrusted: entry names must match the dictionary layout exactly (so nothing can
 * be written outside the staging folder), and sizes are capped.
 */
public final class LearnedWordsArchive {
    private LearnedWordsArchive() {}

    /** The file isn't a FlowType export, or is one that was tampered with or is too big. */
    public static final class NotAnExport extends IOException {
        NotAnExport(String reason) { super(reason); }
    }

    /** LatinIME's UserHistoryDictionary.NAME. */
    public static final String PREFIX = "UserHistoryDictionary";
    static final String MARKER = "flowtype-learned-words.txt";
    static final String MARKER_TEXT = "FlowType learned words, format 1\n";
    /** The names and terms for dictation ({@link VocabularyList}); not in older exports. */
    static final String VOCABULARY = "flowtype-vocabulary.txt";
    private static final int MAX_VOCABULARY_BYTES = 64 * 1024;
    /** Words taken back from autocorrect ({@link KeptWords}); not in older exports. */
    static final String KEPT = KeptWords.FILE;
    static final long MAX_TOTAL_BYTES = 64L * 1024 * 1024;
    static final int MAX_ENTRIES = 500;

    /** A language's folder, or a file in it. */
    private static final Pattern ENTRY = Pattern.compile(
            "UserHistoryDictionary\\.[A-Za-z0-9_@-]{1,40}\\.dict(/UserHistoryDictionary\\.[A-Za-z0-9_@-]{1,40}\\.dict(\\.[a-z0-9_]{1,20})?)?/?");

    /** True for a learned-words folder or file name in the app's files. */
    public static boolean isLearned(String name) {
        return name.startsWith(PREFIX + ".") && name.endsWith(".dict");
    }

    /** The learned-words folders (or files) in {@code filesDir}. */
    public static List<File> learnedFiles(File filesDir) {
        List<File> out = new ArrayList<>();
        File[] all = filesDir == null ? null : filesDir.listFiles();
        if (all == null) return out;
        for (File f : all) if (isLearned(f.getName())) out.add(f);
        return out;
    }

    /** Bytes of learned words on disk. */
    public static long size(File filesDir) {
        long total = 0;
        for (File f : learnedFiles(filesDir)) total += sizeOf(f);
        return total + new File(filesDir, KEPT).length();
    }

    private static long sizeOf(File f) {
        if (f.isFile()) return f.length();
        long total = 0;
        File[] children = f.listFiles();
        if (children != null) for (File c : children) total += sizeOf(c);
        return total;
    }

    /**
     * Writes the learned words in {@code filesDir}, and the {@code vocabulary} if there is one, to
     * {@code out} as a zip. Returns the folder count.
     */
    public static int write(File filesDir, String vocabulary, OutputStream out) throws IOException {
        List<File> learned = learnedFiles(filesDir);
        ZipOutputStream zip = new ZipOutputStream(out);
        zip.putNextEntry(new ZipEntry(MARKER));
        zip.write(MARKER_TEXT.getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
        if (!vocabulary.isEmpty()) {
            zip.putNextEntry(new ZipEntry(VOCABULARY));
            zip.write(vocabulary.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        for (File f : learned) add(zip, f, f.getName());
        final File kept = new File(filesDir, KEPT);
        if (kept.isFile()) add(zip, kept, KEPT);
        zip.finish();
        zip.flush();
        return learned.size();
    }

    private static void add(ZipOutputStream zip, File f, String name) throws IOException {
        if (f.isDirectory()) {
            zip.putNextEntry(new ZipEntry(name + "/"));
            zip.closeEntry();
            File[] children = f.listFiles();
            if (children != null) for (File c : children) add(zip, c, name + "/" + c.getName());
            return;
        }
        zip.putNextEntry(new ZipEntry(name));
        try (InputStream in = new FileInputStream(f)) {
            copy(in, zip, Long.MAX_VALUE);
        }
        zip.closeEntry();
    }

    /**
     * Unpacks an export into an empty {@code staging} folder, checking every entry. Throws
     * {@link IOException} with a short reason for anything that isn't a FlowType export. Returns the
     * vocabulary in it, unchecked, or an empty string.
     */
    public static String read(InputStream in, File staging) throws IOException {
        deleteRecursively(staging);
        if (!staging.mkdirs()) throw new IOException("can't create " + staging);
        boolean marked = false;
        String vocabulary = "";
        long total = 0;
        int entries = 0;
        try (ZipInputStream zip = new ZipInputStream(in)) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) {
                if (++entries > MAX_ENTRIES) throw new NotAnExport("too many files");
                String name = e.getName();
                if (name.equals(MARKER)) {
                    BufferedReader r = new BufferedReader(new InputStreamReader(zip, StandardCharsets.UTF_8));
                    marked = (r.readLine() + "\n").equals(MARKER_TEXT);
                    continue;
                }
                if (name.equals(VOCABULARY)) {
                    java.io.ByteArrayOutputStream text = new java.io.ByteArrayOutputStream();
                    copy(zip, text, MAX_VOCABULARY_BYTES);
                    vocabulary = new String(text.toByteArray(), StandardCharsets.UTF_8);
                    continue;
                }
                if (name.equals(KEPT)) {
                    try (OutputStream out = new FileOutputStream(new File(staging, KEPT))) {
                        total += copy(zip, out, MAX_VOCABULARY_BYTES);
                    }
                    continue;
                }
                if (!ENTRY.matcher(name).matches()) throw new NotAnExport("unexpected file");
                File target = new File(staging, name);
                if (e.isDirectory()) {
                    if (!target.isDirectory() && !target.mkdirs()) throw new IOException("can't unpack");
                    continue;
                }
                File parent = target.getParentFile();
                if (!parent.isDirectory() && !parent.mkdirs()) throw new IOException("can't unpack");
                try (OutputStream out = new FileOutputStream(target)) {
                    total += copy(zip, out, MAX_TOTAL_BYTES - total);
                }
            }
        }
        if (!marked) throw new NotAnExport("not a FlowType export");
        return vocabulary;
    }

    /**
     * Replaces the learned words in {@code filesDir} with those in {@code staging}, then deletes
     * {@code staging}. Old ones are moved aside first and put back if a move fails.
     */
    public static void swapInto(File staging, File filesDir) throws IOException {
        File aside = new File(filesDir, "flowtype-learned-aside");
        deleteRecursively(aside);
        if (!aside.mkdirs()) throw new IOException("can't make room");
        List<File> old = learnedFiles(filesDir);
        List<File> moved = new ArrayList<>();
        try {
            for (File f : old) {
                if (!f.renameTo(new File(aside, f.getName()))) throw new IOException("can't move");
                moved.add(f);
            }
            for (File f : learnedFiles(staging)) {
                if (!f.renameTo(new File(filesDir, f.getName()))) throw new IOException("can't move");
            }
        } catch (IOException e) {
            for (File f : learnedFiles(filesDir)) deleteRecursively(f);
            for (File f : moved) new File(aside, f.getName()).renameTo(f);
            throw e;
        } finally {
            deleteRecursively(aside);
            deleteRecursively(staging);
        }
    }

    /** Deletes every learned-words folder in {@code filesDir}. */
    public static void deleteAll(File filesDir) {
        for (File f : learnedFiles(filesDir)) deleteRecursively(f);
        //noinspection ResultOfMethodCallIgnored
        new File(filesDir, KEPT).delete();
    }

    static void deleteRecursively(File f) {
        File[] children = f.listFiles();
        if (children != null) for (File c : children) deleteRecursively(c);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private static long copy(InputStream in, OutputStream out, long limit) throws IOException {
        byte[] buf = new byte[16 * 1024];
        long n = 0;
        for (int r; (r = in.read(buf)) != -1; ) {
            n += r;
            if (n > limit) throw new NotAnExport("too large");
            out.write(buf, 0, r);
        }
        return n;
    }
}
