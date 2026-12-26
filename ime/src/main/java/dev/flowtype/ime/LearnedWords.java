package dev.flowtype.ime;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import com.android.inputmethod.latin.personalization.PersonalizationHelper;
import com.android.inputmethod.latin.personalization.UserHistoryDictionary;
import com.android.inputmethod.latin.utils.ExecutorUtils;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

/**
 * Export, import and wipe of learned words, for the Data &amp; privacy page (task 7).
 *
 * <p>The work runs on the keyboard's dictionary thread, after any edits already queued there, and
 * the keyboard's open typing-history dictionaries are saved (export) or closed and reopened around
 * the file change (import, wipe), so a running keyboard sees the change at once. Settings and the
 * keyboard share one process, which is what makes this direct call possible.
 */
public final class LearnedWords {
    private LearnedWords() {}

    public enum Result { OK, NOT_AN_EXPORT, FAILED }

    /** Called on the main thread. {@code count} is the number of languages, where it applies. */
    public interface Done {
        void done(Result result, int count);
    }

    /** Bytes of learned words on disk, after saving what's in memory. */
    public interface Size {
        void size(long bytes);
    }

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static void run(Runnable task) {
        ExecutorUtils.getBackgroundExecutor(ExecutorUtils.KEYBOARD).execute(task);
    }

    private static void post(Done done, Result result, int count) {
        MAIN.post(() -> done.done(result, count));
    }

    private static File files(Context context) {
        return context.getApplicationContext().getFilesDir();
    }

    private static void saveOpen() {
        for (UserHistoryDictionary dict : PersonalizationHelper.openUserHistoryDictionaries()) {
            dict.flushNow();
        }
    }

    public static void size(Context context, Size result) {
        final File files = files(context);
        run(() -> {
            saveOpen();
            final long bytes = LearnedWordsArchive.size(files);
            MAIN.post(() -> result.size(bytes));
        });
    }

    /** Writes every language's learned words and the vocabulary to {@code out} and closes it. */
    public static void export(Context context, OutputStream out, Done done) {
        final File files = files(context);
        final android.content.SharedPreferences prefs = FlowPrefs.get(context);
        run(() -> {
            try (OutputStream o = out) {
                saveOpen();
                post(done, Result.OK, LearnedWordsArchive.write(files,
                        VocabularyList.format(VocabularyList.load(prefs)), o));
            } catch (IOException | RuntimeException e) {
                post(done, Result.FAILED, 0);
            }
        });
    }

    /**
     * Replaces the learned words with those in an export, adds its vocabulary to what is there, and
     * closes {@code in}.
     */
    public static void importFrom(Context context, InputStream in, Done done) {
        final File files = files(context);
        // Staged beside the learned words, not in the cache folder: files moved from there keep
        // the cache's group, and would be counted as cache.
        final File staging = new File(files, "flowtype-learned-import");
        final android.content.SharedPreferences prefs = FlowPrefs.get(context);
        final KeptWords kept = KeptWords.get(context);
        run(() -> {
            try (InputStream i = in) {
                final String vocabulary = LearnedWordsArchive.read(i, staging);
                final int count = LearnedWordsArchive.learnedFiles(staging).size();
                // Words taken back from autocorrect are added to those here.
                final File keptFile = new File(staging, LearnedWordsArchive.KEPT);
                if (keptFile.isFile()) {
                    kept.addAll(java.nio.file.Files.readAllLines(keptFile.toPath(),
                            java.nio.charset.StandardCharsets.UTF_8));
                }
                // The swap is a few renames in the same folder.
                // An export of the vocabulary alone leaves the learned words.
                if (count > 0) changeFiles(() -> LearnedWordsArchive.swapInto(staging, files));
                List<VocabularyList.Entry> merged = VocabularyList.load(prefs);
                for (VocabularyList.Entry e : VocabularyList.parse(vocabulary)) {
                    merged = VocabularyList.with(merged, e);
                }
                VocabularyList.save(prefs, merged);
                post(done, Result.OK, count);
            } catch (LearnedWordsArchive.NotAnExport e) {
                post(done, Result.NOT_AN_EXPORT, 0);
            } catch (IOException | RuntimeException e) {
                post(done, Result.FAILED, 0);
            } finally {
                LearnedWordsArchive.deleteRecursively(staging);
            }
        });
    }

    /** Deletes every language's learned words. */
    public static void wipe(Context context, Done done) {
        final File files = files(context);
        final KeptWords kept = KeptWords.get(context);
        run(() -> {
            try {
                changeFiles(() -> LearnedWordsArchive.deleteAll(files));
                kept.reload();
                post(done, LearnedWordsArchive.size(files) == 0 ? Result.OK : Result.FAILED, 0);
            } catch (IOException | RuntimeException e) {
                post(done, Result.FAILED, 0);
            }
        });
    }

    private interface FileChange {
        void run() throws IOException;
    }

    private static void changeFiles(FileChange change) throws IOException {
        final List<UserHistoryDictionary> open = PersonalizationHelper.openUserHistoryDictionaries();
        for (UserHistoryDictionary dict : open) dict.closeForFileChange();
        try {
            change.run();
        } finally {
            for (UserHistoryDictionary dict : open) dict.reopenAfterFileChange();
        }
    }
}
