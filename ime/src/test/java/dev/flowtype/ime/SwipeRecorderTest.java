package dev.flowtype.ime;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.junit.Test;

public class SwipeRecorderTest {
    private static final String OWN = "dev.flowtype.app";

    @Test
    public void onlyFlowTypesOwnPracticeFieldInDebugBuilds() {
        String options = "dev.flowtype.swipePractice:12:hello";
        assertArrayEquals(new String[] {"12", "hello", "0"}, SwipeRecorder.practicePrompt(options, OWN, OWN, true));
        assertNull("release build", SwipeRecorder.practicePrompt(options, OWN, OWN, false));
        assertNull("another app", SwipeRecorder.practicePrompt(options, "com.example.chat", OWN, true));
        assertNull("no option", SwipeRecorder.practicePrompt(null, OWN, OWN, true));
        assertNull("other options", SwipeRecorder.practicePrompt("nm,com.example.x", OWN, OWN, true));
    }

    @Test
    public void findsTheOptionAmongOthersAndRejectsOddPrompts() {
        assertArrayEquals(new String[] {"3", "don't", "0"},
                SwipeRecorder.practicePrompt("nm, dev.flowtype.swipePractice:3:don't", OWN, OWN, true));
        assertArrayEquals(new String[] {"3", "hello", "2"},
                SwipeRecorder.practicePrompt("dev.flowtype.swipePractice:3:hello:2", OWN, OWN, true));
        assertNull(SwipeRecorder.practicePrompt("dev.flowtype.swipePractice:3:hello:x", OWN, OWN, true));
        assertNull(SwipeRecorder.practicePrompt("dev.flowtype.swipePractice:3:hello:2:9", OWN, OWN, true));
        assertNull(SwipeRecorder.practicePrompt("dev.flowtype.swipePractice:x:hello", OWN, OWN, true));
        assertNull(SwipeRecorder.practicePrompt("dev.flowtype.swipePractice:1:", OWN, OWN, true));
        assertNull(SwipeRecorder.practicePrompt("dev.flowtype.swipePractice:1:He\"llo", OWN, OWN, true));
    }

    @Test
    public void writesOneJsonLine() throws Exception {
        String line = SwipeRecorder.toJson(new String[] {"4", "hi"}, new int[] {10, 20, 99}, new int[] {5, 6, 99},
                new int[] {0, 16, 99}, 2, new SwipeRecorder.KeyRect[] {new SwipeRecorder.KeyRect(104, 0, 0, 100, 150)},
                1080, 600, 100, 150, "cover");
        assertEquals("{\"v\":1,\"index\":4,\"word\":\"hi\",\"screen\":\"cover\",\"width\":1080,"
                + "\"height\":600,\"keyWidth\":100,\"keyHeight\":150,\"keys\":[[104,0,0,100,150]],"
                + "\"points\":[[10,5,0],[20,6,16]]}", line);
        assertTrue(SwipeRecorder.toJson(new String[] {"4", "hi", "1"}, new int[] {10}, new int[] {5},
                new int[] {0}, 1, new SwipeRecorder.KeyRect[0], 1080, 600, 100, 150, "main")
                .startsWith("{\"v\":1,\"index\":4,\"word\":\"hi\",\"round\":1,\"screen\":\"main\""));
        File file = File.createTempFile("swipes", ".jsonl");
        file.deleteOnExit();
        SwipeRecorder.append(file, line);
        SwipeRecorder.append(file, line);
        assertEquals(2, Files.readAllLines(file.toPath(), StandardCharsets.UTF_8).size());
    }
}
