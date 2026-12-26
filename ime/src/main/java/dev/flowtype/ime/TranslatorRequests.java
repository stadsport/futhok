package dev.flowtype.ime;

import dev.flowtype.voice.client.VoiceProtocol.Translation;

/**
 * When the translator asks for a translation: once typing pauses, and only for the newest text.
 * Nothing is kept but the text on the way.
 */
public final class TranslatorRequests {
    /** The voice process ({@code TranslatorClient}). */
    public interface Service {
        void warm();
        void translate(String text, String from, String to);
        void cancel();
        void disconnect();
    }

    public interface Listener {
        /** The translation shown is of an older text: another one is coming. */
        void onWaiting();
        /** The box is empty, so there is nothing to show. */
        void onNothing();
        void onTranslated(String text, Translation outcome);
    }

    /** Runs {@code action} after {@code delayMs}; the result takes it back. */
    public interface Timer {
        Runnable after(long delayMs, Runnable action);
    }

    /**
     * In 52 practice sentences typed on the Fold7, 0.7% of the gaps between taps were longer than this,
     * and 0.3% longer than 500 ms: waiting longer saves next to nothing.
     */
    static final long PAUSE_MS = 400;

    private final Service mService;
    private final Listener mListener;
    private final Timer mTimer;
    private String mFrom;
    private String mTo;
    private String mText = "";
    /** The text last sent to be translated, or null. */
    private String mAsked;
    private boolean mAnswered;
    private boolean mHeld;
    private Runnable mTakeBack;

    public TranslatorRequests(final Service service, final Listener listener, final Timer timer) {
        mService = service;
        mListener = listener;
        mTimer = timer;
    }

    /** The translator opens: the model loads while the user types. */
    public void open(final String from, final String to) {
        mFrom = from;
        mTo = to;
        mText = "";
        mAsked = null;
        mService.warm();
    }

    public void setLanguages(final String from, final String to) {
        mFrom = from;
        mTo = to;
        again();
    }

    public void onText(final String text) {
        final String trimmed = text.trim();
        if (trimmed.equals(mText)) return; // a space or a moved cursor changes nothing
        mText = trimmed;
        takeBack();
        if (trimmed.isEmpty()) {
            mService.cancel();
            mListener.onNothing();
            return;
        }
        mListener.onWaiting();
        mAnswered = false;
        askSoon();
    }

    private void askSoon() {
        if (mHeld) return;
        mTakeBack = mTimer.after(PAUSE_MS, () -> {
            mTakeBack = null;
            mAsked = mText;
            mService.translate(mText, mFrom, mTo);
        });
    }

    /**
     * While the user dictates, nothing is asked. The voice process drops a translation when a
     * dictation starts, so one without an answer is asked for again afterwards.
     */
    public void setHeld(final boolean held) {
        if (held == mHeld) return;
        mHeld = held;
        takeBack();
        if (!held && !mText.isEmpty() && !mAnswered) askSoon();
    }

    /** Asks again for the text there is, as when the view that showed the answer is gone. */
    public void again() {
        final String text = mText;
        mText = "";
        mAsked = null;
        onText(text);
    }

    /** An answer from the voice process. One to a text typed past is of no use. */
    public void onAnswer(final String text, final Translation outcome) {
        if (mText.isEmpty() || mTakeBack != null || !mText.equals(mAsked)) return;
        mAnswered = true;
        mListener.onTranslated(text, outcome);
    }

    /** The translator closes: the text is forgotten and the voice process let go. */
    public void close() {
        takeBack();
        mText = "";
        mAsked = null;
        mService.disconnect();
    }

    private void takeBack() {
        if (mTakeBack != null) mTakeBack.run();
        mTakeBack = null;
    }
}
