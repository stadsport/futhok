package dev.flowtype.ime;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Every emoji this phone can draw, by category and in Unicode's order, from
 * assets/emoji/emoji.txt (built by tools/emoji/emoji.py). No Android code here.
 */
public final class EmojiSet {
    /** The categories, in the panel's order. */
    public static final List<String> GROUPS = Collections.unmodifiableList(Arrays.asList(
            "smileys", "people", "nature", "food", "travel", "activities", "objects", "symbols",
            "flags"));

    public static final class Emoji {
        public final String text;
        public final String name;
        final String searchWords;
        /** The same emoji in the five skin tones, light to dark, or empty. */
        public final List<String> tones;

        Emoji(final String text, final String name, final String searchWords,
                final List<String> tones) {
            this.text = text;
            this.name = name;
            this.searchWords = searchWords;
            this.tones = tones;
        }
    }

    private final Map<String, List<Emoji>> mGroups = new HashMap<>();
    private final Map<String, Emoji> mByText = new HashMap<>();
    private final List<Emoji> mAll = new ArrayList<>();

    /** [drawable] says whether the phone's font has an emoji; newer ones than it has are left out. */
    public static EmojiSet parse(final Iterable<String> lines, final Predicate<String> drawable) {
        final EmojiSet set = new EmojiSet();
        List<Emoji> group = null;
        for (final String line : lines) {
            if (line.isEmpty() || line.startsWith("# ")) continue;
            if (line.startsWith("@")) {
                group = set.mGroups.computeIfAbsent(line.substring(1), k -> new ArrayList<>());
                continue;
            }
            final String[] part = line.split("\t", -1);
            if (group == null || !drawable.test(part[0])) continue;
            // A font that has the first tone has them all.
            final List<String> tones = part.length > 3 ? Arrays.asList(part[3].split(" ")) : null;
            final Emoji emoji = new Emoji(part[0], part[1], part.length > 2 ? part[2] : "",
                    tones != null && drawable.test(tones.get(0)) ? tones : Collections.emptyList());
            group.add(emoji);
            set.mAll.add(emoji);
            set.mByText.put(plain(emoji.text), emoji);
            for (final String tone : emoji.tones) set.mByText.put(plain(tone), emoji);
        }
        return set;
    }

    public List<Emoji> all() {
        return mAll;
    }

    public List<Emoji> group(final String name) {
        return mGroups.getOrDefault(name, Collections.emptyList());
    }

    /** The emoji that [text] is, in whichever skin tone it is; null if the set doesn't have it. */
    public Emoji of(final String text) {
        return mByText.get(plain(text));
    }

    /** Without the marks that only choose between a coloured and a plain drawing. */
    static String plain(final String text) {
        return text.replace("\uFE0F", "").replace("\uFE0E", "");
    }
}
