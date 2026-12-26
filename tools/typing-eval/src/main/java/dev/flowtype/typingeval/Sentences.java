package dev.flowtype.typingeval;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Test sentences: one per line, made into lowercase words of letters and apostrophes. English
 * sentences keep to a-z; with the system property typingeval.locale set to another language
 * (es), letters with accents and that language's ¿ ¡ « » count too.
 */
public final class Sentences {
    private static final Pattern WORD = Pattern.compile("[a-z]+(?:'[a-z]+)*");
    private static final Pattern ALLOWED = Pattern.compile("[A-Za-z' ,.;:!?\"()\\-]+");
    private static final Pattern ACCENTED_WORD = Pattern.compile("[\\p{L}&&\\p{IsLatin}]+(?:'[\\p{L}&&\\p{IsLatin}]+)*");
    private static final Pattern ACCENTED_ALLOWED =
            Pattern.compile("[\\p{IsLatin}' ,.;:!?\u00bf\u00a1\u00ab\u00bb\u2014\"()\\-]+");

    private Sentences() {}

    /** The language being measured: typingeval.locale, English unless set. */
    public static Locale locale() {
        return Locale.forLanguageTag(System.getProperty("typingeval.locale", "en"));
    }

    /** Whether a word is one the measurements type: two or more letters and nothing else. */
    public static boolean letters(String word) {
        return word.length() >= 2 && word.chars().allMatch(Character::isLetter);
    }

    /**
     * The words of a sentence, or null to skip it: sentences with digits, other scripts or
     * symbols are left out, since they would measure the number and symbol keys instead.
     */
    public static List<String> words(String sentence) {
        return words(sentence, !"en".equals(locale().getLanguage()));
    }

    /** {@link #words(String)}, with accented letters allowed or not. */
    public static List<String> words(String sentence, boolean accents) {
        String s = sentence.replace('\u2019', '\'').strip();
        if (s.isEmpty() || !(accents ? ACCENTED_ALLOWED : ALLOWED).matcher(s).matches()) return null;
        List<String> words = new ArrayList<>();
        Matcher m = (accents ? ACCENTED_WORD : WORD).matcher(s.toLowerCase(Locale.ROOT));
        while (m.find()) words.add(m.group());
        return words.size() >= 3 ? words : null;
    }

    /** The first limit usable sentences of a file (tab-separated lines use their last field). */
    public static List<List<String>> read(Path file, int limit) throws IOException {
        List<List<String>> out = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            int tab = line.lastIndexOf('\t');
            List<String> words = words(tab >= 0 ? line.substring(tab + 1) : line);
            if (words != null) out.add(words);
            if (out.size() >= limit) break;
        }
        return out;
    }
}
