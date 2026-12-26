package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.Test;

public class TapTuningTest {
    private static String meant(final String typed, final String sentence) {
        final StringBuilder out = new StringBuilder();
        for (final int code : TapTuning.meant(typed.chars().toArray(), sentence)) out.append(code == 0 ? '.' : (char) code);
        return out.toString();
    }

    @Test
    public void eachTapIsLinedUpWithItsLetter() {
        assertEquals("the oven", meant("the oven", "the oven"));
        assertEquals("wrong letters are what it learns from", "the oven", meant("thr ovwn", "the oven"));
        assertEquals("one left out", "th oven", meant("th oven", "the oven"));
        final String extra = meant("thxe oven", "the oven");
        assertEquals("an extra one teaches nothing", "the oven", extra.replace(".", ""));
        assertEquals(9, extra.length());
    }

    @Test
    public void somethingElseTeachesNothing() {
        assertEquals("", meant("hello", "the quick jazz band played until six"));
        assertEquals("", meant("", "the oven"));
    }

    @Test
    public void onlyFlowTypesOwnFieldsThatNameASentence() {
        final String own = "dev.flowtype.app";
        assertEquals(3, TapTuning.index("dev.flowtype.tapTuning:3," + own + ".noMicrophoneKey", own, own, 10));
        assertEquals(-1, TapTuning.index("dev.flowtype.tapTuning:3", "com.other", own, 10));
        assertEquals(-1, TapTuning.index("dev.flowtype.tapTuning:10", own, own, 10));
        assertEquals(-1, TapTuning.index("dev.flowtype.tapTuning:x", own, own, 10));
        assertEquals(-1, TapTuning.index("nm", own, own, 10));
        assertEquals(-1, TapTuning.index(null, own, own, 10));
    }

    @Test
    public void theSentencesHaveEveryLetterAndNothingElse() throws Exception {
        final String xml = new String(Files.readAllBytes(new File("src/main/res/values/flowtype_strings.xml").toPath()), "UTF-8");
        final String list = xml.substring(xml.indexOf("\"flow_tuning_sentences\""));
        final Matcher items = Pattern.compile("<item>(.*?)</item>").matcher(list.substring(0, list.indexOf("</string-array>")));
        final StringBuilder all = new StringBuilder();
        while (items.find()) {
            assertTrue(items.group(1), items.group(1).matches("[a-z]+( [a-z]+)*"));
            all.append(items.group(1));
        }
        for (char c = 'a'; c <= 'z'; c++) assertTrue("" + c, all.indexOf("" + c) >= 0);
    }

    /** "Only averages are kept, not what you typed." */
    @Test
    public void theTapsAreNotSavedAnywhere() throws Exception {
        final String code = new String(Files.readAllBytes(new File("src/main/java/dev/flowtype/ime/TapTuning.java").toPath()), "UTF-8");
        for (final String bad : new String[] {"Log.", "File", ".edit()", "Writer", "Bundle"}) assertFalse(bad, code.contains(bad));
        assertTrue(code.contains("mTaps.clear();"));
    }
}
