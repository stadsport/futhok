package dev.flowtype.ime;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class LearnedWordsArchiveTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private static final String DIR = "UserHistoryDictionary.en_US.dict";

    private File filesWithHistory(String folder, byte[] body) throws IOException {
        File files = tmp.newFolder(folder);
        File dict = new File(files, DIR);
        assertTrue(dict.mkdirs());
        Files.write(new File(dict, DIR + ".body").toPath(), body);
        Files.write(new File(dict, DIR + ".header").toPath(), new byte[] {1, 2, 3});
        // Not learned words: never exported, never touched.
        Files.write(new File(files, "swipe-practice.jsonl").toPath(), new byte[] {9});
        Files.write(new File(files, "contacts.en_US.dict").toPath(), new byte[] {9});
        return files;
    }

    @Test
    public void exportThenImportReplacesLearnedWordsOnly() throws IOException {
        File phoneA = filesWithHistory("a", new byte[] {10, 20, 30});
        ByteArrayOutputStream export = new ByteArrayOutputStream();
        assertEquals(1, LearnedWordsArchive.write(phoneA, "Siobhan\n", export));

        File phoneB = filesWithHistory("b", new byte[] {99});
        File staging = new File(phoneB, "staging");
        assertEquals("Siobhan\n", LearnedWordsArchive.read(new ByteArrayInputStream(export.toByteArray()), staging));
        LearnedWordsArchive.swapInto(staging, phoneB);

        assertArrayEquals(new byte[] {10, 20, 30},
                Files.readAllBytes(new File(phoneB, DIR + "/" + DIR + ".body").toPath()));
        assertTrue(new File(phoneB, "swipe-practice.jsonl").exists());
        assertTrue(new File(phoneB, "contacts.en_US.dict").exists());
        assertFalse(staging.exists());
        assertFalse(new File(phoneB, "flowtype-learned-aside").exists());
    }

    @Test
    public void exportLeavesOutEverythingElse() throws IOException {
        ByteArrayOutputStream export = new ByteArrayOutputStream();
        LearnedWordsArchive.write(filesWithHistory("a", new byte[] {1}), "", export);
        String names = new String(export.toByteArray(), StandardCharsets.ISO_8859_1);
        assertFalse(names.contains("swipe-practice"));
        assertFalse(names.contains("contacts"));
    }

    private static byte[] zip(String... namesAndContents) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (int i = 0; i < namesAndContents.length; i += 2) {
                zip.putNextEntry(new ZipEntry(namesAndContents[i]));
                zip.write(namesAndContents[i + 1].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private void assertRejected(byte[] archive) throws IOException {
        File staging = new File(tmp.getRoot(), "staging");
        try {
            LearnedWordsArchive.read(new ByteArrayInputStream(archive), staging);
            fail("accepted");
        } catch (IOException expected) {
            // The point: nothing escaped the staging folder.
            assertFalse(new File(tmp.getRoot(), "evil").exists());
        }
    }

    @Test
    public void rejectsAnythingThatIsNotAnExport() throws IOException {
        String marker = LearnedWordsArchive.MARKER, text = LearnedWordsArchive.MARKER_TEXT;
        assertRejected(zip(DIR + "/" + DIR + ".body", "x")); // no marker
        assertRejected(zip(marker, text, "../evil", "x")); // escapes the folder
        assertRejected(zip(marker, text, DIR + "/../../evil", "x"));
        assertRejected(zip(marker, text, "shared_prefs/x.xml", "x")); // not learned words
        assertRejected(zip(marker, "something else\n", DIR + "/" + DIR + ".body", "x"));
    }

    @Test
    public void wipeDeletesLearnedWordsOnly() throws IOException {
        File files = filesWithHistory("a", new byte[] {1});
        assertTrue(LearnedWordsArchive.size(files) > 0);
        LearnedWordsArchive.deleteAll(files);
        assertEquals(0, LearnedWordsArchive.size(files));
        assertTrue(new File(files, "contacts.en_US.dict").exists());
    }
}
