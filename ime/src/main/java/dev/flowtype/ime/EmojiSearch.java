package dev.flowtype.ime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Finds emoji by word. Each has the words of its name, Unicode's search words for it and, for the
 * common ones, everyday words from assets/emoji/keywords.txt ("lol", "thanks"). Every word typed has
 * to start one of an emoji's words; whole words beat beginnings, everyday words beat names, names
 * beat Unicode's words, and the list's order (most used first) breaks ties. No Android code here.
 */
public final class EmojiSearch {
    private static final int KEYWORD = 100;
    private static final int NAME = 80;
    private static final int UNICODE = 70;
    private static final int KEYWORD_START = 60;
    private static final int NAME_START = 40;
    private static final int UNICODE_START = 30;
    /** What being the most used emoji is worth, down to nothing at the end of the list. */
    private static final int POPULAR = 30;

    private static final class Entry {
        final EmojiSet.Emoji emoji;
        final Set<String> name = new LinkedHashSet<>();
        final Set<String> keywords = new LinkedHashSet<>();
        final Set<String> unicode = new LinkedHashSet<>();
        float popularity;

        Entry(final EmojiSet.Emoji emoji) {
            this.emoji = emoji;
        }
    }

    private final List<Entry> mEntries = new ArrayList<>();
    private final List<EmojiSet.Emoji> mPopular = new ArrayList<>();

    /** One word, one clear emoji: everyday words, then names of one word and countries. */
    private final Map<String, EmojiSet.Emoji> mByWord = new HashMap<>();
    private final Set<String> mNotSuggested = new HashSet<>();

    /**
     * [keywords] are the lines of keywords.txt; those for emoji not in [set] are left out.
     * [notSuggested] are the lines of not-suggested.txt.
     */
    public EmojiSearch(final EmojiSet set, final List<String> keywords,
            final List<String> notSuggested) {
        final Map<EmojiSet.Emoji, Entry> byEmoji = new HashMap<>();
        for (final EmojiSet.Emoji emoji : set.all()) {
            final Entry entry = new Entry(emoji);
            Collections.addAll(entry.name, words(emoji.name));
            Collections.addAll(entry.unicode, words(emoji.searchWords));
            mEntries.add(entry);
            byEmoji.put(emoji, entry);
        }
        final List<String[]> lines = new ArrayList<>();
        for (final String line : keywords) {
            if (!line.trim().isEmpty() && !line.startsWith("#")) lines.add(line.trim().split("\\s+"));
        }
        for (int i = 0; i < lines.size(); i++) {
            final String[] line = lines.get(i);
            final Entry entry = byEmoji.get(set.of(line[0]));
            if (entry == null) continue;
            for (int w = 1; w < line.length; w++) entry.keywords.add(line[w].toLowerCase(Locale.ROOT));
            entry.popularity = 1f - (float) i / lines.size();
            mPopular.add(entry.emoji);
            for (final String word : entry.keywords) mByWord.putIfAbsent(word, entry.emoji);
        }
        for (final Entry entry : mEntries) {
            final String name = entry.emoji.name;
            final String[] word = words(name.startsWith("flag: ") ? name.substring(6) : name);
            if (word.length == 1) mByWord.putIfAbsent(word[0], entry.emoji);
        }
        for (final String line : notSuggested) {
            if (!line.startsWith("#")) Collections.addAll(mNotSuggested, words(line));
        }
    }

    private EmojiSet.Emoji byWord(final String word) {
        final EmojiSet.Emoji emoji = mByWord.get(word);
        return emoji != null || word.length() < 4 || !word.endsWith("s") ? emoji
                : mByWord.get(word.substring(0, word.length() - 1));
    }

    /** The emoji to suggest for [word] as it is typed, or null: only for a whole, clear word. */
    public EmojiSet.Emoji suggest(final String word) {
        final String w = word.toLowerCase(Locale.ROOT).replaceAll("['’]", "");
        if (w.length() < 2 || mNotSuggested.contains(w)
                || (w.endsWith("s") && mNotSuggested.contains(w.substring(0, w.length() - 1)))) {
            return null;
        }
        return byWord(w);
    }

    /** Before "emoji", these talk about emoji: "this emoji", "send an emoji", "I love emoji". */
    private static final Set<String> SPEECH_STOPS = new HashSet<>(java.util.Arrays.asList((
            "a an the this that these those my your his her its our their some any no every each all"
            + " which what new same right wrong other another one two first last next different more most"
            + " and or of in on for with to from is are was i you we they it me us"
            + " use used add send find search like love hate want need get see put type insert pick choose"
            + " good great bad best favorite favourite cute funny little big face symbol sign button person hand")
            .split(" ")));

    /**
     * The emoji [words] ask for when "emoji" is said after them: "thumbs up", "heart", "smiley
     * face". All of them have to be about it; null if they are not.
     */
    public EmojiSet.Emoji spoken(final List<String> words) {
        if (words.isEmpty()) return null;
        if (words.size() == 1) {
            final String word = words.get(0);
            if (SPEECH_STOPS.contains(word)) return null;
            final EmojiSet.Emoji known = byWord(word);
            if (known != null) return known;
        }
        Entry best = null;
        float bestScore = 0;
        for (final Entry entry : mEntries) {
            final List<String> name = new ArrayList<>(entry.name);
            final boolean inName = Collections.indexOfSubList(name, words) >= 0;
            float score;
            if (inName && words.size() == name.size()) {
                score = 300;
            } else if (inName && words.size() > 1) {
                score = 200;
            } else {
                score = 100;
                for (final String word : words) {
                    if (SPEECH_STOPS.contains(word) && !word.equals("face")
                            || !entry.name.contains(word) && !entry.keywords.contains(word)
                            && !entry.unicode.contains(word)) {
                        score = 0;
                        break;
                    }
                    if (entry.keywords.contains(word)) score += 20;
                }
                if (score == 0) continue;
            }
            // The most used one, then the one with the shortest name.
            score += POPULAR * entry.popularity - name.size();
            if (score > bestScore) {
                best = entry;
                bestScore = score;
            }
        }
        return best == null ? null : best.emoji;
    }

    static String[] words(final String text) {
        final String t = text.toLowerCase(Locale.ROOT).replaceAll("['’]", "")
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
        return t.isEmpty() ? new String[0] : t.split(" ");
    }

    /** The most used emoji first, for a search with nothing typed yet. */
    public List<EmojiSet.Emoji> popular(final int limit) {
        return new ArrayList<>(mPopular.subList(0, Math.min(limit, mPopular.size())));
    }

    /** Emoji for [query], best first; empty when nothing fits or nothing was typed. */
    public List<EmojiSet.Emoji> find(final String query, final int limit) {
        final String[] typed = words(query);
        if (typed.length == 0) return new ArrayList<>();
        final List<Entry> hits = new ArrayList<>();
        final Map<Entry, Float> scores = new HashMap<>();
        for (final Entry entry : mEntries) {
            float score = 0;
            for (final String word : typed) {
                int s = score(entry, word);
                // "dogs" is also "dog", a little less so.
                if (word.length() >= 4 && word.endsWith("s")) {
                    s = Math.max(s, score(entry, word.substring(0, word.length() - 1)) - 5);
                }
                if (s <= 0) {
                    score = 0;
                    break;
                }
                score += s;
            }
            if (score == 0) continue;
            hits.add(entry);
            scores.put(entry, score / typed.length + POPULAR * entry.popularity);
        }
        hits.sort((a, b) -> Float.compare(scores.get(b), scores.get(a))); // stable: keeps Unicode's order
        final List<EmojiSet.Emoji> out = new ArrayList<>();
        for (final Entry entry : hits.subList(0, Math.min(limit, hits.size()))) out.add(entry.emoji);
        return out;
    }

    private static int score(final Entry entry, final String word) {
        if (entry.keywords.contains(word)) return KEYWORD;
        if (entry.name.contains(word)) return NAME;
        if (entry.unicode.contains(word)) return UNICODE;
        for (final String k : entry.keywords) if (k.startsWith(word)) return KEYWORD_START;
        for (final String n : entry.name) if (n.startsWith(word)) return NAME_START;
        for (final String u : entry.unicode) if (u.startsWith(word)) return UNICODE_START;
        return 0;
    }
}
