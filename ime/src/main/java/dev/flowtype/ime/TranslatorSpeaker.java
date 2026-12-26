package dev.flowtype.ime;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.MissingResourceException;
import java.util.function.Consumer;

/**
 * Reads the translator's two texts aloud (docs/phases/phase-8.md, task 4), with the phone's own
 * text-to-speech app. That app gets a text only when the user taps a speaker, and only for a voice
 * that is installed and marked as needing no connection ({@link #choose}). While the translator is open,
 * it is asked which voices it has, so a language without one can show that.
 */
public final class TranslatorSpeaker {
    public enum State {
        /** The voices aren't known yet. */
        LOADING,
        READY,
        SPEAKING,
        /** No installed voice for the language works offline. */
        NO_VOICE
    }

    /** How reading a text ended. */
    public enum End {
        DONE,
        FAILED,
        /** The voice can't be used after all, whatever the list of voices said. */
        NO_VOICE
    }

    /** What the text-to-speech app says about one of its voices. */
    public record Voice(String name, Locale locale, boolean needsNetwork, boolean installed,
            int quality, boolean chosenByUser) {}

    /** The text-to-speech app. Answers come on the main thread, and none after {@link #close}. */
    public interface Engine {
        /** Connects; the voices are empty if there is no such app or it fails. */
        void open(Consumer<List<Voice>> onVoices);
        /** Reads [pieces] one after another; [onEnd] gets how that went, unless stopped before. */
        void speak(String voice, List<String> pieces, Consumer<End> onEnd);
        void stop();
        void close();
    }

    public interface Listener {
        void onSpeakers(State left, State right);
        /** A speaker was tapped, but there is no voice for [language]. */
        void onNoVoice(String language);
        void onSpeakingFailed();
    }

    /** The most a text-to-speech app has to take at once (TextToSpeech.getMaxSpeechInputLength). */
    static final int MAX_PIECE = 3_900;

    /** Where a language is mostly read from, if the phone's own region has no voice for it. */
    private static final Map<String, String> REGIONS =
            Map.of("en", "US", "es", "ES", "fr", "FR", "zh", "CN");

    private final Engine mEngine;
    private final Listener mListener;
    private final String mCountry;
    private boolean mOpen;
    private List<Voice> mVoices; // null until they are known
    private String mFrom;
    private String mTo;
    /** The side that is being read, or null. */
    private Boolean mSpeaking;
    /** Goes up with each text, so that the end of an older one doesn't end a newer one. */
    private int mNumber;
    /** Tapped before the voices were known. */
    private Runnable mWaiting;

    /** [country] is the phone's region, such as "US". */
    public TranslatorSpeaker(final Engine engine, final Listener listener, final String country) {
        mEngine = engine;
        mListener = listener;
        mCountry = country;
    }

    public void open(final String from, final String to) {
        close();
        mOpen = true;
        mFrom = from;
        mTo = to;
        report();
        mEngine.open(voices -> {
            if (!mOpen) return;
            mVoices = voices;
            report();
            final Runnable waiting = mWaiting;
            mWaiting = null;
            if (waiting != null) waiting.run();
        });
    }

    public void setLanguages(final String from, final String to) {
        if (!mOpen) return;
        mFrom = from;
        mTo = to;
        stop();
        report();
    }

    /** A tap on a speaker: reads [text], or stops if that side is being read. */
    public void toggle(final boolean left, final String text) {
        if (!mOpen) return;
        final boolean stopping = mSpeaking != null && mSpeaking == left;
        stop();
        if (stopping) return;
        if (mVoices == null) {
            mWaiting = () -> toggle(left, text);
            return;
        }
        final String language = left ? mFrom : mTo;
        final Voice voice = choose(mVoices, language, mCountry);
        if (voice == null) {
            mListener.onNoVoice(language);
            return;
        }
        if (text.isBlank()) return;
        read(left, text, voice);
    }

    private void read(final boolean left, final String text, final Voice voice) {
        mSpeaking = left;
        final int number = ++mNumber;
        report();
        mEngine.speak(voice.name(), pieces(text, MAX_PIECE), end -> {
            if (number != mNumber || mSpeaking == null) return;
            mSpeaking = null;
            if (end == End.NO_VOICE) {
                readWithAnother(left, text, voice);
                return;
            }
            report();
            if (end == End.FAILED) mListener.onSpeakingFailed();
        });
    }

    /**
     * Seen on the Fold7: a Spanish voice was offered that wasn't downloaded. Such a voice is left out until the translator opens again, and the next best one reads the text.
     */
    private void readWithAnother(final boolean left, final String text, final Voice unusable) {
        mVoices = new ArrayList<>(mVoices);
        mVoices.removeIf(v -> v.name().equals(unusable.name()));
        final String language = left ? mFrom : mTo;
        final Voice voice = choose(mVoices, language, mCountry);
        if (voice != null) {
            read(left, text, voice);
            return;
        }
        report();
        mListener.onNoVoice(language);
    }

    /** The text changed, a dictation starts, or the user wants silence. */
    public void stop() {
        mWaiting = null;
        if (mSpeaking == null) return;
        mSpeaking = null;
        mEngine.stop();
        report();
    }

    public void close() {
        if (!mOpen) return;
        stop();
        mOpen = false;
        mVoices = null;
        mEngine.close();
    }

    private void report() {
        mListener.onSpeakers(state(true), state(false));
    }

    private State state(final boolean left) {
        if (mSpeaking != null && mSpeaking == left) return State.SPEAKING;
        if (mVoices == null) return State.LOADING;
        return choose(mVoices, left ? mFrom : mTo, mCountry) == null ? State.NO_VOICE : State.READY;
    }

    /**
     * The voice for [language], or null: never one that needs a connection or isn't installed. First the
     * one the user chose in Android's settings, then one from the phone's own [country], then from
     * where the language is mostly read from, then the best.
     */
    static Voice choose(final List<Voice> voices, final String language, final String country) {
        final String region = REGIONS.get(language);
        return voices.stream()
                .filter(v -> !v.needsNetwork() && v.installed() && speaks(v.locale(), language))
                .min(Comparator.comparing((Voice v) -> !v.chosenByUser())
                        .thenComparing(v -> !region(v.locale()).equals(country))
                        .thenComparing(v -> !region(v.locale()).equals(region))
                        .thenComparing(v -> -v.quality())
                        .thenComparing(Voice::name))
                .orElse(null);
    }

    /** Text-to-speech apps write a language as "es" or "spa", and Chinese as "zh", "zho" or "cmn". */
    private static boolean speaks(final Locale locale, final String language) {
        if (locale == null) return false;
        if ("zh".equals(language)) {
            // From Hong Kong and Macau it is Cantonese.
            return ("cmn".equals(locale.getLanguage()) || "zho".equals(threeLetters(locale)))
                    && !"HK".equals(region(locale)) && !"MO".equals(region(locale));
        }
        return threeLetters(new Locale(language)).equals(threeLetters(locale));
    }

    private static String threeLetters(final Locale locale) {
        try {
            return locale.getISO3Language();
        } catch (MissingResourceException e) {
            return locale.getLanguage();
        }
    }

    /** With two letters, where some apps have "USA". */
    private static String region(final Locale locale) {
        final String country = locale.getCountry();
        if (country.length() != 3) return country;
        for (final String two : Locale.getISOCountries()) {
            if (new Locale("", two).getISO3Country().equals(country)) return two;
        }
        return country;
    }

    /** [text] in pieces of at most [max], cut after a sentence or a word where there is one. */
    static List<String> pieces(final String text, final int max) {
        final List<String> pieces = new ArrayList<>();
        int start = 0;
        while (text.length() - start > max) {
            int cut = -1;
            for (final String ends : new String[] { ".!?。！？\n", " ,;，；、" }) {
                for (int i = start + max - 1; i >= start + max / 2 && cut < 0; i--) {
                    if (ends.indexOf(text.charAt(i)) >= 0) cut = i + 1;
                }
            }
            if (cut < 0) cut = start + max - (Character.isHighSurrogate(text.charAt(start + max - 1)) ? 1 : 0);
            pieces.add(text.substring(start, cut));
            start = cut;
        }
        pieces.add(text.substring(start));
        return pieces;
    }
}
