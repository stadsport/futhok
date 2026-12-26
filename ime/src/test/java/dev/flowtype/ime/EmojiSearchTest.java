package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.Test;

public class EmojiSearchTest {
    private static List<String> lines(final String file) throws Exception {
        return Files.readAllLines(new File("src/main/assets/emoji/" + file).toPath());
    }

    /** As on a phone that can draw everything except families. */
    private static final class Search {
        final EmojiSet set;
        final EmojiSearch search;

        Search() throws Exception {
            set = EmojiSet.parse(lines("emoji.txt"), emoji -> !emoji.contains("👨‍👩‍👧‍👦"));
            search = new EmojiSearch(set, lines("keywords.txt"), lines("not-suggested.txt"));
        }

        List<String> find(final String query, final int limit) {
            return texts(search.find(query, limit));
        }

        List<String> popular(final int limit) {
            return texts(search.popular(limit));
        }

        private static List<String> texts(final List<EmojiSet.Emoji> emoji) {
            return emoji.stream().map(e -> e.text).collect(java.util.stream.Collectors.toList());
        }
    }

    private static Search search() throws Exception {
        return new Search();
    }

    @Test
    public void everydayWordsAndNamesBothFind() throws Exception {
        final Search s = search();
        assertEquals("😂", s.find("lol", 5).get(0));
        assertEquals("😂", s.find("tears of joy", 5).get(0));
        assertEquals("🎉", s.find("Party", 5).get(0));
        assertEquals("❤️", s.find("heart", 5).get(0));
        assertEquals("🦖", s.find("t-rex", 5).get(0));
        assertEquals("🇫🇷", s.find("france", 5).get(0));
    }

    @Test
    public void theStartOfAWordIsEnoughAndEveryWordMustFit() throws Exception {
        final Search s = search();
        assertEquals("🎉", s.find("celebr", 5).get(0));
        assertEquals("🌭", s.find("hot dog", 5).get(0));
        assertTrue(s.find("dog zebra", 5).isEmpty());
        assertTrue(s.find("xyzzy", 5).isEmpty());
        assertTrue(s.find("  ", 5).isEmpty());
    }

    @Test
    public void wholeWordsComeFirstAndPluralsWork() throws Exception {
        final Search s = search();
        assertEquals("🐶", s.find("dog", 5).get(0));
        assertEquals("🐶", s.find("dogs", 5).get(0));
        assertEquals("the more used one first", "😭", s.find("crying", 5).get(0));
        assertEquals(1, s.find("heart", 1).size());
    }

    @Test
    public void theHeartIsOneEmojiHoweverItIsWritten() throws Exception {
        final List<String> found = search().find("red heart", 50);
        assertEquals(1, found.stream().filter(e -> EmojiSet.plain(e).equals("❤")).count());
    }

    @Test
    public void emojiThePhoneCannotDrawAreLeftOut() throws Exception {
        assertFalse(search().find("family", 5).contains("👨‍👩‍👧‍👦"));
        assertEquals(Arrays.asList("😂", "❤️", "🤣"), search().popular(3));
    }

    private static String suggested(final Search s, final String word) {
        final EmojiSet.Emoji emoji = s.search.suggest(word);
        return emoji == null ? null : emoji.text;
    }

    @Test
    public void aWholeClearWordSuggestsItsEmoji() throws Exception {
        final Search s = search();
        assertEquals("🍕", suggested(s, "pizza"));
        assertEquals("🍕", suggested(s, "Pizzas"));
        assertEquals("🎉", suggested(s, "congratulations"));
        assertEquals("🌋", suggested(s, "volcano"));
        assertEquals("🇯🇵", suggested(s, "Japan"));
        assertEquals("not while it is still being typed", null, suggested(s, "pizz"));
        assertEquals(null, suggested(s, "a"));
    }

    @Test
    public void onlyTheWordAtTheCursorCounts() {
        assertEquals("pizza", EmojiSuggestion.lastWord("I want pizza"));
        assertEquals("pizza", EmojiSuggestion.lastWord("pizza "));
        assertEquals("pizza", EmojiSuggestion.lastWord("(pizza"));
        for (final String text : new String[] {"", " ", "pizza  ", "pizza.", "pizza 🍕", "me@pizza", "a.pizza",
                "/pizza", "4pizza", "pizza\n"}) {
            assertEquals(text, null, EmojiSuggestion.lastWord(text));
        }
    }

    @Test
    public void commonAmbiguousAndSoreWordsSuggestNothing() throws Exception {
        final Search s = search();
        for (final String word : new String[] {"the", "and", "like", "right", "back", "work", "time",
                "good", "no", "man", "blue", "jordan", "cancer", "dead", "face", "it", "drinks"}) {
            assertEquals(word, null, suggested(s, word));
        }
    }

    @Test
    public void unicodesOwnWordsAndNewEmojiAreFound() throws Exception {
        final Search s = search();
        assertTrue(s.find("roflmao", 5).contains("😂"));
        assertTrue(s.find("programmer", 20).contains("👩‍💻"));
        assertEquals("newer than the old panel, which stopped in 2015", "🥺", s.find("pleading", 5).get(0));
    }

    @Test
    public void everyWordListEmojiIsInTheSet() throws Exception {
        final EmojiSet all = EmojiSet.parse(lines("emoji.txt"), emoji -> true);
        for (final String line : lines("keywords.txt")) {
            if (!line.isEmpty() && !line.startsWith("#")) assertTrue(line, all.of(line.split(" ")[0]) != null);
        }
    }

    @Test
    public void theWordListIsWellFormed() throws Exception {
        final Set<String> seen = new HashSet<>();
        for (final String line : Files.readAllLines(new File("src/main/assets/emoji/keywords.txt").toPath())) {
            if (line.isEmpty() || line.startsWith("#")) continue;
            final String[] parts = line.split(" ");
            assertTrue(line, parts.length >= 2 && seen.add(EmojiSet.plain(parts[0])));
            for (int i = 1; i < parts.length; i++) assertTrue(line, parts[i].matches("[a-z]+"));
        }
    }

    /** While searching, what is typed goes to the search box before anything could reach the app. */
    @Test
    public void searchKeysNeverReachTheApp() throws Exception {
        final String ime = new String(Files.readAllBytes(new File(
                "../third_party/latinime/java/src/com/android/inputmethod/latin/LatinIME.java").toPath()));
        final int event = ime.indexOf("public void onEvent(");
        final int search = ime.indexOf("if (isSearchingEmoji() && typeIntoEmojiSearch(event)) return;", event);
        assertTrue(search > event && search < ime.indexOf("mInputLogic.onCodeInput(", event));
        final int text = ime.indexOf("public void onTextInput(");
        assertTrue(ime.indexOf("mEmojiSearch.type(rawText);", text) < ime.indexOf("commitText(rawText);", text));
        for (final String file : new String[] {"EmojiSearch", "EmojiSearchBar",
                "EmojiIndex", "EmojiSpeech", "EmojiSet", "EmojiChoices", "EmojiCell", "EmojiText"}) {
            assertFalse(file, new String(Files.readAllBytes(
                    new File("src/main/java/dev/flowtype/ime/" + file + ".java").toPath())).contains("Log."));
        }
    }
}
