package dev.flowtype.ime;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class VoiceBarTest {
    @Test
    public void theCircleFillsTheBarWhileHeldAndGoesTheSameWayBack() {
        assertEquals(0f, VoiceBar.filled(false, 0), 0f);
        assertEquals(1f, VoiceBar.filled(false, VoiceBar.holdMs(false)), 0f);
        assertEquals(1f, VoiceBar.filled(true, 0), 0f);
        assertEquals(0f, VoiceBar.filled(true, VoiceBar.holdMs(true)), 0f);
        float before = 0;
        for (long ms = 0; ms <= VoiceBar.HOLD_MS; ms += 20) {
            final float now = VoiceBar.filled(false, ms);
            assertTrue(now >= before);
            before = now;
        }
    }

    @Test
    public void itSpeedsUpAllTheWayInBothDirections() {
        final long step = VoiceBar.HOLD_MS / 10;
        for (boolean open : new boolean[] {false, true}) {
            final long from = VoiceBar.holdMs(open) - VoiceBar.HOLD_MS;
            float before = 0;
            for (int i = 1; i <= 10; i++) {
                final float moved = Math.abs(VoiceBar.filled(open, from + i * step)
                        - VoiceBar.filled(open, from + (i - 1) * step));
                assertTrue(open + " step " + i, moved > before);
                before = moved;
            }
        }
    }

    @Test
    public void theKeyDoesWhatWasChosenAndInVoiceModeATapAndAHoldMeanTheSameForBoth() {
        // Closed: a tap opens it, or a hold does, also where the key is then held while talking.
        assertEquals(VoiceBar.Press.OPEN_ON_UP, VoiceBar.press(Dictation.MIC_TAP, false));
        assertEquals(VoiceBar.Press.HOLD, VoiceBar.press(Dictation.MIC_HOLD, false));
        assertEquals(VoiceBar.Press.HOLD, VoiceBar.press(Dictation.MIC_TALK, false));
        // Open: a hold closes it; held while talking, the key listens again at once.
        assertEquals(VoiceBar.Press.HOLD, VoiceBar.press(Dictation.MIC_TAP, true));
        assertEquals(VoiceBar.Press.HOLD, VoiceBar.press(Dictation.MIC_HOLD, true));
        assertEquals(VoiceBar.Press.TALK_AGAIN, VoiceBar.press(Dictation.MIC_TALK, true));
    }

    @Test
    public void untilItIsChosenTheKeyFollowsThePushToTalkSwitchOfBefore() {
        assertEquals(Dictation.MIC_TALK, Dictation.micKey(null, true));
        assertEquals(Dictation.MIC_HOLD, Dictation.micKey(null, false));
        assertEquals(Dictation.MIC_HOLD, Dictation.micKey("", false));
        assertEquals(Dictation.MIC_TAP, Dictation.micKey(Dictation.MIC_TAP, true));
        assertEquals(Dictation.MIC_HOLD, Dictation.micKey(Dictation.MIC_HOLD, true));
        assertEquals(Dictation.MIC_TALK, Dictation.micKey(Dictation.MIC_TALK, false));
        assertEquals(Dictation.MIC_TALK, Dictation.micKey("something else", true));
    }

    @Test
    public void aSlowTapInVoiceModeIsStillATap() {
        assertTrue(VoiceBar.TAP_UP_MS < VoiceBar.holdMs(true));
        assertTrue(VoiceBar.TAP_UP_MS >= 3 * VoiceBar.TAP_MS);
    }

    @Test
    public void aTapInVoiceModeDoesNotStartToCloseIt() {
        assertEquals(1f, VoiceBar.filled(true, VoiceBar.TAP_MS), 0f);
    }

    /** Movement means the microphone or the cleanup is at work; the owner's rule. */
    @Test
    public void nothingRipplesWhileTheMicrophoneIsOffAndNothingIsToBeDone() {
        assertFalse(VoiceBar.ripples(Dictation.State.IDLE));
        assertFalse(VoiceBar.ripples(Dictation.State.ERROR));
        assertTrue(VoiceBar.ripples(Dictation.State.LISTENING));
        assertTrue(VoiceBar.ripples(Dictation.State.BUSY));
    }
}
