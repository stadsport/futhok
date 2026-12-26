package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import dev.flowtype.voice.client.VoiceProtocol;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import org.junit.Before;
import org.junit.Test;

/** How dictated text goes into the field (docs/phases/phase-3.md, task 5). */
public class DictationFlowTest {
    private static final String FIELD = "app/1/note/1";
    private static final Set<String> WORDS = new HashSet<>(Arrays.asList("then", "maybe", "how"));

    /** A text field with a cursor and composing text, like an EditText. */
    static final class Field implements Dictation.Host {
        final StringBuilder text = new StringBuilder();
        int cursor;
        int composingStart = -1;
        Dictation.State state = Dictation.State.IDLE;
        boolean prepared;
        boolean voiceMode;
        @Override public void onVoiceMode(final boolean on) { voiceMode = on; }
        final List<String> said = new ArrayList<>();
        @Override public void say(final Dictation.Said what, final String t) { said.add((what + " " + t.trim()).trim()); }

        Field(final String initial) {
            text.append(initial);
            cursor = initial.length();
        }

        boolean composing() {
            return composingStart >= 0;
        }

        @Override public void onDictationState(final Dictation.State s, final float level) { state = s; }
        @Override public void prepare() { prepared = true; }
        @Override public CharSequence textBefore(final int n) { return text.substring(Math.max(0, cursor - n), cursor); }
        @Override public CharSequence textAfter(final int n) { return text.substring(cursor, Math.min(text.length(), cursor + n)); }

        private void replace(final String t) {
            final int start = composing() ? composingStart : cursor;
            text.replace(start, cursor, t);
            cursor = start + t.length();
            composingStart = start;
        }

        @Override public void show(final String t) { replace(t); }
        @Override public void commit(final String t) { replace(t); composingStart = -1; }
        @Override public void keep() { composingStart = -1; }
        @Override public boolean isLowerCaseWord(final String word) { return WORDS.contains(word); }
        boolean cleanup;
        boolean singleLine;
        String offered;
        @Override public boolean wantsCleanup() { return cleanup; }
        String language;
        boolean languageReady;
        @Override public String ownLanguage() { return language; }
        @Override public boolean languageReady(final String l) { return languageReady; }
        @Override public String withEmoji(final String t) { return t.replaceAll("(?i)heart emoji\\.?", "❤️"); }
        @Override public boolean isSingleLine() { return singleLine; }
        boolean address;
        @Override public boolean isAddress() { return address; }
        final ArrayList<String> vocabulary = new ArrayList<>();
        @Override public ArrayList<String> vocabulary() { return vocabulary; }
        @Override public boolean holds(final String t) { return text.substring(0, cursor).endsWith(t); }
        @Override public void replace(final String old, final String t) {
            composingStart = cursor - old.length();
            replace(t);
            composingStart = -1;
        }
        @Override public void offerUndo(final String raw) { offered = raw; }
        boolean editOffered;
        @Override public void offerEdit(final boolean offer) { editOffered = offer; }

        @Override public String toString() { return text.toString(); }
    }

    static final class Session implements Dictation.Session {
        final List<String> calls = new ArrayList<>();
        @Override public void start(final boolean cleanUp, final boolean singleLine,
                final ArrayList<String> vocabulary, final String language, final String clip) {
            calls.add("start" + (cleanUp ? " cleanup" : "") + (singleLine ? " one line" : "")
                    + (vocabulary.isEmpty() ? "" : " " + vocabulary) + (language == null ? "" : " " + language));
        }
        @Override public void warm(final boolean cleanUp, final String language) { calls.add("warm" + (cleanUp ? " both" : "") + (language == null ? "" : " " + language)); }
        @Override public void rework(final String text, final boolean singleLine, final ArrayList<String> vocabulary) { calls.add("rework " + text); }
        @Override public void stop() { calls.add("stop"); }
        @Override public void cancel() { calls.add("cancel"); }
        @Override public void disconnect() { calls.add("disconnect"); }
    }

    static final class Env implements Dictation.Env {
        boolean microphone = true;
        final List<String> opened = new ArrayList<>();
        final List<Integer> told = new ArrayList<>();
        long now = 1_000_000;
        final List<Object[]> timers = new ArrayList<>();
        Runnable screenOff;

        @Override public boolean hasMicrophone() { return microphone; }
        @Override public void openSettings(final boolean ask) { opened.add(ask ? "ask microphone" : "voice page"); }
        @Override public void tell(final int message) { told.add(message); }
        @Override public void later(final Runnable task, final long delayMs) { timers.add(new Object[] {now + delayMs, task}); }
        @Override public void cancelLater(final Runnable task) { timers.removeIf(t -> t[1] == task); }
        @Override public void watchScreen(final boolean on, final Runnable off) { screenOff = on ? off : null; }

        void advance(final long ms) {
            now += ms;
            for (Iterator<Object[]> i = new ArrayList<>(timers).iterator(); i.hasNext(); ) {
                final Object[] t = i.next();
                if ((long) t[0] <= now && timers.remove(t)) ((Runnable) t[1]).run();
            }
        }
    }

    private Field field;
    private Session session;
    private Env env;
    private Dictation dictation;

    /** The user types [s] at the cursor (the keyboard's own typing, not seen by [Dictation]). */
    private void type(final String s) {
        field.text.insert(field.cursor, s);
        field.cursor += s.length();
    }

    private void open(final String initial) {
        field = new Field(initial);
        session = new Session();
        env = new Env();
        dictation = new Dictation(field, session, env);
    }

    @Before
    public void setUp() {
        open("");
    }

    /** Holds the key the first time and taps it after that. */
    private void listen() {
        if (dictation.inVoiceMode()) dictation.onKey(FIELD); else dictation.onHold(FIELD);
        dictation.onSessionState(VoiceProtocol.State.LISTENING);
    }

    @Test
    public void partialTextIsUnderlinedAndTheFinalTextTakesItsPlace() {
        open("We ate.");
        listen();
        assertTrue("the word being typed ends first", field.prepared);
        assertEquals(Dictation.State.LISTENING, field.state);
        dictation.onPartial("Then we");
        assertEquals("We ate. Then we", field.toString());
        assertTrue(field.composing());
        dictation.onPartial("Then we left");
        assertEquals("We ate. Then we left", field.toString());
        dictation.onKey(FIELD);
        assertEquals(Arrays.asList("start", "stop"), session.calls);
        assertEquals(Dictation.State.BUSY, field.state);
        dictation.onFinal("Then we left.", false);
        assertEquals("We ate. Then we left.", field.toString());
        assertFalse(field.composing());
        assertEquals(Dictation.State.IDLE, field.state);
        assertEquals("the screen is no longer watched", null, env.screenOff);
    }

    @Test
    public void midSentenceTheModelsCapitalGoes() {
        open("I think");
        listen();
        dictation.onPartial("Maybe");
        assertEquals("I think maybe", field.toString());
        dictation.onFinal("Maybe.", false);
        assertEquals("I think maybe.", field.toString());
    }

    /** Browsers complete what is in the address bar, which text that still changes would upset. */
    @Test
    public void anAddressBarGetsTheSearchAtOnce() {
        field.address = true;
        field.cleanup = true;
        listen();
        dictation.onPartial("Maybe rain");
        assertEquals("", field.toString());
        dictation.onFinal("Maybe rain in London.", false);
        assertEquals("maybe rain in London", field.toString());
        assertFalse(field.composing());
        assertEquals("without the cleanup", "start", session.calls.get(0));
        assertEquals("nothing to put back", null, field.offered);
        assertEquals(Dictation.State.IDLE, field.state);
        final int text = android.text.InputType.TYPE_CLASS_TEXT;
        assertTrue(Dictation.isAddress(text | android.text.InputType.TYPE_TEXT_VARIATION_URI
                | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS));
        assertFalse(Dictation.isAddress(text));
        assertFalse(Dictation.isAddress(android.text.InputType.TYPE_CLASS_NUMBER
                | android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD));
    }

    @Test
    public void nothingSaidLeavesTheFieldAlone() {
        open("Hi");
        listen();
        dictation.onFinal("", false);
        assertEquals("Hi", field.toString());
        assertEquals(Dictation.State.IDLE, field.state);
    }

    @Test
    public void typingOrMovingTheCursorKeepsWhatWasShown() {
        listen();
        dictation.onPartial("Hello there");
        dictation.interrupt();
        assertEquals("Hello there", field.toString());
        assertFalse(field.composing());
        assertEquals(Arrays.asList("start", "cancel"), session.calls);
        assertEquals(Dictation.State.IDLE, field.state);
        dictation.onFinal("Hello there friend.", false);
        assertEquals("a late result is ignored", "Hello there", field.toString());
    }

    @Test
    public void closingTheKeyboardEndsTheSessionAndKeepsTheText() {
        listen();
        dictation.onPartial("Hello there");
        dictation.onHide();
        dictation.onHide(); // onFinishInputView, then onFinishInput
        assertEquals("Hello there", field.toString());
        assertFalse(field.composing());
        assertEquals("at once, also when folding, and the voice process is let go",
                Arrays.asList("start", "cancel", "disconnect", "disconnect"), session.calls);
        assertEquals(Dictation.State.IDLE, field.state);
        dictation.onFinal("Hello there friend.", false);
        assertEquals("a late result is ignored", "Hello there", field.toString());
        assertEquals("the screen is no longer watched", null, env.screenOff);
    }

    @Test
    public void anotherFieldEndsTheSession() {
        listen();
        dictation.onPartial("Hello");
        dictation.onShow(FIELD);
        assertEquals("the same field goes on", Arrays.asList("start"), session.calls);
        dictation.onShow("app/2/search/1");
        assertEquals(Arrays.asList("start", "cancel"), session.calls);
        assertEquals("Hello", field.toString());
        assertEquals(Dictation.State.IDLE, field.state);
    }

    @Test
    public void theScreenGoingOffEndsTheSession() {
        listen();
        dictation.onPartial("Hello");
        env.screenOff.run();
        assertEquals(Arrays.asList("start", "cancel"), session.calls);
        assertEquals("Hello", field.toString());
        assertFalse(field.composing());
        assertEquals(Dictation.State.IDLE, field.state);
    }

    @Test
    public void whenTheVoiceProcessDiesTheTextStaysAndTheKeyShowsIt() {
        listen();
        dictation.onPartial("Hello");
        dictation.onError(VoiceProtocol.Problem.PROCESS_DIED, "Hello there");
        assertEquals("Hello there", field.toString());
        assertFalse(field.composing());
        assertEquals(Dictation.State.ERROR, field.state);
        assertEquals(1, env.told.size());
        env.advance(Dictation.ERROR_MS);
        assertEquals(Dictation.State.IDLE, field.state);
    }

    @Test
    public void aTapOnAFailedKeyTriesAgain() {
        listen();
        dictation.onError(VoiceProtocol.Problem.MICROPHONE_FAILED, "");
        dictation.onKey(FIELD);
        assertEquals(Dictation.State.STARTING, field.state);
        assertEquals(Arrays.asList("start", "start"), session.calls);
        env.advance(Dictation.ERROR_MS);
        assertEquals("the old error doesn't reset the new session", Dictation.State.STARTING, field.state);
    }

    @Test
    public void withoutTheMicrophoneTheKeyOpensSettings() {
        env.microphone = false;
        dictation.onPress();
        dictation.onHold(FIELD);
        assertFalse("voice mode did not open", field.voiceMode);
        assertEquals(Arrays.asList("ask microphone"), env.opened);
        assertTrue(session.calls.isEmpty());
        listen();
        env.microphone = true;
        dictation.onHold(FIELD);
        dictation.onError(VoiceProtocol.Problem.NO_MODELS, "");
        assertEquals(Arrays.asList("ask microphone", "ask microphone", "voice page"), env.opened);
        assertEquals(Dictation.State.IDLE, field.state);
    }

    private static final String RAW = "Um let's meet at three. No wait, four.";
    private static final String CLEAN = "Let's meet at four.";

    /** Dictates RAW after [initial], up to the moment the clean text is due. */
    private void dictateAndStop(final String initial) {
        open(initial);
        field.cleanup = true;
        listen();
        dictation.onPartial("Um let's meet");
        dictation.onKey(FIELD);
        dictation.onFinal(RAW, true);
    }

    @Test
    public void theCleanTextTakesThePlaceOfTheUnderlinedRawText() {
        dictateAndStop("We ate.");
        assertEquals(Arrays.asList("start cleanup", "stop"), session.calls);
        assertEquals("what was said shows meanwhile", "We ate. " + RAW, field.toString());
        assertTrue(field.composing());
        assertEquals(Dictation.State.BUSY, field.state);
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        assertEquals("We ate. " + CLEAN, field.toString());
        assertFalse(field.composing());
        assertEquals(Dictation.State.IDLE, field.state);
        assertEquals("the screen is no longer watched", null, env.screenOff);
        assertTrue("and no timer is left", env.timers.isEmpty());
        assertEquals(RAW, field.offered);
    }

    @Test
    public void undoPutsBackWhatWasSaidOnce() {
        dictateAndStop("We ate.");
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        assertTrue(dictation.undo());
        assertEquals("We ate. " + RAW, field.toString());
        assertEquals("the offer is gone", null, field.offered);
        assertFalse("the next backspace deletes as usual", dictation.undo());
    }

    @Test
    public void anythingElseTheUserDoesEndsTheUndo() {
        dictateAndStop("");
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        dictation.interrupt(); // typing, a cursor move, a swipe
        assertEquals(null, field.offered);
        assertFalse(dictation.undo());
        assertEquals(CLEAN, field.toString());

        for (final Runnable leave : new Runnable[] {() -> dictation.onHide(),
                () -> dictation.onShow("app/2/search/1"), () -> dictation.onKey(FIELD)}) {
            dictateAndStop("");
            dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
            leave.run();
            assertEquals(null, field.offered);
            assertFalse(dictation.undo());
        }
    }

    @Test
    public void undoLeavesTextTheAppChangedAlone() {
        dictateAndStop("");
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        field.text.setLength(0);
        field.text.append("Sent!");
        field.cursor = 5;
        assertFalse(dictation.undo());
        assertEquals("Sent!", field.toString());
    }

    @Test
    public void typingWhileItCleansKeepsTheRawText() {
        dictateAndStop("");
        dictation.interrupt();
        assertEquals(RAW, field.toString());
        assertFalse(field.composing());
        assertEquals(Dictation.State.IDLE, field.state);
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        assertEquals("a late cleanup is ignored", RAW, field.toString());
        assertEquals(null, field.offered);
        assertTrue(env.timers.isEmpty());
    }

    @Test
    public void aFieldTheAppChangedMeanwhileIsLeftAlone() {
        dictateAndStop("");
        field.text.setLength(0);
        field.text.append("Sent!");
        field.cursor = 5;
        field.composingStart = -1;
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        assertEquals("Sent!", field.toString());
        assertEquals(null, field.offered);
        assertEquals(Dictation.State.IDLE, field.state);
    }

    @Test
    public void whenTheCleanupFailsTheRawTextStaysWithNothingToUndo() {
        for (final VoiceProtocol.Cleanup outcome : VoiceProtocol.Cleanup.values()) {
            if (outcome == VoiceProtocol.Cleanup.CLEANED) continue;
            dictateAndStop("");
            dictation.onCleaned(RAW, outcome);
            assertEquals(outcome.name(), RAW, field.toString());
            assertFalse(field.composing());
            assertEquals(null, field.offered);
            assertEquals(Dictation.State.IDLE, field.state);
        }
    }

    @Test
    public void aCleanupThatNeverAnswersIsGivenUpOn() {
        dictateAndStop("");
        env.advance(Dictation.CLEANING_MS);
        assertEquals(RAW, field.toString());
        assertFalse(field.composing());
        assertEquals(Dictation.State.IDLE, field.state);
    }

    @Test
    public void newParagraphsReachTheField() {
        dictateAndStop("");
        dictation.onCleaned("Hi Dana,\n\nThe plumber is coming.", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("Hi Dana,\n\nThe plumber is coming.", field.toString());
    }

    @Test
    public void theSessionIsToldAboutTheSwitchAndTheField() {
        field.cleanup = true;
        field.singleLine = true;
        field.vocabulary.add("Siobhan");
        listen();
        assertEquals(Arrays.asList("start cleanup one line [Siobhan]"), session.calls);
        final int text = android.text.InputType.TYPE_CLASS_TEXT;
        assertTrue(Dictation.isSingleLine(text));
        assertFalse(Dictation.isSingleLine(text | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        assertFalse(Dictation.isSingleLine(text | android.text.InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE));
        assertFalse(Dictation.isSingleLine(0));
    }

    @Test
    public void aSpokenEmojiIsWrittenAndItsWordsCanComeBack() {
        listen();
        dictation.onPartial("On my way heart emoji");
        assertEquals("while speaking too", "On my way ❤️", field.toString());
        dictation.onFinal("On my way heart emoji.", false);
        assertEquals("On my way ❤️", field.toString());
        assertEquals("On my way heart emoji.", field.offered);
        assertTrue(dictation.undo());
        assertEquals("On my way heart emoji.", field.toString());
        assertFalse(dictation.undo());
    }

    @Test
    public void aSpokenEmojiSurvivesTheCleanup() {
        open("");
        field.cleanup = true;
        listen();
        dictation.onKey(FIELD);
        dictation.onFinal("Um on my way heart emoji", true);
        assertEquals("Um on my way ❤️", field.toString());
        dictation.onCleaned("On my way, heart emoji.", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("On my way, ❤️", field.toString());
        assertTrue(dictation.undo());
        assertEquals("Um on my way heart emoji", field.toString());
    }

    @Test
    public void whenTheCleanupChangesNothingTheEmojisWordsCanStillComeBack() {
        open("");
        field.cleanup = true;
        listen();
        dictation.onKey(FIELD);
        dictation.onFinal("Heart emoji", true);
        dictation.onCleaned("Heart emoji", VoiceProtocol.Cleanup.UNCHANGED);
        assertEquals("❤️", field.toString());
        assertFalse(field.composing());
        assertTrue(dictation.undo());
        assertEquals("Heart emoji", field.toString());
    }

    /** One dictation from the key to the final text, without a cleanup. */
    private void say(final String text) {
        listen();
        dictation.onPartial(text);
        dictation.onKey(FIELD);
        dictation.onFinal(text, false);
    }

    @Test
    public void deleteThatTakesOutTheLastDictationOnly() {
        open("Typed.");
        say("One thing.");
        say("Another thing.");
        say("Delete that.");
        assertEquals("Typed. One thing.", field.toString());
        assertFalse(field.composing());
        assertEquals(Dictation.State.IDLE, field.state);
        say("delete that");
        assertEquals("only the last one", "Typed. One thing.", field.toString());
        assertEquals("and it says so", 1, env.told.size());
        say("Undo that.");
        assertEquals("back again", "Typed. One thing. Another thing.", field.toString());
    }

    @Test
    public void undoThatPutsBackWhatWasSaid() {
        dictateAndStop("We ate.");
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        field.cleanup = false;
        say("Undo that");
        assertEquals("We ate. " + RAW, field.toString());
        say("Undo that");
        assertEquals("nothing more to undo", "We ate. " + RAW, field.toString());
        assertEquals(1, env.told.size());
        say("Delete that");
        assertEquals("the raw text is the last dictation now", "We ate.", field.toString());
    }

    @Test
    public void aCommandDoesNotWaitForItsOwnCleanup() {
        open("");
        say("One thing.");
        field.cleanup = true;
        listen();
        dictation.onPartial("Delete that");
        dictation.onKey(FIELD);
        dictation.onFinal("Delete that.", true);
        assertEquals("", field.toString());
        assertEquals(Dictation.State.IDLE, field.state);
        assertEquals("cancel", session.calls.get(session.calls.size() - 1));
        assertTrue(env.timers.isEmpty());
        dictation.onCleaned("Delete that.", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("a late cleanup is ignored", "", field.toString());
    }

    @Test
    public void typedTextIsNeverTouched() {
        open("Typed text");
        say("Delete that.");
        assertEquals("no dictation yet: it is text", "Typed text delete that.".toLowerCase(),
                field.toString().toLowerCase());

        open("");
        say("One thing.");
        dictation.interrupt(); // the user types
        field.text.append(" typed");
        field.cursor = field.text.length();
        say("Delete that.");
        assertTrue(field.toString(), field.toString().startsWith("One thing. typed"));
        assertTrue(field.toString(), field.toString().toLowerCase().endsWith("delete that."));
    }

    @Test
    public void anotherFieldOrAChangedOneIsLeftAlone() {
        open("");
        say("One thing.");
        dictation.onShow("app/2/search/1");
        assertEquals("One thing.", field.toString());
        dictation.onHold("app/2/search/1");
        dictation.onFinal("Undo that.", false);
        assertTrue(field.toString().endsWith("Undo that."));

        open("");
        say("One thing.");
        field.text.setLength(0);
        field.text.append("Sent!");
        field.cursor = 5;
        say("Delete that.");
        assertEquals("the app changed it", "Sent!", field.toString());
    }

    @Test
    public void aCommandHasToBeAllThatWasSaid() {
        for (final String text : new String[] {"Delete that file.", "Undo that change", "Delete", "Delete that, delete that",
                "Don't undo that.", "Delete all of that spam for me.", "I said delete that.", "Delete everything.", "Clear the table."}) {
            assertEquals(text, null, DictationCommand.of(text));
        }
        for (final String text : new String[] {"Delete that.", "delete that", " DELETE THAT! ", "Delete, that.", "Scratch that.",
                // The owner's, 2026-12-25: these were written down as text.
                "Delete all of that.", "Delete all that", "Um, delete that.", "Please delete that.", "Okay, scratch that, please.",
                "No, wait, scratch all of that.", "Erase that.", "Remove this.", "Can you delete that?"}) {
            assertEquals(text, DictationCommand.DELETE, DictationCommand.of(text));
        }
        for (final String text : new String[] {"Undo that?", "Undo.", "Uh, undo that please.", "Put that back."}) {
            assertEquals(text, DictationCommand.UNDO, DictationCommand.of(text));
        }
    }

    @Test
    public void pushToTalkStopsWhenTheKeyIsLetGoAndClosesOnceTheTextIsCleaned() {
        field.cleanup = true;
        dictation.onHold(FIELD);
        dictation.onSessionState(VoiceProtocol.State.LISTENING);
        dictation.onPartial("um hello there");
        dictation.onLetGo(FIELD);
        assertEquals(Arrays.asList("start cleanup", "stop"), session.calls);
        assertEquals(Dictation.State.BUSY, field.state);
        assertTrue("the bar stays while the text is made", field.voiceMode);
        dictation.onFinal("Um hello there.", true);
        assertTrue("and while it is cleaned", field.voiceMode);
        assertEquals(Dictation.State.BUSY, field.state);
        dictation.onCleaned("Hello there.", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("Hello there.", field.toString());
        assertEquals(Dictation.State.IDLE, field.state);
        assertFalse(field.voiceMode);
        assertFalse(dictation.inVoiceMode());
        assertEquals("what was said can still be put back", "Um hello there.", field.offered);
    }

    @Test
    public void pushToTalkLetGoBeforeTheMicrophoneIsOpenJustCloses() {
        dictation.onHold(FIELD);
        dictation.onLetGo(FIELD);
        assertEquals(Arrays.asList("start", "stop"), session.calls);
        dictation.onFinal("", false);
        assertFalse(field.voiceMode);
        assertEquals("", field.toString());
    }

    @Test
    public void pushToTalkHeldAgainWhileTheLastTextIsFinishedListensAfterIt() {
        dictation.onHold(FIELD);
        dictation.onSessionState(VoiceProtocol.State.LISTENING);
        dictation.onLetGo(FIELD);
        dictation.onHoldAgain(FIELD);
        dictation.onFinal("One.", false);
        assertTrue("it did not close", field.voiceMode);
        assertEquals(Arrays.asList("start", "stop", "start"), session.calls);
        dictation.onSessionState(VoiceProtocol.State.LISTENING);
        dictation.onLetGo(FIELD);
        dictation.onFinal("Two.", false);
        assertEquals("One. Two.", field.toString());
        assertFalse(field.voiceMode);
    }

    @Test
    public void pushToTalkHeldAgainAndLetGoAtOnceRecordsNothingMore() {
        dictation.onHold(FIELD);
        dictation.onSessionState(VoiceProtocol.State.LISTENING);
        dictation.onLetGo(FIELD);
        dictation.onHoldAgain(FIELD);
        dictation.onLetGo(FIELD);
        dictation.onFinal("One.", false);
        assertEquals(Arrays.asList("start", "stop"), session.calls);
        assertFalse(field.voiceMode);
    }

    @Test
    public void pushToTalkLetGoAfterTypingEndedItDoesNothing() {
        dictation.onHold(FIELD);
        dictation.onSessionState(VoiceProtocol.State.LISTENING);
        dictation.onPartial("Hello");
        dictation.interrupt(); // a letter typed with the other hand
        assertFalse(field.voiceMode);
        dictation.onLetGo(FIELD);
        assertEquals(Arrays.asList("start", "cancel"), session.calls);
        assertEquals("Hello", field.toString());
    }

    @Test
    public void pushToTalkLetGoAfterBackspacePausedItCloses() {
        dictation.onHold(FIELD);
        dictation.onSessionState(VoiceProtocol.State.LISTENING);
        dictation.pause();
        assertTrue(field.voiceMode);
        dictation.onLetGo(FIELD);
        assertFalse(field.voiceMode);
    }

    @Test
    public void lettingGoMeansNothingOutsidePushToTalksOwnHold() {
        dictation.onLetGo(FIELD);
        dictation.onHoldAgain(FIELD);
        assertTrue(session.calls.isEmpty());
        assertFalse(field.voiceMode);
    }

    @Test
    public void holdingEntersVoiceModeAndTapsStartAndStop() {
        dictation.onKey(FIELD);
        assertTrue("a tap alone does nothing", session.calls.isEmpty());
        dictation.onPress();
        assertEquals("the models get a head start", Arrays.asList("warm"), session.calls);
        dictation.onHold(FIELD);
        assertTrue(field.voiceMode);
        dictation.onSessionState(VoiceProtocol.State.LISTENING);
        dictation.onKey(FIELD);
        dictation.onFinal("One.", false);
        assertEquals("the microphone is off", Dictation.State.IDLE, field.state);
        assertTrue("and voice mode still on", field.voiceMode);
        dictation.onKey(FIELD);
        dictation.onFinal("Two.", false);
        assertEquals("One. Two.", field.toString());
        dictation.onHold(FIELD);
        assertFalse(field.voiceMode);
        assertEquals(Arrays.asList("warm", "start", "stop", "start"), session.calls);
    }

    @Test
    public void leavingWhileListeningStillFinishesTheText() {
        open("");
        field.cleanup = true;
        listen();
        dictation.onPartial("Um hello");
        dictation.onHold(FIELD);
        assertFalse(field.voiceMode);
        assertEquals("stopped, not cancelled", "stop", session.calls.get(session.calls.size() - 1));
        dictation.onFinal("Um hello", true);
        dictation.onCleaned("Hello.", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("Hello.", field.toString());
        assertEquals("Um hello", field.offered);
    }

    @Test
    public void typingLeavesVoiceModeButACursorMoveOnlyPausesIt() {
        listen();
        dictation.onPartial("Hello");
        dictation.pause(); // the cursor, backspace, Enter
        assertEquals("Hello", field.toString());
        assertFalse(field.composing());
        assertEquals(Dictation.State.IDLE, field.state);
        assertTrue(field.voiceMode);
        dictation.onKey(FIELD);
        assertEquals(Dictation.State.STARTING, field.state);
        dictation.interrupt(); // a letter
        assertFalse(field.voiceMode);
        assertEquals(Dictation.State.IDLE, field.state);
    }

    @Test
    public void closingTheKeyboardAnotherFieldAndTheScreenLeaveVoiceMode() {
        for (final Runnable leave : new Runnable[] {() -> dictation.onHide(),
                () -> dictation.onShow("app/2/search/1"), () -> env.screenOff.run()}) {
            open("");
            listen();
            leave.run();
            assertFalse(field.voiceMode);
            assertEquals(Dictation.State.IDLE, field.state);
        }
        open("");
        listen();
        dictation.onFinal("One.", false);
        dictation.onHide();
        assertFalse("also with the microphone off", field.voiceMode);
    }

    @Test
    public void aTapWhileCleaningListensAgainAfterIt() {
        dictateAndStop("");
        dictation.onKey(FIELD);
        assertEquals("the clean text comes first", Dictation.State.BUSY, field.state);
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        assertEquals(CLEAN, field.toString());
        assertEquals(Dictation.State.STARTING, field.state);
        assertEquals("start cleanup", session.calls.get(session.calls.size() - 1));

        dictateAndStop("");
        dictation.onKey(FIELD);
        dictation.onKey(FIELD);
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        assertEquals("tapped twice: no", Dictation.State.IDLE, field.state);
    }

    @Test
    public void aClearEditChangesTheLastDictation() {
        open("Typed.");
        say("Let's meet Tuesday.");
        say("Change Tuesday to Wednesday.");
        assertEquals("Typed. Let's meet Wednesday.", field.toString());
        assertFalse(field.composing());
        assertEquals(Dictation.State.IDLE, field.state);
        assertEquals("Let's meet Tuesday.", field.offered);
        say("Change Wednesday to Friday");
        assertEquals("one after the other", "Typed. Let's meet Friday.", field.toString());
        assertTrue(dictation.undo());
        assertEquals("Typed. Let's meet Wednesday.", field.toString());
        say("Change typed to written.");
        assertTrue("never what was typed", field.toString().startsWith("Typed. Let's meet Wednesday. Change typed"));
    }

    @Test
    public void aClearEditDoesNotWaitForItsOwnCleanup() {
        open("");
        say("Let's meet Tuesday.");
        field.cleanup = true;
        listen();
        dictation.onPartial("Change Tuesday");
        dictation.onKey(FIELD);
        dictation.onFinal("Change Tuesday to Friday.", true);
        assertEquals("Let's meet Friday.", field.toString());
        assertEquals("cancel", session.calls.get(session.calls.size() - 1));
        assertTrue(env.timers.isEmpty());
        dictation.onCleaned("Change Tuesday to Friday.", VoiceProtocol.Cleanup.UNCHANGED);
        assertEquals("Let's meet Friday.", field.toString());
    }

    @Test
    public void scratchThatReplacesTheLastSentence() {
        open("");
        say("We won. Let's meet at three.");
        field.cleanup = true;
        listen();
        dictation.onPartial("Scratch that");
        dictation.onKey(FIELD);
        dictation.onFinal("Scratch that. Um let's meet at five.", true);
        assertEquals("We won. Um let's meet at five.", field.toString());
        assertTrue(field.composing());
        dictation.onCleaned("Scratch that. Let's meet at five.", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("We won. Let's meet at five.", field.toString());
        assertTrue(dictation.undo());
        assertEquals("all of it comes back", "We won. Let's meet at three.", field.toString());

        open("Typed.");
        say("Let's meet at three.");
        say("Scratch that. Call me.");
        assertEquals("Typed. Call me.", field.toString());
        say("Scratch that.");
        assertEquals("alone it deletes", "Typed.", field.toString());
    }

    /** Two dictations, the second maybe about the first; both with cleanup on. */
    private void maybeCorrect() {
        open("");
        field.cleanup = true;
        listen();
        dictation.onKey(FIELD);
        dictation.onFinal("Let's meet at three.", true);
        dictation.onCleaned("Let's meet at three.", VoiceProtocol.Cleanup.UNCHANGED);
        assertFalse(field.editOffered);
        dictation.onKey(FIELD);
        dictation.onKey(FIELD);
        dictation.onFinal("Actually make it four", true);
        dictation.onCleaned("Actually, make it four.", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("Let's meet at three. Actually, make it four.", field.toString());
        assertTrue(field.editOffered);
    }

    @Test
    public void whatMayBeAnEditIsTextUntilTheButtonIsPressed() {
        maybeCorrect();
        dictation.applyEdit();
        assertFalse(field.editOffered);
        assertEquals(Dictation.State.BUSY, field.state);
        assertEquals("rework Let's meet at three. Actually, make it four.", session.calls.get(session.calls.size() - 1));
        dictation.onCleaned("Let's meet at 4:00.", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("Let's meet at 4:00.", field.toString());
        assertEquals(Dictation.State.IDLE, field.state);
        assertTrue(env.timers.isEmpty());
        assertTrue(dictation.undo());
        assertEquals("Let's meet at three. Actually, make it four.", field.toString());
    }

    @Test
    public void anEditTheModelCannotMakeLeavesBothDictations() {
        final String both = "Let's meet at three. Actually, make it four.";
        maybeCorrect();
        dictation.applyEdit();
        dictation.onCleaned("Let's meet at 3:00. Actually, make it 4.", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("only repeated", both, field.toString());
        assertEquals(1, env.told.size());

        maybeCorrect();
        dictation.applyEdit();
        env.advance(Dictation.REWORK_MS);
        assertEquals("no answer", both, field.toString());
        assertEquals(Dictation.State.IDLE, field.state);

        maybeCorrect();
        dictation.applyEdit();
        dictation.interrupt(); // the user types
        assertEquals(Dictation.State.IDLE, field.state);
        dictation.onCleaned("Let's meet at 4:00.", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("too late", both, field.toString());
    }

    @Test
    public void theButtonGoesWithTheNextDictationOrTyping() {
        maybeCorrect();
        dictation.onKey(FIELD);
        assertFalse(field.editOffered);
        maybeCorrect();
        dictation.interrupt();
        assertFalse(field.editOffered);
        dictation.applyEdit();
        assertFalse(session.calls.get(session.calls.size() - 1).startsWith("rework"));
        open("");
        say("Let's meet at three.");
        say("Actually, make it four.");
        assertFalse("not without the cleanup, which would do it", field.editOffered);
    }

    // What a screen reader says.

    @Test
    public void aScreenReaderHearsAPlainDictation() {
        open("We ate.");
        listen();
        dictation.onLevel(0.5f);
        dictation.onPartial("Then we");
        dictation.onKey(FIELD);
        dictation.onSessionState(VoiceProtocol.State.TRANSCRIBING);
        dictation.onFinal("Then we left.", false);
        assertEquals("each step once", Arrays.asList("LISTENING", "HEARD", "ADDED Then we left."), field.said);
        field.said.clear();
        dictation.onHold(FIELD);
        assertEquals(Arrays.asList("CLOSED"), field.said);
    }

    @Test
    public void aScreenReaderHearsTheCleanTextAndTheUndo() {
        dictateAndStop("");
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        assertEquals("not what was said before the cleanup",
                Arrays.asList("LISTENING", "HEARD", "CLEANED " + CLEAN), field.said);
        field.said.clear();
        assertTrue(dictation.undo());
        assertEquals(Arrays.asList("PUT_BACK " + RAW), field.said);
        field.said.clear();
        assertFalse(dictation.undo());
        assertTrue("a plain backspace says nothing here", field.said.isEmpty());
    }

    @Test
    public void aScreenReaderHearsWhenNothingCameOfIt() {
        listen();
        dictation.onFinal("", false);
        assertEquals(Arrays.asList("LISTENING", "NOTHING"), field.said);
        field.said.clear();
        listen();
        dictation.interrupt();
        assertEquals(Arrays.asList("LISTENING", "STOPPED"), field.said);
        field.said.clear();
        dictation.interrupt();
        assertTrue("typing on says nothing", field.said.isEmpty());
    }

    @Test
    public void aScreenReaderHearsTheLastDictationGoAndComeBack() {
        listen();
        dictation.onFinal("Buy milk.", false);
        field.said.clear();
        listen();
        dictation.onFinal("Delete that.", false);
        assertEquals("", field.toString());
        assertEquals(Arrays.asList("LISTENING", "DELETED"), field.said);
        field.said.clear();
        listen();
        dictation.onFinal("Undo that.", false);
        assertEquals(Arrays.asList("LISTENING", "PUT_BACK Buy milk."), field.said);
    }

    @Test
    public void everythingButTheStartHasWords() {
        for (final Dictation.Said said : Dictation.Said.values()) {
            assertEquals(said.name(), said == Dictation.Said.LISTENING, ScreenReader.words(said) == 0);
        }
    }

    @Test
    public void aLanguageWithItsOwnModelNeedsThatModel() {
        open("");
        field.language = "zh";
        dictation.onPress();
        dictation.onHold("box");
        assertEquals("nothing is loaded or recorded", List.of(), session.calls);
        assertFalse(dictation.inVoiceMode());
        assertEquals("the page has the download", List.of("voice page"), env.opened);
        assertEquals(1, env.told.size());
        field.languageReady = true;
        dictation.onPress();
        dictation.onHold("box");
        assertEquals(List.of("warm zh", "start zh"), session.calls);
        dictation.onFinal("你好。", false);
        assertEquals("你好。", field.toString());
        assertEquals("no second page", 1, env.opened.size());
    }

    // ---------- Phase 11: late clean text, stray cursor reports ----------

    @Test
    public void aCleanTextThatComesLateStillTakesItsPlace() {
        dictateAndStop("We ate.");
        env.advance(Dictation.CLEANING_MS);
        assertEquals("the raw text is let go, so the user is not held up", "We ate. " + RAW, field.toString());
        assertFalse(field.composing());
        assertEquals(Dictation.State.IDLE, field.state);
        assertFalse("the voice process is still at it", session.calls.contains("cancel"));
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        assertEquals("We ate. " + CLEAN, field.toString());
        assertEquals(RAW, field.offered);
        assertTrue(dictation.undo());
        assertEquals("We ate. " + RAW, field.toString());
        assertTrue(env.timers.isEmpty());
    }

    @Test
    public void aLateCleanTextIsDroppedOnceTheUserWentOn() {
        final Runnable[] goesOn = {
            () -> dictation.interrupt(), () -> dictation.pause(), () -> env.advance(Dictation.LATE_MS),
            () -> { field.text.append("!"); field.cursor++; }, () -> listen(), () -> dictation.onHide(),
        };
        for (final Runnable way : goesOn) {
            dictateAndStop("");
            env.advance(Dictation.CLEANING_MS);
            way.run();
            final String before = field.toString();
            dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
            assertEquals(before, field.toString());
        }
        // One that changed nothing, or was refused, leaves it too.
        dictateAndStop("");
        env.advance(Dictation.CLEANING_MS);
        dictation.onCleaned(RAW, VoiceProtocol.Cleanup.DRIFTED);
        assertEquals(RAW, field.toString());
        assertEquals(null, field.offered);
    }

    @Test
    public void aLateCleanTextCanStillBeDeletedByVoice() {
        dictateAndStop("");
        env.advance(Dictation.CLEANING_MS);
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        field.cleanup = false;
        say("Delete that.");
        assertEquals("", field.toString());
    }

    /** Apps report the cursor late or twice. The owner's Telegram ended a dictation that way (2026-12-25). */
    @Test
    public void aCursorReportWithTheTextStillInPlaceChangesNothing() {
        dictateAndStop("We ate.");
        dictation.onCursorMoved(true);
        assertEquals("still waiting for its clean text", Dictation.State.BUSY, field.state);
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        assertEquals("We ate. " + CLEAN, field.toString());
        // Afterwards the last dictation is still known.
        dictation.onCursorMoved(true);
        field.cleanup = false;
        say("Um, delete that.");
        assertEquals("We ate.", field.toString());

        // While speaking, before and after the first words.
        open("We ate.");
        listen();
        dictation.onCursorMoved(true);
        assertEquals(Dictation.State.LISTENING, field.state);
        dictation.onPartial("Then we");
        dictation.onCursorMoved(true);
        assertEquals(Dictation.State.LISTENING, field.state);
        dictation.onPartial("Then we left");
        assertEquals("We ate. Then we left", field.toString());
    }

    @Test
    public void aCursorThatReallyMovedStillEndsIt() {
        dictateAndStop("We ate.");
        field.composingStart = -1;
        field.cursor = 3;
        dictation.onCursorMoved(true);
        assertEquals(Dictation.State.IDLE, field.state);
        dictation.onCleaned(CLEAN, VoiceProtocol.Cleanup.CLEANED);
        assertEquals("We ate. " + RAW, field.toString());

        // A selection is never "in place".
        dictateAndStop("We ate.");
        dictation.onCursorMoved(false);
        assertEquals(Dictation.State.IDLE, field.state);

        // Before any words: the cursor left where the session began.
        open("We ate. Then we left.");
        listen();
        field.cursor = 7;
        dictation.onCursorMoved(true);
        assertEquals(Dictation.State.IDLE, field.state);

        // After a dictation, a moved cursor makes "delete that" text again.
        open("");
        say("See you at three.");
        field.cursor = 3;
        dictation.onCursorMoved(true);
        field.cursor = field.text.length();
        say("Delete that.");
        assertEquals("See you at three. Delete that.", field.toString());
    }

    @Test
    public void aBreakAskedForAtTheEndIsWrittenAndTheNextDictationStartsOnItsLine() {
        open("");
        field.cleanup = true;
        listen();
        dictation.onKey(FIELD);
        dictation.onFinal("That worked. New line.", true);
        dictation.onCleaned("That worked.\n", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("That worked.\n", field.toString());
        listen();
        dictation.onKey(FIELD);
        dictation.onFinal("this one too.", true);
        dictation.onCleaned("This one too.", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("That worked.\nThis one too.", field.toString());
        field.cleanup = false;
        say("Delete that.");
        assertEquals("That worked.\n", field.toString());
    }

    /** The owner's recording, 2026-12-25: Enter after the sentence, and "Delete that." was written down. */
    @Test
    public void deleteThatStillWorksAfterEnter() {
        open("Kept.\n");
        say("This sentence is a mistake.");
        type("\n");
        dictation.onEnter();
        say("Delete that.");
        assertEquals("as before the dictation", "Kept.\n", field.toString());
        say("Undo that.");
        assertEquals("Kept.\nThis sentence is a mistake.\n", field.toString());

        // Twice Enter, and a stray cursor report in between.
        open("");
        say("This sentence is a mistake.");
        type("\n");
        dictation.onEnter();
        type("\n");
        dictation.onEnter();
        dictation.onCursorMoved(true);
        say("Um, delete that.");
        assertEquals("", field.toString());
    }

    @Test
    public void afterEnterOnlyWhatIsStillThereIsDeleted() {
        // Enter sent the message: the field is empty.
        open("");
        say("See you at three.");
        field.text.setLength(0);
        field.cursor = 0;
        dictation.onEnter();
        say("Delete that.");
        assertEquals("", field.toString());
        assertEquals(1, env.told.size());

        // Typed on after Enter: it is text again.
        open("");
        say("See you at three.");
        type("\n");
        dictation.onEnter();
        type("x");
        dictation.interrupt();
        say("Delete that.");
        assertEquals("See you at three.\nx Delete that.", field.toString());

        // Without Enter, breaks that came some other way are not the keyboard's to delete.
        open("");
        say("See you at three.");
        type("\n");
        say("Delete that.");
        assertEquals("See you at three.\n", field.toString());
    }

    /** The owner's pass, 2026-12-25: the next dictation ran on from the list's last item. */
    @Test
    public void whatIsSaidAfterAListStartsOnItsOwnLine() {
        open("");
        field.cleanup = true;
        listen();
        dictation.onKey(FIELD);
        dictation.onFinal("Agenda. Bullet, budget review. Bullet, launch date.", true);
        dictation.onCleaned("Agenda:\n• Budget review\n• Launch date", VoiceProtocol.Cleanup.CLEANED);
        listen();
        dictation.onPartial("the first");
        assertEquals("Agenda:\n• Budget review\n• Launch date\nThe first", field.toString());
        dictation.onKey(FIELD);
        dictation.onFinal("the first thing I noticed was the smell.", true);
        dictation.onCleaned("The first thing I noticed was the smell.", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("Agenda:\n• Budget review\n• Launch date\nThe first thing I noticed was the smell.", field.toString());
        field.cleanup = false;
        say("Hello.");
        assertEquals("only right after the list",
                "Agenda:\n• Budget review\n• Launch date\nThe first thing I noticed was the smell. Hello.", field.toString());
        say("Delete that.");
        assertEquals("Agenda:\n• Budget review\n• Launch date\nThe first thing I noticed was the smell.", field.toString());
    }

    @Test
    public void aListTheUserWentOnTypingInIsLeftAlone() {
        open("1. Milk\n2. Eggs");
        say("and butter");
        assertEquals("not dictated", "1. Milk\n2. Eggs and butter", field.toString());
    }
}
