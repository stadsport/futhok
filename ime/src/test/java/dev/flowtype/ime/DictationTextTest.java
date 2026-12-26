package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.Test;

public class DictationTextTest {
    private static final Set<String> WORDS = new HashSet<>(Arrays.asList("then", "hello", "and", "the"));

    private static String fit(final String before, final String after, final String raw) {
        return DictationText.fit(before, after, raw, WORDS::contains);
    }

    @Test
    public void anEmptyFieldStartsASentence() {
        assertEquals("Hello there.", fit("", "", "hello there."));
        assertEquals("Hello there.", fit("", "", "  Hello   there. "));
        assertEquals("", fit("", "", "   "));
    }

    @Test
    public void aSpaceBeforeUnlessOneIsThere() {
        assertEquals(" Then we left.", fit("We ate.", "", "Then we left."));
        assertEquals("Then we left.", fit("We ate. ", "", "Then we left."));
        assertEquals("then we left.", fit("We ate and ", "", "Then we left."));
        assertEquals("no double spaces", "Then we left.", fit("We ate.  ", "", " Then we left."));
    }

    @Test
    public void capitalsFollowTheSentence() {
        assertEquals("after a full stop", " Hello.", fit("Done.", "", "hello."));
        assertEquals("after a question", " Hello.", fit("Done?", "", "hello."));
        assertEquals("after a closing quote", " Hello.", fit("He said \"done.\"", "", "hello."));
        assertEquals("on a new line", "Hello.", fit("Dear Sam,\n", "", "hello."));
        assertEquals("mid-sentence", " then we left.", fit("We ate", "", "Then we left."));
        assertEquals("names stay", " John came.", fit("We ate and", "", "John came."));
        assertEquals("so does I", " I came.", fit("We ate and", "", "I came."));
        assertEquals("and I'm", " I'm here.", fit("Yes", "", "I'm here."));
        assertEquals("acronyms", " NASA called.", fit("Then", "", "NASA called."));
    }

    @Test
    public void spacingAgainstPunctuationAndBrackets() {
        assertEquals("no space after an opening bracket", "Then.", fit("(", "", "Then."));
        assertEquals("nor after an opening quote", "then.", fit("He said \"", "", "Then."));
        assertEquals("a bracket opening a sentence", "Then.", fit("Done. (", "", "then."));
        assertEquals("a space after a closing quote", " then.", fit("He said \"no\"", "", "Then."));
        assertEquals("none before a comma", ", then.", fit("Yes", "", ", then."));
        assertEquals("after a comma", " then.", fit("Yes,", "", "Then."));
    }

    @Test
    public void inFrontOfMoreText() {
        assertEquals("a space before the next word", "Hello ", fit("", "world", "Hello"));
        assertEquals("no full stop mid-sentence", " then ", fit("We ate", "we left.", "Then."));
        assertEquals("the full stop stays before a capital", " Then. ", fit("We ate.", "We left.", "Then."));
        assertEquals("none before a space", " then", fit("We ate", " we left.", "Then"));
        assertEquals("none before punctuation", " then", fit("We ate", ", we left.", "Then"));
    }

    private static String search(final String before, final String raw) {
        return DictationText.fitSearch(before, "", raw, WORDS::contains);
    }

    @Test
    public void aSearchIsWrittenAsOneWouldTypeIt() {
        final String word = WORDS.iterator().next();
        final String capital = Character.toUpperCase(word.charAt(0)) + word.substring(1);
        assertEquals(word + " in London", search("", capital + " in London."));
        assertEquals("names keep theirs", "Zorbax", search("", "Zorbax."));
        assertEquals("example.com", search("", "example.com."));
        assertEquals("why not", search("", "why not?"));
        assertEquals("version 3.5", search("", "version 3.5"));
        assertEquals("one two", search("", "um, one\nuh two."));
        assertEquals("uh-huh", search("", "uh-huh"));
        assertEquals("more " + word, "more " + search("more ", capital));
        assertEquals(" " + word, search("more", capital + "."));
        assertEquals("", search("", "Um."));
    }

    @Test
    public void chineseHasNoSpaces() {
        assertEquals("你好。", fit("我来了。", "", "你好。"));
        assertEquals("你好", fit("我说", "他说", "你好"));
        assertEquals("after English", "你好", fit("Hello", "", "你好"));
        assertEquals("before English", "你好", fit("", "Hello", "你好"));
        assertEquals("a sentence starts after a wide full stop", "Then", fit("我来了。", "", "Then"));
    }

    /** Phase 11: "... New line." at the end of a dictation, or at its start. */
    @Test
    public void aBreakAtEitherEndIsKept() {
        assertEquals(" That worked.\n", fit("One.", "", "That worked.\n"));
        assertEquals("no space after it", " That worked.\n", fit("One.", "Two", "That worked.\n"));
        assertEquals("nor before it", "\nThat worked.", fit("One.", "", "\nthat worked."));
        assertEquals("\n\nThat worked. ", fit("One", "Two", " \n\n\n that worked. "));
        assertEquals("only a break", "\n", fit("One.", "", "\n"));
        assertEquals("", fit("One.", "", "  "));
        assertEquals("the next one starts its line", "Then this.", fit("That worked.\n", "", "then this."));
    }
}
