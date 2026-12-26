package dev.flowtype.voice

import org.json.JSONObject
import java.io.File

/** Turns token ids back into text for SentencePiece-style vocabularies ("▁" marks a word start). */
internal class Tokenizer(private val pieces: List<String>, private val special: Set<Int>) {
    fun isWordStart(id: Int) = id !in special && pieces.getOrNull(id)?.startsWith(WORD) == true

    /** A piece that is only punctuation, as the "-" and "." inside and after a number. */
    fun isMark(id: Int) = pieces.getOrNull(id)?.none { it.isLetterOrDigit() } ?: true

    fun decode(ids: List<Int>): String = buildString {
        for (id in ids) if (id !in special && id in pieces.indices) append(pieces[id])
    }.replace(WORD, ' ').trim().replace(Regex(" +"), " ")

    companion object {
        const val WORD = '▁'

        /** Reads a Hugging Face tokenizer.json. */
        fun load(file: File): Tokenizer {
            val json = JSONObject(file.readText())
            val vocab = json.getJSONObject("model").getJSONObject("vocab")
            val pieces = MutableList(vocab.length()) { "" }
            for (key in vocab.keys()) pieces[vocab.getInt(key)] = key
            val added = json.optJSONArray("added_tokens")
            val special = (0 until (added?.length() ?: 0)).map { added!!.getJSONObject(it) }
                .filter { it.optBoolean("special", true) }.map { it.getInt("id") }.toSet()
            return Tokenizer(pieces, special)
        }
    }
}
