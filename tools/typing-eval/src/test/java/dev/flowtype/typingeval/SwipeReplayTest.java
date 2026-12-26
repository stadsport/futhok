package dev.flowtype.typingeval;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import java.util.List;
import java.util.Map;
import org.junit.Test;

public class SwipeReplayTest {
    private static String record(int index, String word, int x) {
        return "{\"v\":1,\"index\":" + index + ",\"word\":\"" + word + "\",\"screen\":\"cover\","
                + "\"width\":1080,\"height\":640,\"keyWidth\":108,\"keyHeight\":160,"
                + "\"keys\":[[104,0,0,108,160],[-1,0,160,108,160],[32,108,160,400,160]],"
                + "\"points\":[[" + x + ",80,0],[200,90,16]]}";
    }

    @Test
    public void jsonValues() {
        @SuppressWarnings("unchecked")
        Map<String, Object> o = (Map<String, Object>) Json.parse(
                " {\"a\": [1, -2.5, true, null], \"s\": \"q\\\"\\u0041\", \"e\": {}} ");
        assertEquals(List.of(1L, -2.5, true), ((List<?>) o.get("a")).subList(0, 3));
        assertNull(((List<?>) o.get("a")).get(3));
        assertEquals("q\"A", o.get("s"));
        assertEquals(Map.of(), o.get("e"));
    }

    @Test
    public void readsRecordingsKeepingTheLastSwipeOfAWord() {
        List<SwipeReplay.Recording> r = SwipeReplay.read(List.of(
                record(2, "hi", 10), record(0, "go", 20), "", record(2, "hi", 30)));
        assertEquals(2, r.size());
        assertEquals("go", r.get(0).word);
        assertEquals(30, r.get(1).stroke.xs[0]);
        assertEquals(16, r.get(1).stroke.times[1]);
        assertSame("one keyboard, one layout", r.get(0).layout, r.get(1).layout);
    }

    @Test
    public void skipsDamagedLines() {
        List<SwipeReplay.Recording> r = SwipeReplay.read(List.of(
                record(0, "go", 20), "\u0000\u0000\u0000", record(1, "hi", 10).substring(0, 40), record(2, "hi", 10)));
        assertEquals(2, r.size());
    }

    @Test
    public void discardDropsTheSwipeBeforeIt() {
        List<SwipeReplay.Recording> r = SwipeReplay.read(List.of(
                record(0, "go", 20), record(1, "hi", 10), "{\"v\":1,\"discard\":1}"));
        assertEquals(1, r.size());
        assertEquals("go", r.get(0).word);
    }

    @Test
    public void eachRoundKeepsItsOwnSwipes() {
        String round1 = record(2, "hi", 50).replace("\"word\":\"hi\",", "\"word\":\"hi\",\"round\":1,");
        List<SwipeReplay.Recording> r = SwipeReplay.read(List.of(
                record(2, "hi", 10), round1, "{\"v\":1,\"discard\":2,\"round\":1}", round1));
        assertEquals(2, r.size());
        assertEquals(10, r.get(0).stroke.xs[0]); // round 0 untouched by round 1's discard
        assertEquals(50, r.get(1).stroke.xs[0]);
    }

    @Test
    public void theLayoutHasTheKeysTheEngineGets() {
        Layout l = SwipeReplay.read(List.of(record(0, "go", 20))).get(0).layout;
        assertEquals(2, l.keys.size()); // h and space; Shift (-1) is not given to the engine
        assertEquals(1080, l.width);
        assertEquals(640, l.height);
        assertEquals("cover", l.name);
    }
}
