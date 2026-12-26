package dev.flowtype.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TokenizerTest {
    private val tok = Tokenizer(listOf("<unk>", "<|endoftext|>", "▁Hel", "lo", "▁world", ",", "▁I'm"), setOf(0, 1))

    @Test fun joinsPiecesAndSkipsSpecialTokens() {
        assertEquals("Hello world, I'm", tok.decode(listOf(1, 2, 3, 4, 5, 6, 1)))
    }

    @Test fun readsATokenizerFile() {
        val file = java.io.File.createTempFile("tokenizer", ".json")
        try {
            file.writeText("""{"added_tokens":[{"id":0,"content":"<unk>","special":true}],"model":{"vocab":{"<unk>":0,"▁a":1,"b":2}}}""")
            assertEquals("ab a", Tokenizer.load(file).decode(listOf(1, 2, 0, 1)))
        } finally {
            file.delete()
        }
    }

    @Test fun wordStarts() {
        assertTrue(tok.isWordStart(2)); assertFalse(tok.isWordStart(3)); assertFalse(tok.isWordStart(0))
    }
}
