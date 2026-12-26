package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class EmojiSetTest {
    private static List<String> lines() throws Exception {
        return Files.readAllLines(new File("src/main/assets/emoji/emoji.txt").toPath());
    }

    private static EmojiSet all() throws Exception {
        return EmojiSet.parse(lines(), emoji -> true);
    }

    @Test
    public void everyCategoryIsFilled() throws Exception {
        final EmojiSet set = all();
        int sum = 0;
        for (final String group : EmojiSet.GROUPS) {
            assertTrue(group, set.group(group).size() > 80);
            sum += set.group(group).size();
        }
        assertEquals("no category the panel doesn't show", set.all().size(), sum);
        assertTrue(sum > 1900);
        assertEquals("😀", set.group("smileys").get(0).text);
    }

    @Test
    public void aSkinToneBelongsToItsEmoji() throws Exception {
        final EmojiSet set = all();
        final EmojiSet.Emoji thumb = set.of("👍");
        assertEquals(5, thumb.tones.size());
        assertSame(thumb, set.of("👍🏽"));
        assertSame(set.of("👩‍💻"), set.of("👩🏿‍💻"));
        assertSame("however it is written", set.of("❤️"), set.of("❤"));
        assertNull(set.of(":-)"));
    }

    @Test
    public void emojiThePhoneCannotDrawAreLeftOut() throws Exception {
        final EmojiSet set = EmojiSet.parse(lines(), emoji -> !emoji.contains("🏻") && !emoji.equals("🥺"));
        assertNull(set.of("🥺"));
        assertTrue("no tones on offer that it can't draw", set.of("👍").tones.isEmpty());
    }

    @Test
    public void oneBackspaceTakesAWholeEmoji() throws Exception {
        for (final EmojiSet.Emoji emoji : all().all()) {
            final List<String> versions = new ArrayList<>(emoji.tones);
            versions.add(emoji.text);
            for (final String text : versions) {
                for (final String before : new String[] {"", "Hi ", "x", "1", "😀", "🇫🇷", "👩🏽‍💻", "❤️"}) {
                    assertEquals(emoji.name + " after " + before, text.length(), EmojiText.lastLength(before + text));
                }
            }
        }
    }

    @Test
    public void otherTextGoesOneCharacterAtATime() {
        for (final String text : new String[] {"a", "Hi", "12", "#", "é", "e\u0301", "क\u094D\u200D", "©", "—", " ", "ok\n"}) {
            assertEquals(text, 1, EmojiText.lastLength(text));
        }
        assertEquals(2, EmojiText.lastLength("a\uD835\uDC00")); // a mathematical letter
        assertEquals(1, EmojiText.lastLength("👍 "));
        assertEquals(0, EmojiText.lastLength(""));
    }

    @Test
    public void theNewestComesFirstOnceAndTheListStaysShort() {
        List<String> recent = Collections.emptyList();
        for (final String e : new String[] {"😀", "❤️", "👍🏽", "❤"}) recent = EmojiChoices.withFirst(recent, e);
        assertEquals(Arrays.asList("❤", "👍🏽", "😀"), recent);
        for (int i = 0; i < 100; i++) recent = EmojiChoices.withFirst(recent, "e" + i);
        assertEquals(EmojiChoices.MAX_RECENT, recent.size());
        assertEquals("e99", recent.get(0));
    }

    @Test
    public void theMostUsedComeFirstThenTheLastThenPopularOnes() {
        String counts = "";
        for (final String e : new String[] {"😀", "❤️", "😀", "👍", "❤", "😀"}) counts = EmojiChoices.counted(counts, e);
        assertEquals("one emoji however it is marked", "😀 3 ❤ 2 👍 1", counts);
        final List<String> more = Arrays.asList("🎉", "👍", "🙏", "🔥");
        assertEquals(Arrays.asList("😀", "❤", "👍", "🎉", "🙏"), EmojiChoices.frequent(counts, more, 5));
        assertEquals(Arrays.asList("😀", "❤"), EmojiChoices.frequent(counts, more, 2));
        assertEquals("nothing used yet", more, EmojiChoices.frequent("", more, 9));
        assertEquals("the newer of two as often used", Arrays.asList("👍", "😀"),
                EmojiChoices.frequent(EmojiChoices.counted("😀 1", "👍"), Collections.emptyList(), 9));
        assertEquals("damaged", more, EmojiChoices.frequent("😀 x 🎉 3", more, 9));
    }

    @Test
    public void newHabitsOvertakeOldOnes() {
        String counts = "";
        for (int i = 0; i < 1000; i++) counts = EmojiChoices.counted(counts, "😀");
        for (int i = 0; i < 200; i++) counts = EmojiChoices.counted(counts, "🎉");
        assertEquals("🎉", EmojiChoices.frequent(counts, Collections.emptyList(), 1).get(0));
        for (int i = 0; i < 3000; i++) counts = EmojiChoices.counted(counts, "e" + i);
        assertTrue("stays short", counts.length() < 3000);
    }

    @Test
    public void eachEmojiKeepsItsOwnTone() throws Exception {
        final EmojiSet set = all();
        String chosen = EmojiChoices.withTone("", set.of("👍"), "👍🏽");
        chosen = EmojiChoices.withTone(chosen, set.of("👋"), "👋🏿");
        assertEquals("👍🏽 👋🏿", chosen);
        chosen = EmojiChoices.withTone(chosen, set.of("👍"), "👍🏻");
        assertEquals("👋🏿 👍🏻", chosen);
        assertEquals("back to none", "👍🏻", EmojiChoices.withTone(chosen, set.of("👋"), "👋"));
    }

    /** Nothing is kept from password and private fields. */
    @Test
    public void emojiAreOnlyRememberedWhereTheyMayBe() throws Exception {
        final String latin = "../third_party/latinime/java/src/com/android/inputmethod/";
        final String panel = new String(Files.readAllBytes(
                new File(latin + "keyboard/emoji/EmojiPalettesView.java").toPath()));
        final String bar = new String(Files.readAllBytes(
                new File("src/main/java/dev/flowtype/ime/EmojiSearchBar.java").toPath()));
        for (final String source : new String[] {panel, bar}) {
            for (final String line : source.split("\n")) {
                if (line.contains("mChoices.chooseTone(")) assertTrue(line, line.contains("if (mMayRemember"));
            }
        }
        assertTrue(panel.contains("if (mMayRemember.getAsBoolean()) {\n            mChoices.used(text);"));
        assertTrue(bar.contains("if (mMayRemember) mChoices.used(emoji);"));
        assertFalse(panel.contains("Log."));
        assertTrue(new String(Files.readAllBytes(new File(latin + "latin/LatinIME.java").toPath()))
                .contains("return !mSettings.getCurrent().mInputAttributes.mNoLearning;"));
    }
}
