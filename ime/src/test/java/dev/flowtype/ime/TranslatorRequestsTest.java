package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import dev.flowtype.voice.client.VoiceProtocol.Translation;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

public class TranslatorRequestsTest {
    private final List<String> mAsked = new ArrayList<>();
    private final List<String> mShown = new ArrayList<>();
    private Runnable mTimer;

    private final TranslatorRequests mRequests = new TranslatorRequests(
            new TranslatorRequests.Service() {
        @Override
        public void warm() {
            mAsked.add("warm");
        }

        @Override
        public void translate(final String text, final String from, final String to) {
            mAsked.add(from + ">" + to + " " + text);
        }

        @Override
        public void cancel() {
            mAsked.add("cancel");
        }

        @Override
        public void disconnect() {
            mAsked.add("disconnect");
        }
    }, new TranslatorRequests.Listener() {
        @Override
        public void onWaiting() {
            mShown.add("waiting");
        }

        @Override
        public void onNothing() {
            mShown.add("nothing");
        }

        @Override
        public void onTranslated(final String text, final Translation outcome) {
            mShown.add(text + " " + outcome);
        }
    }, (delayMs, action) -> {
        assertEquals(TranslatorRequests.PAUSE_MS, delayMs);
        assertNull("one timer at a time", mTimer);
        mTimer = action;
        return () -> mTimer = null;
    });

    private void pause() {
        final Runnable action = mTimer;
        mTimer = null;
        action.run();
    }

    @Test
    public void asksOnlyWhenTypingPauses() {
        mRequests.open("en", "es");
        mRequests.onText("H");
        mRequests.onText("Hello");
        mRequests.onText("Hello ");
        assertEquals(List.of("warm"), mAsked);
        pause();
        mRequests.onAnswer("Hola", Translation.TRANSLATED);
        assertEquals(List.of("warm", "en>es Hello"), mAsked);
        assertEquals("Hola TRANSLATED", mShown.get(mShown.size() - 1));
        // A space at the end changes nothing.
        mRequests.onText("Hello  ");
        assertNull(mTimer);
    }

    @Test
    public void anAnswerToAnOlderTextIsDropped() {
        mRequests.open("en", "es");
        mRequests.onText("Hello");
        pause();
        mRequests.onText("Hello there");
        mRequests.onAnswer("Hola", Translation.TRANSLATED);
        assertEquals(List.of("waiting", "waiting"), mShown);
    }

    @Test
    public void anEmptyBoxShowsNothingAndStopsTheWork() {
        mRequests.open("en", "es");
        mRequests.onText("Hello");
        pause();
        mRequests.onText(" ");
        mRequests.onAnswer("Hola", Translation.TRANSLATED);
        assertEquals(List.of("waiting", "nothing"), mShown);
        assertEquals("cancel", mAsked.get(mAsked.size() - 1));
    }

    @Test
    public void closingForgetsTheTextAndLetsTheProcessGo() {
        mRequests.open("en", "es");
        mRequests.onText("Hello");
        mRequests.close();
        assertNull(mTimer);
        assertEquals(List.of("warm", "disconnect"), mAsked);
        mRequests.onAnswer("Hola", Translation.TRANSLATED);
        assertEquals(List.of("waiting"), mShown);
        mRequests.again();
        assertEquals("nothing left to ask", List.of("waiting"), mShown);
    }

    @Test
    public void anotherLanguageAsksAgainForTheSameText() {
        mRequests.open("en", "es");
        mRequests.setLanguages("en", "fr"); // nothing typed yet
        mRequests.onText("Hello");
        pause();
        mRequests.onAnswer("Bonjour", Translation.TRANSLATED);
        mRequests.setLanguages("fr", "en");
        mRequests.onText("Bonjour"); // swapped: the translation is the new text
        pause();
        assertEquals(List.of("warm", "en>fr Hello", "fr>en Bonjour"),
                mAsked.stream().filter(a -> !a.equals("cancel")).toList());
    }

    private java.util.List<String> asked() {
        return mAsked.stream().filter(a -> a.contains(">")).toList();
    }

    @Test
    public void asksOnceADictationIsDone() {
        mRequests.open("en", "es");
        mRequests.setHeld(true);
        mRequests.onText("See");
        mRequests.onText("See you");
        assertNull("not while speaking", mTimer);
        mRequests.setHeld(false);
        pause();
        assertEquals(List.of("en>es See you"), asked());
    }

    @Test
    public void asksAgainForWhatADictationCutOff() {
        mRequests.open("en", "es");
        mRequests.onText("Hello");
        pause();
        mRequests.setHeld(true); // nothing is said, or it goes into the app
        mRequests.setHeld(false);
        pause();
        assertEquals(List.of("en>es Hello", "en>es Hello"), asked());
        mRequests.onAnswer("Hola", Translation.TRANSLATED);
        mRequests.setHeld(true);
        mRequests.setHeld(false);
        assertNull("answered already", mTimer);
    }

    @Test
    public void anAnswerToTheTextBeforeADictationIsDropped() {
        mRequests.open("en", "es");
        mRequests.onText("Hello");
        pause();
        mRequests.setHeld(true);
        mRequests.onText("Hello there");
        final int shown = mShown.size();
        mRequests.onAnswer("Hola", Translation.TRANSLATED);
        assertEquals(shown, mShown.size());
    }

    @Test
    public void aNewViewAsksAgain() {
        mRequests.open("en", "es");
        mRequests.onText("Hello");
        pause();
        mRequests.again();
        pause();
        assertEquals(List.of("warm", "en>es Hello", "en>es Hello"), mAsked);
    }
}
