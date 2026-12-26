package dev.flowtype.ime;

import dev.flowtype.voice.client.CleanupFacts;
import dev.flowtype.voice.client.VoiceProtocol;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Debug builds only: what became of the last dictations, to find why a cleanup did not run or a
 * text was doubled (docs/phases/phase-11.md, task 1). It holds times, counts and states, and the
 * name of the app. It has no place for a word that was said: [Entry] has no text but [Entry#app].
 * In memory only, the last [KEPT], gone with the keyboard's process.
 */
public final class DictationRecord {
    public static final int KEPT = 50;

    /** Set for debug builds; when off, nothing is kept. */
    public static volatile boolean sOn;

    /** How a dictation ended. */
    public enum Ended {
        /** Its text is in the field. */
        DONE,
        ERROR,
        /** It was "delete that" or "undo that". */
        COMMAND,
        /** It changed the dictation before it. */
        EDIT,
        /** The user typed, swiped, picked a suggestion or pasted. */
        TYPED,
        /** Backspace, Enter or another key that pauses. */
        PAUSED,
        /** The app reported a cursor the keyboard did not expect. */
        CURSOR,
        /** The keyboard closed. */
        HIDDEN,
        OTHER_FIELD,
        SCREEN_OFF,
    }

    /** What went into the field in the end. */
    public enum Wrote {
        NOTHING,
        /** The raw text. */
        AS_SAID,
        /** The clean text, in place of the raw text. */
        CLEAN,
        /** The raw text was no longer before the cursor, so the field was left alone. */
        FIELD_CHANGED,
    }

    public static final class Entry {
        /** The clock's time at the start, in milliseconds. */
        public long at;
        public String app = "";
        public boolean cleanupAsked;
        /** From the start until the stop, from the stop to the raw text, and from there to the cleanup; -1 when there was none. */
        public int listenMs = -1;
        public int finalMs = -1;
        public int cleanMs = -1;
        public int words;
        /** Null when no cleanup was asked for or it never got that far. */
        public VoiceProtocol.Cleanup outcome;
        /** The keyboard gave up waiting for the voice process. */
        public boolean gaveUp;
        public CleanupFacts facts;
        /** After the keyboard gave up: when the answer came after all, and what it was. -1 when it never did. */
        public int lateMs = -1;
        public VoiceProtocol.Cleanup lateOutcome;
        public Ended ended;
        /** It ended while the raw text was waiting for its cleanup. */
        public boolean whileCleaning;
        public Wrote wrote = Wrote.NOTHING;
        /** What made the keyboard forget this dictation, so that "delete that" no longer reaches it; null while it is remembered. */
        public Ended forgot;
        /** How often the app restarted input in the same field meanwhile. */
        public int restarts;
        /** Writes after which the field did not read as expected, and those that left the text twice. */
        public int astray;
        public int doubled;

        long mStarted;
        long mStopped;
        long mFinal;

        /** One line for the debug screen. */
        public String line() {
            final StringBuilder out = new StringBuilder(String.format(Locale.ROOT, "%tT %s: ", at, app));
            out.append(ended).append(whileCleaning ? " while cleaning" : "").append(", wrote ").append(wrote);
            out.append(String.format(Locale.ROOT, ", %d words, listened %d ms, raw after %d ms", words, listenMs, finalMs));
            if (!cleanupAsked) out.append(", no cleanup asked");
            if (outcome != null) out.append(", ").append(outcome).append(gaveUp ? " (keyboard gave up)" : "").append(" after ").append(cleanMs).append(" ms");
            if (lateOutcome != null) out.append(", then ").append(lateOutcome).append(" came after ").append(lateMs).append(" ms");
            if (facts != null) out.append(" [").append(facts).append("]");
            if (forgot != null) out.append(", forgotten by ").append(forgot);
            if (restarts > 0) out.append(", input restarted ").append(restarts).append("x");
            if (astray > 0) out.append(", field not as expected ").append(astray).append("x");
            if (doubled > 0) out.append(", TEXT DOUBLED ").append(doubled).append("x");
            return out.toString();
        }
    }

    private static final ArrayDeque<Entry> sEntries = new ArrayDeque<>();

    private DictationRecord() {}

    /** A new entry for a dictation in [field], or null when off. */
    static Entry begin(final String field, final boolean cleanupAsked) {
        if (!sOn) return null;
        final Entry entry = new Entry();
        entry.at = System.currentTimeMillis();
        entry.mStarted = System.nanoTime();
        // "package/id/name/type": only the app.
        final int slash = field.indexOf('/');
        entry.app = slash < 0 ? field : field.substring(0, slash);
        entry.cleanupAsked = cleanupAsked;
        synchronized (sEntries) {
            sEntries.addLast(entry);
            while (sEntries.size() > KEPT) sEntries.removeFirst();
        }
        return entry;
    }

    static int since(final long nanos) {
        return (int) ((System.nanoTime() - nanos) / 1_000_000);
    }

    /** The newest last. */
    public static List<Entry> entries() {
        synchronized (sEntries) {
            return new ArrayList<>(sEntries);
        }
    }

    public static List<String> lines() {
        final List<String> out = new ArrayList<>();
        for (final Entry entry : entries()) out.add(entry.line());
        return out;
    }

    public static void clear() {
        synchronized (sEntries) {
            sEntries.clear();
        }
    }
}
