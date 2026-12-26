package dev.flowtype.voice

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Joins windows that the bench dumped on a phone (`bench.py run stt ... --option windows=dump`), on
 * this computer. The dumps are of real speech, so they stay in `eval-local/reported/windows` and
 * are never committed; without them this test does nothing. Each `*.jsonl` there is a run's
 * `outputs.jsonl`. `expected.json` beside them, if there, maps a clip's id to the text it has to
 * give. What each clip gives is written to `build/window-dumps.txt`.
 */
class WindowDumpTest {
    @Test fun dumpedWindowsJoinToTheExpectedText() {
        val folder = File("../eval-local/reported/windows")
        val vocabulary = File("../models-local/parakeet-tdt-0.6b-v3/tokenizer.json")
        val dumps = folder.listFiles { f -> f.name.endsWith(".jsonl") }?.sorted().orEmpty()
        assumeTrue(dumps.isNotEmpty() && vocabulary.exists())
        val tokenizer = Tokenizer.load(vocabulary)
        val expected = File(folder, "expected.json").takeIf { it.exists() }?.let { JSONObject(it.readText()) } ?: JSONObject()
        val out = StringBuilder()
        val wrong = mutableListOf<String>()
        for (dump in dumps) for (line in dump.readLines().filter { it.isNotBlank() }) {
            val clip = JSONObject(line)
            val dumped = clip.optJSONArray("windows") ?: continue
            val starts = (0 until dumped.length()).map { dumped.getJSONArray(it).getLong(0) }
            val windows = (0 until dumped.length()).map { tokens(dumped.getJSONArray(it).getJSONArray(1)) }
            val text = tokenizer.decode(WindowMerge.merge(windows, starts, 5000, tokenizer::isWordStart, tokenizer::isMark))
            val id = clip.getString("id")
            out.append(id).append(" | ").append(text).append('\n')
            if (expected.has(id) && expected.getString(id) != text) wrong += "$id: $text"
        }
        File("build").mkdirs()
        File("build/window-dumps.txt").writeText(out.toString())
        assertEquals("clips that did not join to their expected text", emptyList<String>(), wrong)
    }

    private fun tokens(dumped: JSONArray) = (0 until dumped.length()).map {
        WindowMerge.Token(dumped.getJSONArray(it).getInt(0), dumped.getJSONArray(it).getLong(1))
    }
}
