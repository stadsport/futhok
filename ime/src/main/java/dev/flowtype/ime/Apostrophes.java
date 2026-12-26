package dev.flowtype.ime;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Words that are missing an apostrophe but are words without it too, so autocorrect leaves them:
 * "cant", "id", "ill". And "i", as autocorrect never touches one letter. Some nearly always mean the
 * contraction. For the others the word before tells: "photo id", but "and id" (docs/DICTIONARY.md,
 * "Missing apostrophes"). "Its", "were" and "well" are left alone: the word before does not tell.
 */
public final class Apostrophes {
    private static final Map<String, String> ALWAYS =
            Map.of("i", "I", "cant", "can't", "wont", "won't", "whats", "what's", "hows", "how's");
    /** Where a new clause starts. */
    private static final Map<String, String> BY_WORD_BEFORE = Map.of("id", "I'd", "ill", "I'll",
            "hell", "he'll", "shed", "she'd", "shell", "she'll", "wed", "we'd", "lets", "let's");
    /** As likely to be meant at the start of a sentence, or a name. */
    private static final Set<String> NOT_FIRST = Set.of("hell", "shell");
    /** "As was his wont", "they are wont to". */
    private static final Set<String> BEFORE_WONT = Set.of("my", "your", "his", "her", "its", "our", "their",
            "am", "is", "are", "was", "were", "be", "been");

    private static Lists sLists;

    private Apostrophes() {}

    /**
     * What [typed] should be, or null to leave it to autocorrect. [previous] is the word before it;
     * null at the start of a sentence or after a comma or the like.
     */
    public static String fix(final String typed, final String previous) {
        final String word = typed.toLowerCase(Locale.ROOT);
        final boolean capital = !typed.equals(word);
        // Only a first capital, as at the start of a sentence; "ID" and "SHED" are typed on purpose.
        if (typed.isEmpty() || !typed.substring(1).equals(word.substring(1)) || typed.equals("I")) return null;
        final String before = previous == null ? null : previous.toLowerCase(Locale.ROOT).replace('\u2019', '\'');
        String fixed = ALWAYS.get(word);
        if (fixed != null) {
            if (word.equals("wont") && before != null && BEFORE_WONT.contains(before)) return null;
        } else {
            fixed = BY_WORD_BEFORE.get(word);
            if (fixed == null) return null;
            // A capital inside a sentence is a name: "Shell".
            if (before == null ? NOT_FIRST.contains(word) : capital || !lists().startsClause(before, word)) return null;
        }
        return capital ? Character.toUpperCase(fixed.charAt(0)) + fixed.substring(1) : fixed;
    }

    /** Whether [typed] is one of the words this is about. */
    public static boolean handles(final String typed) {
        final String word = typed.toLowerCase(Locale.ROOT);
        return ALWAYS.containsKey(word) || BY_WORD_BEFORE.containsKey(word);
    }

    /** The word list made by tools/dict/apostrophes.py. */
    private static final class Lists {
        private final Set<String> mClause = new HashSet<>();
        private final Map<String, Set<String>> mExceptions = new HashMap<>();

        boolean startsClause(final String before, final String word) {
            return mClause.contains(before) && !mExceptions.get(word).contains(before);
        }
    }

    private static synchronized Lists lists() {
        if (sLists == null) {
            final Lists lists = new Lists();
            try (InputStream in = Apostrophes.class.getResourceAsStream("apostrophes.txt");
                    BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                lists.mClause.addAll(Arrays.asList(lines.readLine().split(" ")));
                for (String line = lines.readLine(); line != null; line = lines.readLine()) {
                    final List<String> words = Arrays.asList(line.split(" "));
                    lists.mExceptions.put(words.get(0).replace(":", ""), new HashSet<>(words.subList(1, words.size())));
                }
            } catch (final IOException e) {
                throw new IllegalStateException(e);
            }
            sLists = lists;
        }
        return sLists;
    }
}
