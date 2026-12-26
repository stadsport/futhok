package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import dev.flowtype.ime.VocabularyList.Entry;
import java.util.Collections;
import java.util.List;
import org.junit.Test;

public class VocabularyListTest {
    @Test
    public void whatIsSavedComesBack() {
        List<Entry> list = VocabularyList.with(Collections.emptyList(), new Entry("Kubernetes", ""));
        list = VocabularyList.with(list, new Entry(" Siobhan ", "shivon,  shiv awn"));
        assertEquals("Kubernetes\nSiobhan\tshivon, shiv awn\n", VocabularyList.format(list));
        final List<Entry> back = VocabularyList.parse(VocabularyList.format(list));
        assertEquals(2, back.size());
        assertEquals("shivon, shiv awn", back.get(1).sounds);
        assertTrue(VocabularyList.parse("").isEmpty());
    }

    @Test
    public void aTermIsThereOnce() {
        List<Entry> list = VocabularyList.with(Collections.emptyList(), new Entry("Siobhan", ""));
        list = VocabularyList.with(list, new Entry("siobhan", "shivon"));
        assertEquals("siobhan\tshivon\n", VocabularyList.format(list));
        assertTrue(VocabularyList.without(list, new Entry("SIOBHAN", "")).isEmpty());
        assertEquals(1, VocabularyList.with(list, new Entry("  ", "x")).size());
    }

    @Test
    public void anOddFileCannotFillItUp() {
        final StringBuilder text = new StringBuilder("\n\t\n");
        for (int i = 0; i < 500; i++) text.append("term").append(i).append("\tx\ty\n");
        text.append(new String(new char[5000]).replace('\0', 'a'));
        final List<Entry> list = VocabularyList.parse(text.toString());
        assertEquals(VocabularyList.MAX, list.size());
        assertEquals("tabs don't make more fields", "x y", list.get(0).sounds);
        assertEquals(VocabularyList.MAX_LENGTH, VocabularyList.clean(new String(new char[99]).replace('\0', 'a')).length());
    }
}
