package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import dev.flowtype.voice.client.CleanupFacts;
import dev.flowtype.voice.client.VoiceProtocol;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Before;
import org.junit.Ignore;
import org.junit.Test;

/**
 * The debug record of what became of each dictation, and the two problems it is there to find
 * (docs/phases/phase-11.md, task 1): a cleanup that did not run, and text left twice.
 */
public class DictationRecordTest {
    private static final String FIELD = "org.example.chat/7/message/1";

    private DictationFlowTest.Field field;
    private DictationFlowTest.Session session;
    private DictationFlowTest.Env env;
    private Dictation dictation;

    @Before
    public void setUp() {
        DictationRecord.clear();
        DictationRecord.sOn = true;
        open("");
    }

    @After
    public void tearDown() {
        DictationRecord.sOn = false;
        DictationRecord.clear();
    }

    private void open(final String initial) {
        field = new DictationFlowTest.Field(initial);
        field.cleanup = true;
        session = new DictationFlowTest.Session();
        env = new DictationFlowTest.Env();
        dictation = new Dictation(field, session, env);
    }

    private void listen() {
        if (dictation.inVoiceMode()) dictation.onKey(FIELD); else dictation.onHold(FIELD);
        dictation.onSessionState(VoiceProtocol.State.LISTENING);
    }

    private static DictationRecord.Entry last() {
        final List<DictationRecord.Entry> all = DictationRecord.entries();
        return all.get(all.size() - 1);
    }

    private static CleanupFacts facts(final VoiceProtocol.Cleanup outcome, final VoiceProtocol.Refused refused) {
        return new CleanupFacts(6, true, 2100, 2950, 1, 0, Collections.singletonList(outcome), refused, true);
    }

    @Test
    public void aCleanedDictationIsRecordedWithoutItsWords() {
        listen();
        dictation.onPartial("Um the kiwi");
        dictation.onKey(FIELD);
        dictation.onFinal("Um the kiwi is purple.", true);
        dictation.onCleaned("The kiwi is purple.", VoiceProtocol.Cleanup.CLEANED,
                facts(VoiceProtocol.Cleanup.CLEANED, VoiceProtocol.Refused.NOTHING));
        assertEquals("The kiwi is purple.", field.toString());
        final DictationRecord.Entry entry = last();
        assertEquals("org.example.chat", entry.app);
        assertTrue(entry.cleanupAsked);
        assertEquals(5, entry.words);
        assertEquals(VoiceProtocol.Cleanup.CLEANED, entry.outcome);
        assertEquals(DictationRecord.Ended.DONE, entry.ended);
        assertEquals(DictationRecord.Wrote.CLEAN, entry.wrote);
        assertFalse("it got its clean text", entry.whileCleaning);
        assertTrue(entry.listenMs >= 0 && entry.finalMs >= 0 && entry.cleanMs >= 0);
        assertEquals(0, entry.astray + entry.doubled + entry.restarts);
        final String line = entry.line().toLowerCase();
        for (final String word : new String[] {"kiwi", "purple", "message"}) assertFalse(line, line.contains(word));
        assertTrue(line, line.contains("model cold") && line.contains("waited 2100 ms"));
    }

    @Test
    public void aCleanupThatDidNotRunSaysWhy() {
        listen();
        dictation.onKey(FIELD);
        dictation.onFinal("Um the kiwi is purple.", true);
        dictation.onCleaned("Um the kiwi is purple.", VoiceProtocol.Cleanup.TIMED_OUT,
                facts(VoiceProtocol.Cleanup.TIMED_OUT, VoiceProtocol.Refused.NOTHING));
        assertEquals(VoiceProtocol.Cleanup.TIMED_OUT, last().outcome);
        assertEquals(DictationRecord.Wrote.AS_SAID, last().wrote);
        assertTrue(last().facts.getCold());

        listen();
        dictation.onKey(FIELD);
        dictation.onFinal("Call Ana at five.", true);
        dictation.onCleaned("Call Ana at five.", VoiceProtocol.Cleanup.DRIFTED,
                facts(VoiceProtocol.Cleanup.DRIFTED, VoiceProtocol.Refused.NAME));
        assertTrue(last().line(), last().line().contains("refused: name"));
    }

    @Test
    public void anAnswerThatComesAfterTheKeyboardGaveUpIsStillCounted() {
        listen();
        dictation.onKey(FIELD);
        dictation.onFinal("Um the kiwi is purple.", true);
        env.advance(Dictation.CLEANING_MS);
        final DictationRecord.Entry entry = last();
        assertTrue(entry.gaveUp);
        assertEquals(VoiceProtocol.Cleanup.TIMED_OUT, entry.outcome);
        assertNull(entry.lateOutcome);
        assertEquals(DictationRecord.Wrote.AS_SAID, entry.wrote);
        dictation.onCleaned("The kiwi is purple.", VoiceProtocol.Cleanup.CLEANED,
                facts(VoiceProtocol.Cleanup.CLEANED, VoiceProtocol.Refused.NOTHING));
        assertEquals("it is used after all", "The kiwi is purple.", field.toString());
        assertEquals(VoiceProtocol.Cleanup.CLEANED, entry.lateOutcome);
        assertEquals(DictationRecord.Wrote.CLEAN, entry.wrote);
        assertTrue(entry.lateMs >= 0);
    }

    @Test
    public void theRecordSaysWhatMadeTheKeyboardForgetADictation() {
        field.cleanup = false;
        listen();
        dictation.onKey(FIELD);
        dictation.onFinal("See you at three.", false);
        final DictationRecord.Entry entry = last();
        assertNull("still remembered", entry.forgot);
        dictation.onCursorMoved(true);
        assertNull("a report with the text in place forgets nothing", entry.forgot);
        field.cursor = 3;
        dictation.onCursorMoved(true);
        assertEquals(DictationRecord.Ended.CURSOR, entry.forgot);
        assertTrue(entry.line(), entry.line().contains("forgotten by CURSOR"));
    }

    @Test
    public void theRecordSaysWhatEndedADictation() {
        final Runnable[] ways = {
            () -> dictation.interrupt(), () -> dictation.pause(), () -> dictation.onCursorMoved(false),
            () -> dictation.onHide(), () -> dictation.onShow("org.example.other/1/a/1"), () -> env.screenOff.run(),
        };
        final DictationRecord.Ended[] ended = {
            DictationRecord.Ended.TYPED, DictationRecord.Ended.PAUSED, DictationRecord.Ended.CURSOR,
            DictationRecord.Ended.HIDDEN, DictationRecord.Ended.OTHER_FIELD, DictationRecord.Ended.SCREEN_OFF,
        };
        for (int i = 0; i < ways.length; i++) {
            open("");
            listen();
            dictation.onPartial("Then we");
            ways[i].run();
            assertEquals(ended[i], last().ended);
            assertFalse(last().whileCleaning);
            assertEquals(DictationRecord.Wrote.AS_SAID, last().wrote);
        }
        // The one that costs a cleanup: a cursor report while the raw text waits for its clean text.
        open("");
        listen();
        dictation.onKey(FIELD);
        dictation.onFinal("Um then we left.", true);
        dictation.onCursorMoved(false);
        assertEquals(DictationRecord.Ended.CURSOR, last().ended);
        assertTrue(last().whileCleaning);
        assertNull("no cleanup came of it", last().outcome);
        // With nothing going on, a closing keyboard does not rewrite the last entry.
        dictation.onHide();
        assertEquals(DictationRecord.Ended.CURSOR, last().ended);
    }

    @Test
    public void commandsAndEditsAreNotDictationsOfTheirOwn() {
        field.cleanup = false;
        listen();
        dictation.onKey(FIELD);
        dictation.onFinal("See you at three.", false);
        listen();
        dictation.onKey(FIELD);
        dictation.onFinal("Delete that.", false);
        assertEquals(DictationRecord.Ended.COMMAND, last().ended);
        assertEquals(2, DictationRecord.entries().size());
    }

    /** The app restarts input in the same field, as some do when they change the text themselves: the underline ends. */
    private void restartInput() {
        field.composingStart = -1;
        dictation.onShow(FIELD);
    }

    /** The second problem, as it is today. Task 2 turns the three tests after this one on, and this one's numbers to zero. */
    @Test
    public void aRestartWhileSpeakingLeavesTheTextTwiceAndTheRecordSeesIt() {
        listen();
        dictation.onPartial("Then we");
        restartInput();
        dictation.onPartial("Then we left");
        assertEquals("Then weThen we left", field.toString());
        assertEquals(1, last().restarts);
        assertEquals(1, last().doubled);
        assertEquals(1, last().astray);
    }

    @Ignore("Phase 11, task 2: today the field reads 'Then weThen we left.'")
    @Test
    public void aRestartWhileSpeakingDoesNotDoubleTheText() {
        field.cleanup = false;
        listen();
        dictation.onPartial("Then we");
        restartInput();
        dictation.onPartial("Then we left");
        assertEquals("Then we left", field.toString());
        dictation.onKey(FIELD);
        dictation.onFinal("Then we left.", false);
        assertEquals("Then we left.", field.toString());
    }

    @Ignore("Phase 11, task 2: today the field reads 'Um then we left.Then we left.'")
    @Test
    public void aRestartWhileCleaningDoesNotDoubleTheText() {
        listen();
        dictation.onPartial("Um then we left");
        dictation.onKey(FIELD);
        dictation.onFinal("Um then we left.", true);
        restartInput();
        dictation.onCleaned("Then we left.", VoiceProtocol.Cleanup.CLEANED);
        assertEquals("Then we left.", field.toString());
    }

    @Ignore("Phase 11, task 2: today the field reads 'Then we leftThen we left.'")
    @Test
    public void aRestartBeforeTheFinalTextDoesNotDoubleTheText() {
        field.cleanup = false;
        listen();
        dictation.onPartial("Then we left");
        dictation.onKey(FIELD);
        restartInput();
        dictation.onFinal("Then we left.", false);
        assertEquals("Then we left.", field.toString());
    }

    @Test
    public void whenItIsOffNothingIsKept() {
        DictationRecord.sOn = false;
        listen();
        dictation.onPartial("Then we");
        dictation.onKey(FIELD);
        dictation.onFinal("Then we left.", false);
        assertTrue(DictationRecord.entries().isEmpty());
        assertEquals("Then we left.", field.toString());
    }

    @Test
    public void onlyTheLastFiftyAreKept() {
        field.cleanup = false;
        for (int i = 0; i < DictationRecord.KEPT + 5; i++) {
            listen();
            dictation.onKey(FIELD);
            dictation.onFinal("", false);
        }
        assertEquals(DictationRecord.KEPT, DictationRecord.entries().size());
    }

    /** Nothing in an entry can hold what was said: no text but the app's name, no arrays, no objects but states. */
    @Test
    public void anEntryHasNoPlaceForWords() {
        int strings = 0;
        for (final Field f : DictationRecord.Entry.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            final Class<?> type = f.getType();
            if (type == String.class) {
                strings++;
                assertEquals("app", f.getName());
            } else {
                assertTrue(f.getName(), type.isPrimitive() || type.isEnum() || type == CleanupFacts.class);
            }
        }
        assertEquals(1, strings);
        for (final Field f : CleanupFacts.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers())) continue;
            final Class<?> type = f.getType();
            // The one list is of outcomes, as its constructor takes them.
            assertTrue(f.getName(), type.isPrimitive() || type.isEnum() || f.getName().equals("outcomes"));
        }
        assertEquals(Arrays.asList(VoiceProtocol.Cleanup.CLEANED),
                facts(VoiceProtocol.Cleanup.CLEANED, VoiceProtocol.Refused.NOTHING).getOutcomes());
    }
}
