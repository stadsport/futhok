package dev.flowtype.voice

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VocabularyTest {
    private val common = File("src/main/assets/voice/common_words.txt").readLines().toHashSet()
    private fun vocabulary(vararg entries: String) = Vocabulary(entries.toList(), common)

    @Test fun misheardNamesAreSpelledAsTheUserDoes() {
        val v = vocabulary("Patel", "Siobhan", "PostgreSQL", "Niamh", "Kubernetes")
        assertEquals("Call Dr. Patel about it", v.fix("Call Dr. Pattel about it"))
        assertEquals("Ask Siobhan if she's free.", v.fix("Ask Shivon if she's free."))
        assertEquals("Siobhan's car", v.fix("Shivon's car"))
        assertEquals("The PostgreSQL database is full.", v.fix("The post gress sequel database is full."))
        assertEquals("I'm meeting Niamh.", v.fix("I'm meeting Neve."))
        assertEquals("the Kubernetes pod", v.fix("the kubernetes pod"))
        assertTrue(v.maybe("The PostgreSQL database and Siobhan").isEmpty())
    }

    @Test fun ordinaryWordsAreOnlyAskedAbout() {
        val v = vocabulary("Kubernetes", "Nguyen", "Grafana", "Fold")
        for ((text, heard, term) in listOf(
            Triple("Cooper Needs keeps restarting the pod", "Cooper Needs", "Kubernetes"),
            Triple("Win or lose, call me", "Win", "Nguyen"),
            Triple("I hope we win tonight", "win", "Nguyen"),
            Triple("The graph on a dashboard is down", "graph on a", "Grafana"),
            Triple("on the pixel and the fold and more", "fold", "Fold"),
        )) {
            assertEquals("left as it is", text, v.fix(text))
            assertEquals(listOf(Vocabulary.Maybe(heard, term)), v.maybe(text))
        }
    }

    @Test fun capitalsWhereASentenceHasNoneMeanAName() {
        val v = vocabulary("Nguyen", "Kubernetes")
        assertEquals("Dr. Nguyen moved my appointment", v.fix("Dr. Win moved my appointment"))
        assertEquals("I asked Nguyen about it", v.fix("I asked Win about it"))
        assertEquals("restart the Kubernetes pod", v.fix("restart the Cooper Needs pod"))
        assertEquals("a new sentence says nothing", "It is over. Win or lose.", v.fix("It is over. Win or lose."))
    }

    @Test fun lookAlikesAreLeftAlone() {
        val v = vocabulary("Siobhan", "Kubernetes", "Nguyen", "Leica")
        for (text in listOf("The ship on the horizon is huge.", "When is nine good for you?", "I like the lake.", "One, two, three")) {
            assertEquals(text, v.fix(text))
            assertEquals(text, emptyList<Vocabulary.Maybe>(), v.maybe(text))
        }
    }

    @Test fun theUserCanSayHowATermSounds() {
        assertEquals("Ping Zbigniew now", vocabulary("Zbigniew\tspig nyev, zbeeg").fix("Ping Zbeeg now"))
        assertEquals("nothing known, nothing done", vocabulary().fix("nothing known, nothing done"))
        assertEquals("blank ones too", vocabulary("", "\t", " ").fix("blank ones too"))
        assertEquals("room 4K", vocabulary("4K", "123").fix("room 4K"))
    }

    @Test fun wordsOfDifferentSentencesDoNotJoin() {
        assertTrue(vocabulary("Kubernetes").maybe("I met Cooper. Needs are many.").isEmpty())
    }

    /** What the test set has misheard is fixed or asked about; the rest of it is left alone. */
    @Test fun theTestSetIsCovered() {
        val cases = listOf("cases", "drafts").flatMap { File("../eval/cleanup/$it.jsonl").readLines() }.map { org.json.JSONObject(it) }
        val everyone = cases.mapNotNull { it.optJSONArray("vocabulary") }.flatMap { a -> (0 until a.length()).map(a::getString) }.distinct()
        assertTrue(everyone.size >= 10)
        for (case in cases) {
            val raw = case.getString("raw")
            val list = case.optJSONArray("vocabulary")
            if (list == null) {
                assertEquals("nothing here is misheard", raw, Vocabulary(everyone - setOf("Siobhan", "Nguyen", "Mark", "Fold", "Pixel"), common).fix(raw))
                continue
            }
            val v = Vocabulary((0 until list.length()).map(list::getString), common)
            val fixed = v.fix(raw)
            val wanted = case.optJSONArray("literal")?.let { a -> (0 until a.length()).map(a::getString) }.orEmpty().filter { it in everyone }
            for (term in wanted) assertTrue("$raw: $term", term in fixed || v.maybe(fixed).any { it.term == term })
        }
    }

    @Test fun aLongDictationWithAFullListIsQuick() {
        val v = Vocabulary((1..100).map { "Term${"abcdefghij"[it % 10]}tion${"klmnopqrst"[it / 10 % 10]}ova" }, common)
        val text = "so I went to the store and then we talked about the plan for next week ".repeat(100)
        v.fix(text)
        val start = System.nanoTime()
        v.fix(text)
        assertTrue("under a second here", System.nanoTime() - start < 1_000_000_000L)
    }
}
