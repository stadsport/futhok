package dev.flowtype.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class ParakeetTest {
    /** A last word cut off with the sound became "sm" for "smell"; the bench checks the words. */
    @Test fun readsOnIntoTheSilenceAfterTheSound() {
        assertEquals("1.9 s of sound, 24 frames, and 0.48 s more", 30, Parakeet.framesToRead(190, 63))
        assertEquals("a full window has no silence after it", 63, Parakeet.framesToRead(500, 63))
        assertEquals("nearly full: up to its end", 63, Parakeet.framesToRead(480, 63))
    }
}
