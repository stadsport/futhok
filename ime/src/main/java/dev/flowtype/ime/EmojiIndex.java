package dev.flowtype.ime;

import android.content.Context;
import android.graphics.Paint;
import android.os.Handler;
import android.os.Looper;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The emoji and their search, read once from the app's own files and checked against what this
 * phone's font can draw. That takes a moment, so it happens in the background.
 */
public final class EmojiIndex {
    public final EmojiSet set;
    public final EmojiSearch search;

    private EmojiIndex(final EmojiSet set, final EmojiSearch search) {
        this.set = set;
        this.search = search;
    }

    // Used on the main thread only.
    private static EmojiIndex sIndex;
    private static List<Consumer<EmojiIndex>> sWaiting;

    /** The index, or null if it has not been read yet. */
    public static EmojiIndex ifRead() {
        return sIndex;
    }

    /** Hands the index to [ready] on the main thread: at once if it was read before. */
    public static void get(final Context context, final Consumer<EmojiIndex> ready) {
        if (sIndex != null) {
            ready.accept(sIndex);
            return;
        }
        if (sWaiting != null) {
            sWaiting.add(ready);
            return;
        }
        sWaiting = new ArrayList<>();
        sWaiting.add(ready);
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            final Paint paint = new Paint();
            final EmojiSet set = EmojiSet.parse(lines(app, "emoji/emoji.txt"), paint::hasGlyph);
            final EmojiIndex index = new EmojiIndex(set,
                    new EmojiSearch(set, lines(app, "emoji/keywords.txt"),
                            lines(app, "emoji/not-suggested.txt")));
            new Handler(Looper.getMainLooper()).post(() -> {
                sIndex = index;
                final List<Consumer<EmojiIndex>> waiting = sWaiting;
                sWaiting = null;
                for (final Consumer<EmojiIndex> w : waiting) w.accept(index);
            });
        }, "emoji-index").start();
    }

    private static List<String> lines(final Context context, final String asset) {
        final List<String> lines = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                context.getAssets().open(asset), StandardCharsets.UTF_8))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) lines.add(line);
        } catch (IOException e) {
            throw new IllegalStateException("the app ships without " + asset, e);
        }
        return lines;
    }
}
