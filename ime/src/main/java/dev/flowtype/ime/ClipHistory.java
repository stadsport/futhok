package dev.flowtype.ime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The texts copied last, newest first, in memory only: at most {@link #MAX}, each for an hour.
 * Nothing here writes to a file or a log, and nothing may (AboutPagesTest).
 */
public final class ClipHistory {
    public static final int MAX = 20;
    public static final long KEEP_MS = 60 * 60 * 1000;
    /** Longer texts are left out rather than cut short. */
    public static final int MAX_LENGTH = 50_000;

    private static final class Clip {
        final String text;
        final long at;

        Clip(final String text, final long at) {
            this.text = text;
            this.at = at;
        }
    }

    private final List<Clip> mClips = new ArrayList<>();
    /** The kept text that is also on Android's clipboard now, or null. */
    private String mOnClipboard;

    /** Something was copied. [text] is null if it isn't text or isn't ours to read. */
    public void copied(final CharSequence text, final boolean sensitive, final boolean privateField,
            final long now) {
        forgetOld(now);
        mOnClipboard = null;
        if (text == null || sensitive || privateField || text.length() > MAX_LENGTH) return;
        final String copy = text.toString();
        if (copy.trim().isEmpty()) return;
        remove(copy);
        mClips.add(0, new Clip(copy, now));
        if (mClips.size() > MAX) mClips.remove(MAX);
        mOnClipboard = copy;
    }

    /**
     * An app emptied the clipboard, as password managers do a little after copying a password. Not
     * all of them mark it as sensitive, so what was on the clipboard is forgotten here too.
     */
    public void clipboardEmptied() {
        if (mOnClipboard != null) remove(mOnClipboard);
        mOnClipboard = null;
    }

    public List<String> texts(final long now) {
        forgetOld(now);
        final List<String> texts = new ArrayList<>();
        for (final Clip clip : mClips) texts.add(clip.text);
        return Collections.unmodifiableList(texts);
    }

    public void remove(final String text) {
        mClips.removeIf(clip -> clip.text.equals(text));
    }

    public void clear() {
        mClips.clear();
        mOnClipboard = null;
    }

    public void forgetOld(final long now) {
        mClips.removeIf(clip -> now - clip.at >= KEEP_MS);
        if (mClips.isEmpty()) mOnClipboard = null;
    }

    /** How long until the oldest text is an hour old, or -1 with none. */
    public long nextForgetIn(final long now) {
        return mClips.isEmpty() ? -1
                : Math.max(0, mClips.get(mClips.size() - 1).at + KEEP_MS - now);
    }
}
