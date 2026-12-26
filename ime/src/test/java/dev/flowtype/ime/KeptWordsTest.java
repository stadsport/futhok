package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class KeptWordsTest {
    @Rule public final TemporaryFolder folder = new TemporaryFolder();

    private File file() {
        return new File(folder.getRoot(), KeptWords.FILE);
    }

    @Test
    public void aKeptWordIsKnownInAnyCapitals() {
        KeptWords kept = new KeptWords(file());
        assertFalse(kept.has("pivj"));
        kept.keep("Pivj");
        assertTrue(kept.has("pivj"));
        assertTrue(kept.has("PIVJ"));
        assertFalse(kept.has("pick"));
    }

    @Test
    public void itIsStillKeptAfterARestart() {
        new KeptWords(file()).keep("pivj");
        assertTrue(new KeptWords(file()).has("pivj"));
    }

    @Test
    public void forgettingLetsItGo() {
        KeptWords kept = new KeptWords(file());
        kept.keep("teh");
        kept.forget("Teh");
        assertFalse(kept.has("teh"));
        assertFalse(new KeptWords(file()).has("teh"));
        assertFalse("an empty list leaves no file", file().exists());
    }

    @Test
    public void onlyWordsAreKept() {
        assertNull(KeptWords.key(""));
        assertNull(KeptWords.key("two words"));
        assertNull(KeptWords.key("abc123"));
        assertNull(KeptWords.key("user@example.com"));
        assertNull(KeptWords.key("x".repeat(KeptWords.LONGEST + 1)));
        assertEquals("don't", KeptWords.key("Don't"));
        assertEquals("naïve", KeptWords.key("Naïve"));
    }

    @Test
    public void theOldestMakeRoom() {
        KeptWords kept = new KeptWords(file());
        for (int i = 0; i < KeptWords.MOST + 5; i++) kept.keep("word" + letters(i));
        assertEquals(KeptWords.MOST, kept.all().size());
        assertFalse(kept.has("word" + letters(0)));
        assertTrue(kept.has("word" + letters(KeptWords.MOST + 4)));
        kept.keep("word" + letters(5)); // used again: the newest now
        assertEquals("word" + letters(5), kept.all().get(KeptWords.MOST - 1));
    }

    private static String letters(int i) {
        return "" + (char) ('a' + i / 26 / 26) + (char) ('a' + i / 26 % 26) + (char) ('a' + i % 26);
    }

    @Test
    public void aBrokenFileIsAnEmptyList() throws IOException {
        Files.write(file().toPath(), new byte[] {(byte) 0xff, (byte) 0xfe, 0, 1, 2});
        assertFalse(new KeptWords(file()).has("pivj"));
        Files.write(file().toPath(), "pivj\nnot a word 1\n\n  teh  \n".getBytes(StandardCharsets.UTF_8));
        assertEquals(Arrays.asList("pivj", "teh"), new KeptWords(file()).all());
    }

    @Test
    public void withoutAFileNothingIsKept() {
        KeptWords none = new KeptWords(null);
        none.keep("pivj");
        assertFalse(none.has("pivj"));
    }

    @Test
    public void theyGoWithTheLearnedWords() throws IOException {
        File phoneA = folder.newFolder("a");
        new KeptWords(new File(phoneA, KeptWords.FILE)).keep("pivj");
        assertTrue(LearnedWordsArchive.size(phoneA) > 0);
        ByteArrayOutputStream export = new ByteArrayOutputStream();
        LearnedWordsArchive.write(phoneA, "", export);

        File phoneB = folder.newFolder("b");
        File staging = new File(phoneB, "staging");
        LearnedWordsArchive.read(new ByteArrayInputStream(export.toByteArray()), staging);
        KeptWords there = new KeptWords(new File(phoneB, KeptWords.FILE));
        there.keep("teh");
        there.addAll(Files.readAllLines(new File(staging, KeptWords.FILE).toPath(), StandardCharsets.UTF_8));
        assertEquals(Arrays.asList("teh", "pivj"), there.all());

        LearnedWordsArchive.deleteAll(phoneB);
        there.reload();
        assertFalse(there.has("teh"));
        assertEquals(0, LearnedWordsArchive.size(phoneB));
    }

    @Test
    public void eachLanguageHasItsOwn() {
        final java.util.Locale spanish = new java.util.Locale("es", "MX"), english = java.util.Locale.US;
        final File mFile = file();
        final KeptWords words = new KeptWords(mFile);
        words.keep("solo", spanish);
        words.keep("teh", english);
        assertTrue(words.has("Solo", new java.util.Locale("es")));
        assertFalse(words.has("solo", english));
        assertFalse(words.has("solo"));
        assertTrue(words.has("teh"));
        assertFalse(words.has("teh", spanish));
        words.forget("solo", english);
        assertTrue(new KeptWords(mFile).has("solo", spanish));
        words.forget("solo", spanish);
        assertFalse(new KeptWords(mFile).has("solo", spanish));
    }

    @Test
    public void aLineNamesItsLanguage() {
        assertEquals("es:año", KeptWords.line(" es:Año "));
        assertEquals("cant", KeptWords.line("cant"));
        assertEquals(null, KeptWords.line("en:cant"));
        assertEquals(null, KeptWords.line("ES:año"));
        assertEquals(null, KeptWords.line("es:a b"));
        assertEquals(null, KeptWords.line("es:fr:año"));
    }
}
