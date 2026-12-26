package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import dev.flowtype.ime.TranslatorSpeaker.End;
import dev.flowtype.ime.TranslatorSpeaker.State;
import dev.flowtype.ime.TranslatorSpeaker.Voice;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

public class TranslatorSpeakerTest {
    private static Voice voice(final String name, final String language, final String country) {
        return new Voice(name, new Locale(language, country), false, true, 300, false);
    }

    private static final Voice US = voice("us", "en", "US");
    private static final Voice UK = voice("uk", "en", "GB");
    private static final Voice SPAIN = voice("spain", "es", "ES");
    private static final Voice MEXICO = voice("mexico", "es", "MX");

    private static String chosen(final String language, final String country, final Voice... voices) {
        final Voice voice = TranslatorSpeaker.choose(List.of(voices), language, country);
        return voice == null ? null : voice.name();
    }

    @Test
    public void onlyAnInstalledOfflineVoiceIsUsed() {
        assertEquals("spain", chosen("es", "US", US, SPAIN));
        assertNull(chosen("fr", "US", US, SPAIN));
        assertNull("needs a connection", chosen("es", "US",
                new Voice("n", new Locale("es", "ES"), true, true, 500, true)));
        assertNull("still to be downloaded", chosen("es", "US",
                new Voice("d", new Locale("es", "ES"), false, false, 500, true)));
        assertNull(chosen("es", "US", new Voice("no locale", null, false, true, 500, false)));
        assertNull(chosen("es", "US"));
    }

    @Test
    public void theUsersOwnChoiceComesFirstThenTheirRegion() {
        assertEquals("us", chosen("en", "US", UK, US));
        assertEquals("uk", chosen("en", "GB", US, UK));
        assertEquals("mexico", chosen("es", "MX", SPAIN, MEXICO));
        assertEquals("spain", chosen("es", "US", MEXICO, SPAIN));
        assertEquals("uk", chosen("en", "US", US, new Voice("uk", Locale.UK, false, true, 100, true)));
        assertEquals("better", chosen("en", "US", US, new Voice("better", Locale.US, false, true, 400, false)));
        assertEquals("the same one each time", "a", chosen("en", "US", US, voice("a", "en", "US")));
    }

    @Test
    public void languagesAreWrittenInDifferentWays() {
        assertEquals("s", chosen("es", "MX", SPAIN, voice("s", "spa", "MEX")));
        assertEquals("m", chosen("zh", "US", voice("m", "cmn", "CN")));
        assertEquals("m", chosen("zh", "US", voice("t", "zh", "TW"), voice("m", "zho", "CHN")));
        assertNull("Cantonese", chosen("zh", "HK", voice("c", "zh", "HK"), voice("y", "yue", "HK"), voice("h", "zho", "HKG")));
        assertNull("an unknown language breaks nothing", chosen("fr", "US", voice("x", "qqq", "US"), voice("y", "", "")));
    }

    @Test
    public void longTextsAreCutBetweenSentencesOrWords() {
        assertEquals(List.of("short"), TranslatorSpeaker.pieces("short", 10));
        assertEquals(List.of("One two.", " Three four"), TranslatorSpeaker.pieces("One two. Three four", 12));
        assertEquals(List.of("aaaa bbbb ", "cccc"), TranslatorSpeaker.pieces("aaaa bbbb cccc", 12));
        final String smiles = "\uD83D\uDE00".repeat(9);
        final List<String> pieces = TranslatorSpeaker.pieces(smiles, 5);
        assertEquals(smiles, String.join("", pieces));
        for (final String piece : pieces) assertTrue(piece.length() <= 5 && piece.length() % 2 == 0);
    }

    private static final class Engine implements TranslatorSpeaker.Engine {
        final List<String> calls = new ArrayList<>();
        Consumer<List<Voice>> onVoices;
        Consumer<End> onEnd;
        @Override public void open(final Consumer<List<Voice>> on) { calls.add("open"); onVoices = on; }
        @Override public void speak(final String voice, final List<String> pieces, final Consumer<End> on) {
            calls.add(voice + ": " + String.join("|", pieces));
            onEnd = on;
        }
        @Override public void stop() { calls.add("stop"); }
        @Override public void close() { calls.add("close"); }
    }

    private final Engine mEngine = new Engine();
    private final List<String> mTold = new ArrayList<>();
    private State mLeft;
    private State mRight;
    private TranslatorSpeaker mSpeaker;

    @Before
    public void open() {
        mSpeaker = new TranslatorSpeaker(mEngine, new TranslatorSpeaker.Listener() {
            @Override public void onSpeakers(final State left, final State right) { mLeft = left; mRight = right; }
            @Override public void onNoVoice(final String language) { mTold.add(language); }
            @Override public void onSpeakingFailed() { mTold.add("failed"); }
        }, "US");
        mSpeaker.open("en", "es");
    }

    private void assertStates(final State left, final State right) {
        assertEquals(left, mLeft);
        assertEquals(right, mRight);
    }

    @Test
    public void nothingIsReadWithoutATap() {
        assertStates(State.LOADING, State.LOADING);
        mEngine.onVoices.accept(List.of(US, SPAIN));
        assertStates(State.READY, State.READY);
        mSpeaker.setLanguages("es", "en");
        mSpeaker.stop();
        mSpeaker.close();
        assertEquals(List.of("open", "close"), mEngine.calls);
    }

    @Test
    public void aSecondTapStopsAndTheOtherSideTakesOver() {
        mEngine.onVoices.accept(List.of(US, SPAIN));
        mSpeaker.toggle(true, "Hi");
        assertStates(State.SPEAKING, State.READY);
        mSpeaker.toggle(true, "Hi");
        assertStates(State.READY, State.READY);
        mSpeaker.toggle(true, "Hi");
        final Consumer<End> first = mEngine.onEnd;
        mSpeaker.toggle(false, "Hola");
        assertStates(State.READY, State.SPEAKING);
        first.accept(End.DONE); // late: it isn't the end of this one
        assertStates(State.READY, State.SPEAKING);
        mEngine.onEnd.accept(End.DONE);
        assertStates(State.READY, State.READY);
        assertEquals(List.of("open", "us: Hi", "stop", "us: Hi", "stop", "spain: Hola"), mEngine.calls);
        assertEquals(List.of(), mTold);
    }

    @Test
    public void itStopsWhenTheTextOrTheLanguagesChange() {
        mEngine.onVoices.accept(List.of(US, SPAIN));
        mSpeaker.toggle(false, "Hola");
        mSpeaker.stop();
        assertStates(State.READY, State.READY);
        mSpeaker.toggle(false, "Hola");
        mSpeaker.setLanguages("fr", "en");
        assertStates(State.NO_VOICE, State.READY);
        mSpeaker.toggle(false, "Hello");
        mSpeaker.close();
        assertEquals(List.of("stop", "close"), mEngine.calls.subList(mEngine.calls.size() - 2, mEngine.calls.size()));
        mSpeaker.toggle(false, "Hello");
        assertEquals("closed", "close", mEngine.calls.get(mEngine.calls.size() - 1));
    }

    @Test
    public void aLanguageWithoutAVoiceSaysSo() {
        mEngine.onVoices.accept(List.of(US));
        assertStates(State.READY, State.NO_VOICE);
        mSpeaker.toggle(false, "Hola");
        assertEquals(List.of("es"), mTold);
        mSpeaker.toggle(true, "  ");
        assertEquals("nothing to read", List.of("open"), mEngine.calls);
    }

    @Test
    public void anEarlyTapWaitsForTheVoices() {
        mSpeaker.toggle(true, "Hi");
        assertEquals(List.of("open"), mEngine.calls);
        mEngine.onVoices.accept(List.of(US));
        assertEquals(List.of("open", "us: Hi"), mEngine.calls);
        mEngine.onEnd.accept(End.FAILED);
        assertStates(State.READY, State.NO_VOICE);
        assertEquals(List.of("failed"), mTold);
    }

    @Test
    public void anEarlyTapIsForgottenWhenTheTextChanges() {
        mSpeaker.toggle(true, "Hi");
        mSpeaker.stop();
        mEngine.onVoices.accept(List.of(US));
        assertEquals(List.of("open"), mEngine.calls);
    }

    /** Seen on the Fold7 with Spanish: offered, then "couldn't be read aloud". */
    @Test
    public void aVoiceThatIsntThereAfterAllIsLeftOut() {
        mEngine.onVoices.accept(List.of(US, SPAIN, MEXICO));
        mSpeaker.toggle(false, "Hola");
        mEngine.onEnd.accept(End.NO_VOICE);
        assertStates(State.READY, State.SPEAKING);
        assertEquals("another one reads it", List.of("open", "spain: Hola", "mexico: Hola"), mEngine.calls);
        mEngine.onEnd.accept(End.NO_VOICE);
        assertStates(State.READY, State.NO_VOICE);
        assertEquals("says how to add one", List.of("es"), mTold);
        mSpeaker.toggle(false, "Hola");
        assertEquals("not tried again", 3, mEngine.calls.size());
        mSpeaker.open("en", "es"); // it may have been added since
        mEngine.onVoices.accept(List.of(US, SPAIN));
        assertStates(State.READY, State.READY);
    }

    @Test
    public void anotherFailureKeepsTheVoice() {
        mEngine.onVoices.accept(List.of(US, SPAIN));
        mSpeaker.toggle(false, "Hola");
        mEngine.onEnd.accept(End.FAILED);
        assertStates(State.READY, State.READY);
        assertEquals(List.of("failed"), mTold);
    }
}
