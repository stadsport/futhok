package dev.flowtype.ime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Emoji by voice (docs/EMOJI.md): "heart emoji" in dictated text becomes the emoji. Done here, by
 * fixed rules, and not by the cleanup model, so it works the same with the cleanup on or off.
 */
public final class EmojiSpeech {
    private EmojiSpeech() {}

    /** "people holding hands: ..." aside, no emoji needs more words than this to ask for it. */
    private static final int MOST_WORDS = 5;

    // The words before "emoji" in the same phrase; quotes and hyphens can be the model's.
    private static final Pattern EMOJI = Pattern.compile("(?<![\\p{L}\\p{N}])emoji(?![\\p{L}\\p{N}'’])",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern WORD_BEFORE = Pattern.compile("([\\p{L}\\p{N}'’]+)[\"“”]?[ \\-]+[\"“”]?$|"
            + "([\\p{L}\\p{N}'’]+)[\"“”]$");

    /** [find] gives the emoji a list of lower-case words asks for, or null. */
    public static String replace(final String text, final Function<List<String>, String> find) {
        final Matcher emoji = EMOJI.matcher(text);
        final StringBuilder out = new StringBuilder();
        int from = 0;
        while (emoji.find()) {
            final List<String> words = new ArrayList<>();
            final List<Integer> starts = new ArrayList<>();
            int end = emoji.start();
            while (words.size() < MOST_WORDS) {
                final Matcher word = WORD_BEFORE.matcher(text.substring(from, end));
                if (!word.find()) break;
                final String w = word.group(1) != null ? word.group(1) : word.group(2);
                words.add(w.toLowerCase(Locale.ROOT).replaceAll("['’]", ""));
                end = from + word.start();
                starts.add(end);
            }
            for (int n = words.size(); n > 0; n--) {
                final List<String> asked = new ArrayList<>(words.subList(0, n));
                Collections.reverse(asked);
                final String found = find.apply(asked);
                if (found == null) continue;
                String before = text.substring(from, starts.get(n - 1));
                // "On my way, heart emoji." An opening quote goes with the words.
                before = before.replaceAll("[\"“”]$", "").replaceAll(",\\s*$", " ");
                out.append(before).append(found);
                from = emoji.end();
                if (from < text.length() && "\"”".indexOf(text.charAt(from)) >= 0) from++;
                if (from < text.length() && ".,".indexOf(text.charAt(from)) >= 0) from++;
                break;
            }
        }
        return out.append(text.substring(from)).toString();
    }
}
