package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class TapRecorderTest {
    private static final String OWN = "dev.flowtype.app";

    @Test
    public void onlyFlowTypesOwnPracticeFieldInADebugBuildIsRecorded() {
        final String option = TapRecorder.OPTION + ":3:0";
        assertEquals("3:0", TapRecorder.practicePrompt(option, OWN, OWN, true));
        assertEquals("3:0", TapRecorder.practicePrompt("other, " + option, OWN, OWN, true));
        assertNull("another app can't ask for it", TapRecorder.practicePrompt(option, "com.evil", OWN, true));
        assertNull("not in a release", TapRecorder.practicePrompt(option, OWN, OWN, false));
        assertNull(TapRecorder.practicePrompt(null, OWN, OWN, true));
        assertNull(TapRecorder.practicePrompt(TapRecorder.OPTION + ":3:0\",\"x", OWN, OWN, true));
        assertNull(TapRecorder.practicePrompt(SwipeRecorder.OPTION + ":3:the", OWN, OWN, true));
    }

    @Test
    public void aSentenceIsOneLineOfJson() {
        assertEquals("{\"v\":1,\"index\":3,\"round\":1,\"screen\":\"cover\",\"width\":1080,\"height\":700,"
                + "\"keys\":[[113,0,0,108,160]],\"taps\":[[113,50,70,1234]]}",
                TapRecorder.toJson("3:1", "cover", 1080, 700, "[113,0,0,108,160]", "[113,50,70,1234]"));
    }
}
