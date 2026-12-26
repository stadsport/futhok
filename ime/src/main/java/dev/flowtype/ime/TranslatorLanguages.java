package dev.flowtype.ime;

import android.content.SharedPreferences;

import com.android.inputmethod.latin.R;

import dev.flowtype.voice.client.VoiceProtocol;

import java.util.List;
import java.util.Objects;

/**
 * The translator's two languages, by tag; it always translates from the left one into the right one.
 * One of them is always English: nothing else has been tested (docs/BENCHMARKS.md, "Translation").
 */
public final class TranslatorLanguages {
    /** Kept between uses, unlike any text. */
    static final String PREF_FROM = "flow_translator_from";
    static final String PREF_TO = "flow_translator_to";
    private static final String ENGLISH = "en";
    private static final String FIRST_OTHER = "es";

    public final String from;
    public final String to;

    private TranslatorLanguages(final String from, final String to) {
        this.from = from;
        this.to = to;
    }

    /** What the menus offer. */
    public static List<String> all() {
        return VoiceProtocol.TRANSLATOR_LANGUAGES;
    }

    static TranslatorLanguages of(final String from, final String to) {
        final boolean known = all().contains(from) && all().contains(to);
        return known && ENGLISH.equals(from) != ENGLISH.equals(to) ? new TranslatorLanguages(from, to)
                : new TranslatorLanguages(ENGLISH, FIRST_OTHER);
    }

    public static TranslatorLanguages load(final SharedPreferences prefs) {
        return of(prefs.getString(PREF_FROM, ENGLISH), prefs.getString(PREF_TO, FIRST_OTHER));
    }

    public void save(final SharedPreferences prefs) {
        prefs.edit().putString(PREF_FROM, from).putString(PREF_TO, to).apply();
    }

    public TranslatorLanguages swapped() {
        return new TranslatorLanguages(to, from);
    }

    /** After [language] was picked in the left or the right menu; the other side gives way if it must. */
    public TranslatorLanguages with(final boolean left, final String language) {
        if (language.equals(left ? from : to) || !all().contains(language)) return this;
        if (language.equals(left ? to : from)) return swapped();
        // English is on one side already, so this is another language than it.
        return left ? new TranslatorLanguages(language, ENGLISH) : new TranslatorLanguages(ENGLISH, language);
    }

    /** Whether autocorrect and suggestions know the language that is typed. */
    public boolean typesEnglish() {
        return ENGLISH.equals(from);
    }

    /** The language to dictate, if the bundle's speech model, which has the European ones, doesn't know it; else null. */
    public String ownSpeechModel() {
        return VoiceProtocol.OWN_SPEECH_MODEL.contains(from) ? from : null;
    }

    public static int name(final String language) {
        return switch (language) {
            case "es" -> R.string.flow_language_es;
            case "fr" -> R.string.flow_language_fr;
            case "zh" -> R.string.flow_language_zh;
            default -> R.string.flow_language_en;
        };
    }

    @Override
    public boolean equals(final Object other) {
        return other instanceof TranslatorLanguages l && l.from.equals(from) && l.to.equals(to);
    }

    @Override
    public int hashCode() {
        return Objects.hash(from, to);
    }

    @Override
    public String toString() {
        return from + ">" + to;
    }
}
