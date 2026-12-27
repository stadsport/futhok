package dev.flowtype.ime;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.BroadcastReceiver;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import dev.flowtype.voice.client.CleanupFacts;
import dev.flowtype.voice.client.VoiceClient;
import dev.flowtype.voice.client.VoiceProtocol;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

/**
 * The suggestion strip's mic key (docs/phases/phase-3.md, tasks 4 and 5): when it shows, what it
 * does, and how the text goes into the field. Holding it enters voice mode, where taps start and
 * stop listening, and holding it again leaves ({@link VoiceBar}). The microphone itself is in the ":voice"
 * process; the keyboard only gets text back. It never asks for the microphone permission: a tap
 * without it opens FlowType's settings, which do.
 *
 * While listening, the text so far is underlined (composing) text, fitted to what is around the
 * cursor ({@link DictationText}); the final text takes its place. Typing or moving the cursor
 * ends the session and keeps the underlined text; so does the keyboard closing (folding the phone
 * closes it too), moving to another field, or the screen going off.
 *
 * With cleanup on (docs/phases/phase-4.md, task 4), the final text stays underlined while the
 * voice process cleans it, then the clean text takes its place in one step. Until the user does
 * anything else, backspace or the strip's chip puts back what was said ({@link #undo}). Text is only
 * ever replaced after reading back from the app that it is still there.
 *
 * "Delete that" and "undo that", dictated on their own, act on the last dictation (task 6). It is
 * known only until the user types, moves the cursor or leaves the field, so typed text is never
 * touched. Without a last dictation they are ordinary text. The same goes for changes to it
 * ({@link SpokenEdit}): clear ones are made at once, and for what only may be one the words are
 * written as text with a button, {@link #applyEdit}, to have the cleanup model work them in.
 */
public final class Dictation {
    /** The Voice Dictation page's Dictation switch. On by default. */
    public static final String PREF_DICTATION = "flow_dictation";
    /** The Voice Dictation page's Clean up switch. On by default. */
    public static final String PREF_CLEANUP = "flow_dictation_cleanup";
    /**
     * The Voice Dictation page's Push to Talk switch. On by default. With it, the key is held while
     * talking: letting go ends the dictation, and voice mode closes once its text is in.
     */
    public static final String PREF_PUSH_TO_TALK = "flow_dictation_push_to_talk";
    public static final boolean PUSH_TO_TALK_DEFAULT = true;
    /**
     * The Voice Dictation page's choice of what the mic key does, the same wherever the key is:
     * a tap opens voice mode ({@link #MIC_TAP}), a hold does ({@link #MIC_HOLD}), or the key is
     * held while talking ({@link #MIC_TALK}). In voice mode opened by a tap or a hold, a tap
     * stops and starts listening and a hold closes it. Until it is chosen it follows the Push to
     * Talk switch it replaced.
     */
    public static final String PREF_MIC_KEY = "flow_dictation_mic_key";
    public static final String MIC_TAP = "tap", MIC_HOLD = "hold", MIC_TALK = "talk";

    public static String micKey(final android.content.SharedPreferences prefs) {
        return micKey(prefs.getString(PREF_MIC_KEY, null),
                prefs.getBoolean(PREF_PUSH_TO_TALK, PUSH_TO_TALK_DEFAULT));
    }

    /** What the mic key does: as chosen, or by the Push to Talk switch of before. */
    public static String micKey(final String chosen, final boolean pushToTalk) {
        if (MIC_TAP.equals(chosen) || MIC_HOLD.equals(chosen) || MIC_TALK.equals(chosen)) {
            return chosen;
        }
        return pushToTalk ? MIC_TALK : MIC_HOLD;
    }
    /** In ":models", which the keyboard module does not include; the app's tests check the name. */
    public static final String READINESS_CLASS = "dev.flowtype.models.SpeechReadiness";
    /** The same for the model that cleans up the text, which the Lite bundle doesn't have. */
    public static final String CLEANUP_READINESS_CLASS = "dev.flowtype.models.CleanupReadiness";
    /** The same for a language with a speech model of its own ({@link VoiceProtocol#OWN_SPEECH_MODEL}). */
    public static final String LANGUAGE_READINESS_CLASS = "dev.flowtype.models.LanguageReadiness";
    /** Opens the Voice models page; the same name as ModelDownloads.EXTRA_OPEN_PAGE. */
    public static final String EXTRA_OPEN_VOICE_PAGE = "dev.flowtype.models.OPEN_PAGE";
    /** Asks for the microphone as soon as the page opens. */
    public static final String EXTRA_ASK_MICROPHONE = "dev.flowtype.settings.ASK_MICROPHONE";

    public enum State { IDLE, STARTING, LISTENING, BUSY, ERROR }

    /** What a screen reader tells the user, who can't see the bar and the text change. */
    public enum Said {
        /** The microphone is on. */
        LISTENING,
        /** It is off again, and the text is on its way. */
        HEARD,
        /** The last dictation is being worked into the one before it. */
        WORKING_IN,
        NOTHING, ADDED,
        /** Added, and different from what was said, which can be put back. */
        CLEANED,
        /** The last dictation now reads differently. */
        CHANGED,
        PUT_BACK, DELETED,
        /** This one may be about the one before it: there is a button for that. */
        MAY_EDIT,
        /** Ended by something else than the key. */
        STOPPED,
        /** Voice mode was closed. */
        CLOSED
    }

    /** The keyboard's side: the key's look and the field. Called on the main thread. */
    public interface Host {
        void onDictationState(State state, float level);
        /** Voice mode was entered or left. */
        void onVoiceMode(boolean on);
        /** For screen readers; [text] is what is in the field now, or "". */
        void say(Said what, String text);
        /** Ends the word being typed, so the dictated text comes after it. */
        void prepare();
        CharSequence textBefore(int length);
        CharSequence textAfter(int length);
        /** Shows [text] as composing text, in place of what was shown before. */
        void show(String text);
        /** Puts [text] in the field in place of the composing text. */
        void commit(String text);
        /** Leaves the composing text in the field as it is. */
        void keep();
        /** Whether the dictionary has this lower-case word. */
        boolean isLowerCaseWord(String word);
        /** [text] with "heart emoji" and the like as the emoji ({@link EmojiSpeech}). */
        String withEmoji(String text);
        boolean wantsCleanup();
        /** The language spoken, if it needs a speech model of its own, such as "zh"; else null. */
        String ownLanguage();
        /** Whether the model for [language] is here and works. */
        boolean languageReady(String language);
        /** Whether the field has only one line, like a search box. */
        boolean isSingleLine();
        /** Whether the field is for web addresses, like a browser's address bar. */
        boolean isAddress();
        /** The user's own names and terms ({@link VocabularyList#lines}). */
        java.util.ArrayList<String> vocabulary();
        /** Whether the app says [text] is right before the cursor. Asks the app, not a cache. */
        boolean holds(String text);
        /** Puts [text] in place of [old], which is right before the cursor. */
        void replace(String old, String text);
        /** Offers to put back [raw], what was said before the cleanup; null takes the offer away. */
        void offerUndo(String raw);
        /** Offers to work the last dictation into the one before it, or takes the offer away. */
        void offerEdit(boolean offer);
    }

    /** The voice session, in the ":voice" process. */
    interface Session {
        /** Starts loading the models, without listening. */
        void warm(boolean cleanUp, String language);
        /** [clip] is for debug builds: a file to play instead of the microphone, or null. */
        void start(boolean cleanUp, boolean singleLine, java.util.ArrayList<String> vocabulary,
                String language, String clip);
        /** Cleans [text] without listening; the answer comes as for a dictation. */
        void rework(String text, boolean singleLine, java.util.ArrayList<String> vocabulary);
        void stop();
        void cancel();
        void disconnect();
    }

    /** Android's side, which unit tests replace. */
    interface Env {
        boolean hasMicrophone();
        void openSettings(boolean askMicrophone);
        void tell(int message);
        void later(Runnable task, long delayMs);
        void cancelLater(Runnable task);
        /** Calls [onScreenOff] when the screen goes off, while [on]. */
        void watchScreen(boolean on, Runnable onScreenOff);
    }

    /** How long the key shows a problem. */
    static final long ERROR_MS = 3_000;
    /**
     * How long the raw text waits, underlined, for its clean text. Past this it is let go, so the user
     * is not held up; the clean text is still put in its place if it comes within [LATE_MS] and
     * nothing else was done meanwhile (docs/phases/phase-11.md, decision 2).
     */
    static final long CLEANING_MS = 3_000;
    /** After [CLEANING_MS]: how much longer a clean text is still used. The voice process gives up at 10 s in all. */
    static final long LATE_MS = 7_000;
    /** How long "Apply as edit" waits for the model. */
    static final long REWORK_MS = 5_000;

    /**
     * Whether [editor] is for web addresses. Browsers' address bars are mostly used to search, so
     * dictation goes in as one would type a search ({@link DictationText#fitSearch}): at once, when it is
     * finished. The browser completes what is typed there, which text that still changes would upset, and
     * a few words need no cleanup.
     */
    public static boolean isAddress(final android.view.inputmethod.EditorInfo editor) {
        return editor != null && isAddress(editor.inputType);
    }

    static boolean isAddress(final int inputType) {
        return (inputType & (android.text.InputType.TYPE_MASK_CLASS
                | android.text.InputType.TYPE_MASK_VARIATION))
                == (android.text.InputType.TYPE_CLASS_TEXT
                        | android.text.InputType.TYPE_TEXT_VARIATION_URI);
    }

    private boolean wantsCleanup() {
        return mHost.wantsCleanup() && !mHost.isAddress();
    }

    /**
     * Whether the key shows. [fieldAllows] is false in password and email fields,
     * fields of other types, and fields whose app asks for no mic key (upstream's InputAttributes).
     */
    public static boolean keyWanted(final SharedPreferences prefs, final boolean fieldAllows,
            final BooleanSupplier speechReady) {
        return prefs.getBoolean(PREF_DICTATION, true) && fieldAllows && speechReady.getAsBoolean();
    }

    /** Whether [editor] is a text field of one line, like a search box or an email's subject. */
    public static boolean isSingleLine(final android.view.inputmethod.EditorInfo editor) {
        return editor != null && isSingleLine(editor.inputType);
    }

    static boolean isSingleLine(final int inputType) {
        return (inputType & android.text.InputType.TYPE_MASK_CLASS) == android.text.InputType.TYPE_CLASS_TEXT
                && (inputType & (android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
                        | android.text.InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE)) == 0;
    }

    private static final java.util.Map<String, Predicate<Context>> sReadiness =
            new java.util.concurrent.ConcurrentHashMap<>();

    /** Whether a speech model is installed and passed its self-test. Reads two small files. */
    public static boolean speechReady(final Context context) {
        return ready(READINESS_CLASS, context);
    }

    /** Whether dictation can be cleaned up here: the switch is on and a model for it works. */
    public static boolean cleanupReady(final SharedPreferences prefs, final Context context) {
        return prefs.getBoolean(PREF_CLEANUP, true) && ready(CLEANUP_READINESS_CLASS, context);
    }

    /** Whether the speech model for [language] is installed and works. */
    @SuppressWarnings("unchecked")
    public static boolean languageReady(final Context context, final String language) {
        try {
            return ((java.util.function.BiPredicate<Context, String>)
                    Class.forName(LANGUAGE_READINESS_CLASS).getDeclaredConstructor().newInstance())
                    .test(context, language);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    @SuppressWarnings("unchecked")
    private static boolean ready(final String name, final Context context) {
        try {
            Predicate<Context> readiness = sReadiness.get(name);
            if (readiness == null) {
                readiness = (Predicate<Context>) Class.forName(name)
                        .getDeclaredConstructor().newInstance();
                sReadiness.put(name, readiness);
            }
            return readiness.test(context);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    /** For checks in debug builds: the next session reads this clip instead of the microphone. */
    public static volatile String sDebugClip;

    private final Host mHost;
    private final Session mSession;
    private final Env mEnv;
    private State mState = State.IDLE;
    /** The mic key was held: taps on it start and stop listening until it is left. */
    private boolean mMode;
    /** The key was tapped while the last text was being cleaned: listen again after that. */
    private boolean mAgain;
    /** Push to talk: the key was let go, and voice mode closes once the text is in. */
    private boolean mCloseWhenDone;
    /** A session is running in ":voice". */
    private boolean mActive;
    /** The field the session started in, and the text around the cursor there. */
    private String mField;
    private CharSequence mBefore = "";
    private CharSequence mAfter = "";
    /** The last dictation is right before the cursor and ends in a list: what comes next is no part of its last item. */
    private boolean mAfterList;
    /** The session's latest text, and whether it is shown as composing text. */
    private String mLatest = "";
    private boolean mShowing;
    /** What is shown as composing text. */
    private String mShown = "";
    /** The final text is in the field, still underlined, and its clean text is on the way. */
    private boolean mCleaning;
    /** The last cleanup, while it can be undone: the clean text in the field and what was said. */
    private String mClean;
    private String mSaid;
    /** The last dictation, for the spoken commands: as it is in the field, and as it was said. */
    private String mLastShown;
    private String mLastSaid;
    /** It was taken out by "delete that"; mLastShown is what "undo that" puts back. */
    private boolean mLastDeleted;

    /** After "scratch that": the last dictation as it was, and what of it is still in the field. */
    private String mTakenBack;
    private String mKept;
    /** The dictation before the last, while the last can be worked into it. */
    private String mBeforeLast;
    /** Both of them, as they are in the field, while the cleanup model works on them. */
    private String mReworking;
    private String mReworkingSaid;

    private final Runnable mClearError = () -> {
        if (mState == State.ERROR) set(State.IDLE, 0f);
    };
    /** Debug builds: the record of the dictation in progress, of the one that just ended, and of one given up on. */
    private DictationRecord.Entry mEntry;
    private DictationRecord.Entry mJustEnded;
    private DictationRecord.Entry mGaveUpOn;
    /** The record of the last dictation while the keyboard remembers it, and of one it just forgot. */
    private DictationRecord.Entry mRemembered;
    private DictationRecord.Entry mJustForgot;

    private final Runnable mScreenOff = () -> {
        interrupt();
        mark(DictationRecord.Ended.SCREEN_OFF);
    };
    /** The raw text that was let go, in the field as it is, while its clean text may still come. */
    private String mLate;
    private final Runnable mLateOver = this::forgetLate;
    private final Runnable mCleaningLate = () -> {
        if (mEntry != null) mEntry.gaveUp = true;
        mGaveUpOn = mEntry;
        // After "scratch that" the text in the field is more than this dictation: no late swap.
        final String waiting = mTakenBack == null ? fitted(mLatest) : null;
        onCleaned(mLatest, VoiceProtocol.Cleanup.TIMED_OUT);
        awaitLate(waiting);
    };

    private void awaitLate(final String waiting) {
        // Not if that began another dictation, or the app changed the text.
        if (waiting == null || mActive || !waiting.equals(mLastShown)) return;
        mLate = waiting;
        mEnv.later(mLateOver, LATE_MS);
    }

    private void forgetLate() {
        if (mLate == null) return;
        mLate = null;
        mGaveUpOn = null;
        mEnv.cancelLater(mLateOver);
    }

    /** The clean text for the raw text that was let go came after all. */
    private void onLate(final String cleaned, final VoiceProtocol.Cleanup outcome, final CleanupFacts facts) {
        final String said = mLate;
        final DictationRecord.Entry entry = mGaveUpOn;
        forgetLate();
        if (entry != null) {
            entry.facts = facts;
            entry.lateMs = DictationRecord.since(entry.mFinal);
            entry.lateOutcome = outcome;
        }
        if (said == null || outcome != VoiceProtocol.Cleanup.CLEANED) return;
        final String clean = fitted(cleaned);
        if (clean.isEmpty() || clean.equals(said) || !mHost.holds(said)) return;
        mHost.replace(said, clean);
        if (entry != null) entry.wrote = DictationRecord.Wrote.CLEAN;
        final String words = asSaid(mLatest);
        remember(clean, words);
        mHost.say(Said.CLEANED, clean);
        offerUndoOf(clean, words);
    }
    private final Runnable mReworkLate = () -> onReworked("", VoiceProtocol.Cleanup.TIMED_OUT);

    public Dictation(final Context context, final Host host) {
        this(host, new Client(context), new AndroidEnv(context));
        DictationRecord.sOn = com.android.inputmethod.latin.BuildConfig.DEBUG;
    }

    Dictation(final Host host, final Session session, final Env env) {
        mHost = host;
        mSession = session;
        mEnv = env;
        if (session instanceof Client) ((Client) session).mOwner = this;
    }

    public State state() {
        return mState;
    }

    public boolean inVoiceMode() {
        return mMode;
    }

    /** A finger went down on the key: a head start for the models. The microphone stays off. */
    public void onPress() {
        if (mMode || !mEnv.hasMicrophone()) return;
        final String language = mHost.ownLanguage();
        if (language == null || mHost.languageReady(language)) {
            mSession.warm(wantsCleanup(), language);
        }
    }

    /** The key was held: enters voice mode and listens, or leaves it. */
    public void onHold(final String field) {
        if (!mMode) {
            final String language = mHost.ownLanguage();
            if (language != null && !mHost.languageReady(language)) {
                // The page it opens offers the download, or says why there is none.
                mEnv.tell(com.android.inputmethod.latin.R.string.flow_dictation_needs_language);
                mEnv.openSettings(false);
                return;
            }
            if (!mEnv.hasMicrophone()) {
                mEnv.openSettings(true);
                return;
            }
            mMode = true;
            // The last text may still be on its way from before voice mode was left.
            if (mState != State.BUSY) onKey(field); else mAgain = true;
            mHost.onVoiceMode(true); // last, so the bar opens with the right words
            return;
        }
        // What was said so far still gets finished and cleaned.
        if (mState == State.STARTING || mState == State.LISTENING) onKey(field);
        setMode(false);
        mHost.say(Said.CLOSED, "");
    }

    /**
     * Push to talk: the key that was held to talk was let go. What was said is finished and cleaned,
     * then voice mode closes by itself.
     */
    public void onLetGo(final String field) {
        if (!mMode) return;
        mAgain = false;
        if (mState == State.STARTING || mState == State.LISTENING) onKey(field);
        if (mState == State.BUSY || mState == State.ERROR) {
            mCloseWhenDone = true; // an error stays on the bar until it has been read
        } else {
            setMode(false);
        }
    }

    /**
     * Push to talk: the key went down again before voice mode closed, while the last text was still
     * being finished. Listens at once, or as soon as that text is in.
     */
    public void onHoldAgain(final String field) {
        if (!mMode) return;
        mCloseWhenDone = false;
        if (mState == State.BUSY) mAgain = true;
        else if (mState == State.IDLE || mState == State.ERROR) onKey(field);
    }

    private void setMode(final boolean on) {
        mAgain = false;
        mCloseWhenDone = false;
        if (mMode == on) return;
        mMode = on;
        mHost.onVoiceMode(on);
    }

    /** A tap on the key in voice mode: start, or stop and put the text in. */
    public void onKey(final String field) {
        if (!mMode) return;
        if (mState != State.BUSY) {
            forgetUndo();
            forgetEdit();
        }
        switch (mState) {
            case ERROR:
                mEnv.cancelLater(mClearError);
                // fall through
            case IDLE:
                if (!mEnv.hasMicrophone()) {
                    set(State.IDLE, 0f);
                    mEnv.openSettings(true);
                    return;
                }
                mHost.prepare();
                if (!field.equals(mField)) forgetLast();
                mField = field;
                mTakenBack = null;
                capture();
                mLatest = "";
                mShowing = false;
                mShown = "";
                mActive = true;
                forgetLate();
                mEntry = DictationRecord.begin(field, wantsCleanup());
                mJustEnded = null;
                mGaveUpOn = null;
                mEnv.watchScreen(true, mScreenOff);
                set(State.STARTING, 0f);
                final String clip = sDebugClip;
                sDebugClip = null;
                mSession.start(wantsCleanup(), mHost.isSingleLine(), mHost.vocabulary(),
                        mHost.ownLanguage(), clip);
                break;
            case STARTING:
            case LISTENING:
                mSession.stop();
                stopped();
                set(State.BUSY, 0f);
                break;
            case BUSY:
                mAgain = !mAgain; // the text is on its way
                break;
        }
    }

    /**
     * The user typed, swiped or picked a suggestion, the keyboard closed, or the screen went off:
     * the session ends, what was shown stays, and voice mode makes room for the suggestions.
     */
    public void interrupt() {
        pause();
        setMode(false);
        mark(DictationRecord.Ended.TYPED);
    }

    /**
     * The app reported a cursor the keyboard did not expect, as when the user moved it. Apps also
     * report late or twice, so the field is asked: while the dictated text is still right before the
     * cursor, nothing moved. [collapsed]: it is a cursor, not a selection.
     */
    public void onCursorMoved(final boolean collapsed) {
        if (collapsed && stillInPlace()) return;
        pause();
        mark(DictationRecord.Ended.CURSOR);
    }

    private boolean stillInPlace() {
        if (mReworking != null) return mHost.holds(mReworking);
        if (mActive) {
            if (mShowing && !mShown.isEmpty()) return mHost.holds(mShown);
            // Nothing is in the field yet: the cursor is where the session began.
            return mHost.holds(mBefore.toString())
                    && mAfter.toString().contentEquals(mHost.textAfter(DictationText.CONTEXT));
        }
        if (mLate != null) return mHost.holds(mLate);
        if (mLastShown != null && !mLastDeleted) return breaksAfterLast() != null;
        return false;
    }

    // ---------- the record of what became of each dictation, in debug builds ----------

    private void stopped() {
        if (mEntry == null || mEntry.mStopped != 0) return;
        mEntry.mStopped = System.nanoTime();
        mEntry.listenMs = DictationRecord.since(mEntry.mStarted);
    }

    private void heard(final String said) {
        if (mEntry == null) return;
        stopped(); // it may have stopped by itself
        mEntry.finalMs = DictationRecord.since(mEntry.mStopped);
        mEntry.mFinal = System.nanoTime();
        mEntry.words = said.trim().isEmpty() ? 0 : said.trim().split("\\s+").length;
    }

    /** Before [end], which forgets whether it was cleaning. */
    private void close(final DictationRecord.Ended ended, final DictationRecord.Wrote wrote) {
        mJustEnded = mEntry;
        if (ended == DictationRecord.Ended.DONE) mRemembered = mEntry;
        if (mEntry == null) return;
        mEntry.ended = ended;
        // Only said of one that did not get its clean text.
        mEntry.whileCleaning = mCleaning && ended != DictationRecord.Ended.DONE;
        mEntry.wrote = wrote;
        mEntry = null;
    }

    /** Says more exactly why the dictation that [pause] just ended did, or why the last one was forgotten. */
    private void mark(final DictationRecord.Ended ended) {
        if (mJustEnded != null) mJustEnded.ended = ended;
        if (mJustForgot != null) mJustForgot.forgot = ended;
    }

    /** Whether the field reads as it should now that [text] took the place of [old]. */
    private void check(final DictationRecord.Entry entry, final String old, final String text) {
        if (entry == null || text.isEmpty()) return;
        final String expected = mBefore + text;
        // The new text after the old one, where the old one should have gone.
        final boolean doubled = !old.isEmpty() && !expected.endsWith(old + text)
                && mHost.holds(old + text);
        if (doubled) entry.doubled++;
        if (doubled || !mHost.holds(expected)) entry.astray++;
    }

    /** A dictation that was a command or an edit has no text of its own. */
    private void closeAs(final DictationRecord.Entry entry, final DictationRecord.Ended ended) {
        if (entry == null) return;
        entry.ended = ended;
        if (mEntry == entry) mEntry = null; // not a dictation that began right after it
    }

    /**
     * The user moved the cursor, deleted something or pressed Enter: the session ends and what was
     * shown stays, but voice mode does too, to go on dictating.
     */
    public void pause() {
        forgetLate();
        mJustEnded = null;
        // "Delete that" and the like stop working for the last dictation here.
        mJustForgot = mLastShown == null ? null : mRemembered;
        if (mJustForgot != null) mJustForgot.forgot = DictationRecord.Ended.PAUSED;
        mRemembered = null;
        mAgain = false;
        forgetUndo();
        forgetEdit();
        forgetLast();
        mTakenBack = null;
        if (mReworking != null) {
            stopReworking();
            mSession.cancel();
            set(State.IDLE, 0f);
        }
        if (!mActive) return;
        close(DictationRecord.Ended.PAUSED, mShowing && !mShown.isEmpty()
                ? DictationRecord.Wrote.AS_SAID : DictationRecord.Wrote.NOTHING);
        if (mShowing) mHost.keep();
        mShowing = false;
        mSession.cancel();
        end();
        set(State.IDLE, 0f);
        mHost.say(Said.STOPPED, "");
    }

    /**
     * Backspace, or a tap on the strip's chip: right after a cleanup, puts back what was said.
     * Returns false, and does nothing, when there is no cleanup to undo.
     */
    public boolean undo() {
        if (mClean == null) return false;
        final String clean = mClean;
        final String said = mSaid;
        forgetUndo();
        forgetEdit();
        if (!mHost.holds(clean)) return false;
        mHost.replace(clean, said);
        remember(said, said);
        mHost.say(Said.PUT_BACK, said);
        return true;
    }

    /**
     * Enter was pressed. Like [pause], but the last dictation stays within reach of "delete that":
     * people press Enter after a sentence and then see it was wrong (the owner's recording,
     * 2026-12-25). The field is still asked before anything is deleted.
     */
    public void onEnter() {
        final String shown = mLastShown;
        final String said = mLastSaid;
        final boolean deleted = mLastDeleted;
        final DictationRecord.Entry entry = mRemembered;
        pause();
        if (shown == null || deleted) return;
        mLastShown = shown;
        mLastSaid = said;
        mEntered = true;
        mRemembered = entry;
        if (entry != null) entry.forgot = null;
        mJustForgot = null;
    }

    /** Enter was pressed after the last dictation, so line breaks may follow it in the field. */
    private boolean mEntered;
    private static final String[] BREAKS = {"", "\n", "\n\n", "\n\n\n"};

    /** The line breaks after the last dictation in the field, or null if it is not before the cursor. */
    private String breaksAfterLast() {
        for (final String breaks : BREAKS) {
            if (mHost.holds(mLastShown + breaks)) return breaks;
            if (!mEntered) break;
        }
        return null;
    }

    private void remember(final String shown, final String said) {
        forgetLate();
        mEntered = false;
        mLastShown = shown.isEmpty() ? null : shown;
        mLastSaid = said;
        mLastDeleted = false;
    }

    private void forgetLast() {
        forgetLate();
        mEntered = false;
        mLastShown = null;
        mLastSaid = null;
        mLastDeleted = false;
    }

    private void forgetEdit() {
        if (mBeforeLast == null) return;
        mBeforeLast = null;
        mHost.offerEdit(false);
    }

    /** The dictation [said] is in the field as [shown], after the last one, which may be what it is about. */
    private void finished(final String shown, final String words, final String said) {
        final String before = mLastDeleted ? null : mLastShown;
        if (mTakenBack != null) {
            // The whole edit is one dictation from here on, so undoing it brings back what it took.
            final String old = mTakenBack;
            mTakenBack = null;
            remember(mKept + shown, old);
            offerUndoOf(mKept + shown, old);
            mHost.say(Said.CHANGED, mKept + shown);
            return;
        }
        remember(shown, words);
        mHost.say(shown.trim().isEmpty() ? Said.NOTHING
                : shown.equals(words) ? Said.ADDED : Said.CLEANED, shown);
        if (!shown.equals(words)) offerUndoOf(shown, words);
        if (before != null && mLastShown != null && wantsCleanup() && SpokenEdit.mayCorrect(said)) {
            mBeforeLast = before;
            mHost.offerEdit(true);
            mHost.say(Said.MAY_EDIT, "");
        }
    }

    private void offerUndoOf(final String shown, final String old) {
        mClean = shown;
        mSaid = old;
        mHost.offerUndo(old.trim());
    }

    /**
     * Makes the change to the last dictation that [text] clearly asks for. Returns what is still to be
     * written: [text] if it is no such change, the rest of it after "scratch that", or null when done.
     */
    private String afterEdit(final String text) {
        if (mLastShown == null || mLastDeleted) return text;
        final SpokenEdit edit = SpokenEdit.of(mHost.withEmoji(text), mLastShown);
        // The edit's own words are shown after the last dictation while speaking.
        if (edit == null || !mHost.holds(mLastShown + (mShowing ? mShown : ""))) return text;
        final String last = mLastShown;
        if (mShowing) mHost.commit("");
        mShowing = false;
        if (edit.result == null) {
            mHost.replace(last, edit.kept);
            mTakenBack = last;
            mKept = edit.kept;
            capture();
            return edit.rest;
        }
        mSession.cancel(); // its cleanup, if one is on the way
        end();
        mHost.replace(last, edit.result);
        remember(edit.result, last);
        offerUndoOf(edit.result, last);
        mHost.say(Said.CHANGED, edit.result);
        set(State.IDLE, 0f);
        return null;
    }

    /** The button: has the cleanup model work the last dictation into the one before it. */
    public void applyEdit() {
        if (mBeforeLast == null || mActive || mState == State.BUSY) return;
        final String both = mBeforeLast + mLastShown;
        final String said = mLastSaid;
        forgetUndo();
        forgetEdit();
        if (!mHost.holds(both)) return;
        mReworking = both;
        mReworkingSaid = said;
        mEnv.later(mReworkLate, REWORK_MS);
        set(State.BUSY, 0f);
        mSession.rework(both.trim(), mHost.isSingleLine(), mHost.vocabulary());
    }

    private void stopReworking() {
        mEnv.cancelLater(mReworkLate);
        mReworking = null;
        mReworkingSaid = null;
    }

    private void onReworked(final String text, final VoiceProtocol.Cleanup outcome) {
        final String both = mReworking;
        final String said = mReworkingSaid;
        stopReworking();
        final String lead = both.startsWith(" ") ? " " : both.startsWith("\n") ? "\n" : "";
        final String result = lead + mHost.withEmoji(text.trim());
        if (outcome == VoiceProtocol.Cleanup.CLEANED && SpokenEdit.tookIn(text, said) && mHost.holds(both)) {
            mHost.replace(both, result);
            remember(result, both);
            offerUndoOf(result, both);
            mHost.say(Said.CHANGED, result);
        } else {
            // Both stay as they are.
            mEnv.tell(com.android.inputmethod.latin.R.string.flow_edit_failed);
        }
        set(State.IDLE, 0f);
    }

    /** Runs [text] if it is a command and there is a last dictation. Returns false if it is text. */
    private boolean ranCommand(final String text) {
        final DictationCommand command = DictationCommand.of(text);
        if (command == null || mLastShown == null) return false;
        forgetLate();
        // The command's own words were shown while speaking.
        if (mShowing) mHost.commit("");
        mShowing = false;
        mSession.cancel(); // its cleanup, if one is on the way
        end();
        set(State.IDLE, 0f);
        final String breaks = mLastDeleted ? null : breaksAfterLast();
        final boolean there = mLastDeleted || breaks != null;
        if (breaks != null && !breaks.isEmpty()) {
            // They go and come back with it, so the field is as it was before the dictation.
            mLastShown += breaks;
            mLastSaid += breaks;
        }
        mEntered = false;
        if (command == DictationCommand.DELETE && there && !mLastDeleted) {
            mHost.replace(mLastShown, "");
            mLastDeleted = true;
            mHost.say(Said.DELETED, "");
        } else if (command == DictationCommand.UNDO && mLastDeleted) {
            mHost.replace("", mLastShown);
            mLastDeleted = false;
            mHost.say(Said.PUT_BACK, mLastShown);
        } else if (command == DictationCommand.UNDO && there && !mLastShown.equals(mLastSaid)) {
            mHost.replace(mLastShown, mLastSaid);
            mLastShown = mLastSaid;
            mHost.say(Said.PUT_BACK, mLastShown);
        } else {
            mEnv.tell(command == DictationCommand.DELETE
                    ? com.android.inputmethod.latin.R.string.flow_dictation_nothing_to_delete
                    : com.android.inputmethod.latin.R.string.flow_dictation_nothing_to_undo);
        }
        return true;
    }

    private void forgetUndo() {
        if (mClean == null) return;
        mClean = null;
        mSaid = null;
        mHost.offerUndo(null);
    }

    /**
     * The keyboard closed (also when folding the phone) or its field went away. It also lets the
     * voice process go, which keeps its model warm for a while on its own and then stops.
     */
    public void onHide() {
        interrupt();
        mark(DictationRecord.Ended.HIDDEN);
        mSession.disconnect();
    }

    /** The keyboard is showing for [field]: input may have moved without the keyboard closing. */
    public void onShow(final String field) {
        final boolean same = field.equals(mField);
        if (!field.equals(mField)) interrupt();
        if (!same) mark(DictationRecord.Ended.OTHER_FIELD);
        // The app restarted input in the same field, which ends the composing text there.
        else if (mActive && mEntry != null) mEntry.restarts++;
    }

    /** The keyboard is going away for good. */
    public void onDestroy() {
        mEnv.cancelLater(mClearError);
        forgetLate();
        forgetUndo();
        forgetEdit();
        forgetLast();
        stopReworking();
        mSession.disconnect();
        end();
        mState = State.IDLE;
    }

    void onSessionState(final VoiceProtocol.State state) {
        if (!mActive) return;
        switch (state) {
            case LOADING: set(State.STARTING, 0f); break;
            case LISTENING: if (mState == State.STARTING) set(State.LISTENING, 0f); break;
            case TRANSCRIBING: set(State.BUSY, 0f); break;
        }
    }

    void onLevel(final float level) {
        if (mActive && mState == State.LISTENING) {
            mHost.onDictationState(State.LISTENING, level);
        }
    }

    void onPartial(final String text) {
        if (!mActive || mCleaning) return;
        mLatest = text;
        showLatest();
    }

    /** [cleaning]: the clean text follows, so this one stays underlined until then. */
    void onFinal(final String said, final boolean cleaning) {
        if (!mActive || mCleaning) return;
        heard(said);
        final DictationRecord.Entry entry = mEntry;
        if (ranCommand(said)) {
            closeAs(entry, DictationRecord.Ended.COMMAND);
            return;
        }
        final String text = afterEdit(said);
        if (text == null) {
            closeAs(entry, DictationRecord.Ended.EDIT);
            return;
        }
        if (cleaning && !mHost.isAddress() && !fitted(text).isEmpty()) {
            mLatest = text;
            showLatest();
            mCleaning = true;
            mEnv.later(mCleaningLate, CLEANING_MS);
            set(State.BUSY, 0f);
            return;
        }
        finish(text);
        close(DictationRecord.Ended.DONE, fitted(text).isEmpty()
                ? DictationRecord.Wrote.NOTHING : DictationRecord.Wrote.AS_SAID);
        finished(fitted(text), asSaid(text), text);
        set(State.IDLE, 0f);
    }

    void onCleaned(final String cleaned, final VoiceProtocol.Cleanup outcome) {
        onCleaned(cleaned, outcome, null);
    }

    /** [text] is what was said unless [outcome] is CLEANED. [facts]: how it went, for the record. */
    void onCleaned(final String cleaned, final VoiceProtocol.Cleanup outcome,
            final CleanupFacts facts) {
        if (mReworking != null) {
            onReworked(cleaned, outcome);
            return;
        }
        if (!mCleaning) {
            onLate(cleaned, outcome, facts);
            return;
        }
        final DictationRecord.Entry entry = mEntry;
        if (entry != null) {
            entry.outcome = outcome;
            entry.cleanMs = DictationRecord.since(entry.mFinal);
            entry.facts = facts;
        }
        // The model cleaned all that was said, "scratch that" included.
        final String text = mTakenBack == null ? cleaned : SpokenEdit.withoutTakeBack(cleaned);
        final String said = fitted(mLatest);
        final String clean = outcome == VoiceProtocol.Cleanup.CLEANED ? fitted(text) : said;
        // The app may have changed the text itself, as when it turns a name into a chip.
        final boolean there = mHost.holds(said);
        final boolean swap = there && !clean.isEmpty() && !clean.equals(said);
        close(DictationRecord.Ended.DONE, swap ? DictationRecord.Wrote.CLEAN
                : there ? DictationRecord.Wrote.AS_SAID : DictationRecord.Wrote.FIELD_CHANGED);
        end();
        mShowing = false;
        if (!there || clean.isEmpty() || clean.equals(said)) {
            mHost.keep();
            if (there) {
                finished(said, asSaid(mLatest), mLatest);
            } else {
                forgetLast();
                mHost.say(Said.ADDED, said);
            }
        } else {
            mHost.commit(clean);
            check(entry, said, clean);
            finished(clean, asSaid(mLatest), mLatest);
        }
        set(State.IDLE, 0f);
    }

    void onError(final VoiceProtocol.Problem problem, final String textSoFar) {
        if (!mActive) return;
        finish(textSoFar.isEmpty() ? mLatest : textSoFar);
        close(DictationRecord.Ended.ERROR, DictationRecord.Wrote.AS_SAID);
        switch (problem) {
            case NO_PERMISSION:
                set(State.IDLE, 0f);
                mEnv.openSettings(true);
                return;
            case NO_MODELS:
                set(State.IDLE, 0f);
                mEnv.openSettings(false);
                return;
            default:
                set(State.ERROR, 0f);
                mEnv.tell(message(problem));
                mEnv.later(mClearError, ERROR_MS);
        }
    }

    private void finish(final String text) {
        mLatest = text;
        end();
        put(text);
    }

    private void end() {
        if (mActive) mEnv.watchScreen(false, mScreenOff);
        mActive = false;
        if (mCleaning) mEnv.cancelLater(mCleaningLate);
        mCleaning = false;
    }

    private void capture() {
        mBefore = mHost.textBefore(DictationText.CONTEXT);
        mAfter = mHost.textAfter(DictationText.CONTEXT);
        mAfterList = mTakenBack == null && !mLastDeleted && DictationText.endsInList(mLastShown)
                && mHost.holds(mLastShown);
    }

    /** What goes into the field for [raw]. */
    private String fitted(final String raw) {
        return asSaid(mHost.withEmoji(raw));
    }

    /** The same without turning any words into emoji. */
    private String asSaid(final String raw) {
        if (mHost.isAddress()) {
            return DictationText.fitSearch(mBefore, mAfter, raw, mHost::isLowerCaseWord);
        }
        final boolean ownLine = mAfterList && !raw.trim().isEmpty() && !raw.startsWith("\n");
        return DictationText.fit(mBefore, mAfter, ownLine ? "\n" + raw : raw, mHost::isLowerCaseWord);
    }

    private void showLatest() {
        if (mHost.isAddress()) return;
        final String text = fitted(mLatest);
        if (text.isEmpty() && !mShowing) return;
        final String old = mShowing ? mShown : "";
        mHost.show(text);
        check(mEntry, old, text);
        mShown = text;
        mShowing = true;
    }

    private void put(final String raw) {
        final String text = fitted(raw);
        final String old = mShowing ? mShown : "";
        if (mShowing || !text.isEmpty()) mHost.commit(text);
        check(mEntry, old, text);
        mShowing = false;
    }

    private void set(final State state, final float level) {
        final State before = mState;
        mState = state;
        mHost.onDictationState(state, level);
        if (state == State.LISTENING && before != State.LISTENING) mHost.say(Said.LISTENING, "");
        if (state == State.BUSY && before != State.BUSY) {
            mHost.say(mReworking == null ? Said.HEARD : Said.WORKING_IN, "");
        }
        if (state == State.IDLE && mAgain && mMode) {
            mAgain = false;
            onKey(mField);
        }
        if (mState == State.IDLE && mCloseWhenDone) setMode(false);
    }

    private static int message(final VoiceProtocol.Problem problem) {
        switch (problem) {
            case MICROPHONE_FAILED: return com.android.inputmethod.latin.R.string.flow_dictation_microphone_failed;
            case PROCESS_DIED: return com.android.inputmethod.latin.R.string.flow_dictation_stopped;
            default: return com.android.inputmethod.latin.R.string.flow_dictation_model_failed;
        }
    }

    /** The voice session through VoiceClient. */
    private static final class Client implements Session {
        Dictation mOwner;
        private final VoiceClient mClient;

        Client(final Context context) {
            mClient = new VoiceClient(context, new VoiceClient.Listener() {
                @Override
                public void onState(final VoiceProtocol.State state) {
                    mOwner.onSessionState(state);
                }

                @Override
                public void onLevel(final float level) {
                    mOwner.onLevel(level);
                }

                @Override
                public void onPartial(final String text) {
                    mOwner.onPartial(text);
                }

                @Override
                public void onFinal(final String text, final VoiceProtocol.Ended ended,
                        final boolean cleaning) {
                    mOwner.onFinal(text, cleaning);
                }

                @Override
                public void onCleaned(final String text, final VoiceProtocol.Cleanup outcome,
                        final CleanupFacts facts) {
                    mOwner.onCleaned(text, outcome, facts);
                }

                @Override
                public void onError(final VoiceProtocol.Problem problem, final String textSoFar) {
                    mOwner.onError(problem, textSoFar);
                }
            });
        }

        @Override
        public void start(final boolean cleanUp, final boolean singleLine,
                final java.util.ArrayList<String> vocabulary, final String language,
                final String clip) {
            final Bundle extras = new Bundle();
            extras.putBoolean(VoiceProtocol.KEY_CLEANUP, cleanUp);
            extras.putBoolean(VoiceProtocol.KEY_SINGLE_LINE, singleLine);
            extras.putStringArrayList(VoiceProtocol.KEY_VOCABULARY, vocabulary);
            extras.putString(VoiceProtocol.KEY_LANGUAGE, language);
            if (clip != null) extras.putString(VoiceProtocol.KEY_DEBUG_CLIP, clip);
            mClient.start(extras);
        }

        @Override public void warm(final boolean cleanUp, final String language) {
            mClient.warm(cleanUp, language);
        }

        @Override
        public void rework(final String text, final boolean singleLine,
                final java.util.ArrayList<String> vocabulary) {
            final Bundle extras = new Bundle();
            extras.putBoolean(VoiceProtocol.KEY_SINGLE_LINE, singleLine);
            extras.putStringArrayList(VoiceProtocol.KEY_VOCABULARY, vocabulary);
            mClient.clean(text, extras);
        }

        @Override public void stop() { mClient.stop(); }
        @Override public void cancel() { mClient.cancel(); }
        @Override public void disconnect() { mClient.disconnect(); }
    }

    private static final class AndroidEnv implements Env {
        private final Context mContext;
        private final Handler mHandler = new Handler(Looper.getMainLooper());
        private BroadcastReceiver mScreen;

        AndroidEnv(final Context context) {
            mContext = context;
        }

        @Override
        public boolean hasMicrophone() {
            return mContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED;
        }

        @Override
        public void openSettings(final boolean askMicrophone) {
            final Intent intent = new Intent().setClassName(mContext, FlowSettings.ACTIVITY)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(EXTRA_OPEN_VOICE_PAGE, true)
                    .putExtra(EXTRA_ASK_MICROPHONE, askMicrophone);
            mContext.startActivity(intent);
        }

        @Override
        public void tell(final int message) {
            // A whole sentence takes longer to read.
            Toast.makeText(mContext, message, message
                    == com.android.inputmethod.latin.R.string.flow_dictation_needs_language
                    ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT).show();
        }

        @Override
        public void later(final Runnable task, final long delayMs) {
            mHandler.postDelayed(task, delayMs);
        }

        @Override
        public void cancelLater(final Runnable task) {
            mHandler.removeCallbacks(task);
        }

        @Override
        public void watchScreen(final boolean on, final Runnable onScreenOff) {
            if (on && mScreen == null) {
                mScreen = new BroadcastReceiver() {
                    @Override
                    public void onReceive(final Context context, final Intent intent) {
                        onScreenOff.run();
                    }
                };
                mContext.registerReceiver(mScreen, new IntentFilter(Intent.ACTION_SCREEN_OFF));
            } else if (!on && mScreen != null) {
                mContext.unregisterReceiver(mScreen);
                mScreen = null;
            }
        }
    }
}
