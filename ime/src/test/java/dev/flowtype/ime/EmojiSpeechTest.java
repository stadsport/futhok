package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;

import java.io.File;
import java.nio.file.Files;
import java.util.List;
import org.junit.BeforeClass;
import org.junit.Test;

public class EmojiSpeechTest {
    private static EmojiSearch sSearch;

    @BeforeClass
    public static void read() throws Exception {
        sSearch = new EmojiSearch(EmojiSet.parse(lines("emoji.txt"), e -> true),
                lines("keywords.txt"), lines("not-suggested.txt"));
    }

    private static List<String> lines(final String file) throws Exception {
        return Files.readAllLines(new File("src/main/assets/emoji/" + file).toPath());
    }

    private static void check(final String said, final String written) {
        assertEquals(said, written, EmojiSpeech.replace(said, words -> {
            final EmojiSet.Emoji emoji = sSearch.spoken(words);
            return emoji == null ? null : emoji.text;
        }));
    }

    @Test
    public void namedEmojiAreWritten() {
        check("Heart emoji", "❤️");
        check("I'm on my way heart emoji", "I'm on my way ❤️");
        check("Thumbs up emoji.", "👍");
        check("Happy birthday, party popper emoji, see you soon.", "Happy birthday 🎉 see you soon.");
        check("send pizza emoji", "send 🍕");
        check("That's hilarious. Laughing emoji. See you.", "That's hilarious. 😂 See you.");
        check("Red heart emoji fire emoji", "❤️ 🔥");
        check("smiley face emoji", "😊");
        check("see no evil emoji", "🙈");
        check("fire truck emoji", "🚒");
        check("blue heart emoji", "💙");
        check("France emoji", "🇫🇷");
        check("Are you coming \"pizza\" emoji?", "Are you coming 🍕?");
        check("I'd like heart emoji", "I'd like ❤️");
    }

    @Test
    public void talkAboutEmojiStaysAsItIs() {
        for (final String said : new String[] {
                "I love emoji", "Add the emoji panel", "this emoji is great", "Which emoji did you use?",
                "send me an emoji", "three heart emojis", "emoji", "The emoji's color is off",
                "I like your new emoji.", "I have a heart. Emoji are fun.", "no emoji please"}) {
            check(said, said);
        }
    }

    @Test
    public void lineBreaksStay() {
        check("Hi Dana,\n\nSee you soon, sun emoji.\nBye", "Hi Dana,\n\nSee you soon 🌞\nBye");
    }
}
