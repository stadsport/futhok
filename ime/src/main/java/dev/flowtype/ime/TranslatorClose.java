package dev.flowtype.ime;

/**
 * What the translator's X does. With a text in the box a press only empties it and turns the X red; a
 * press on the red X closes the translator. A new text turns it grey again. With nothing to clear, one
 * press closes. Plain logic, no Android.
 */
final class TranslatorClose {
    private boolean mCleared;

    /** Whether a press on the X with [text] in the box closes, rather than clears. */
    static boolean closes(final String text) {
        return text.isEmpty();
    }

    /** The X has cleared the box. Said afterwards: a word being typed is finished first, which is a new text. */
    void onCleared() {
        mCleared = true;
    }

    /** The box holds [text] now. */
    void onText(final String text) {
        if (!text.isEmpty()) mCleared = false;
    }

    /** The translator opened or closed. */
    void reset() {
        mCleared = false;
    }

    /** The text was cleared with the X, and none came since. */
    boolean isRed() {
        return mCleared;
    }
}
