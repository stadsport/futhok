package dev.flowtype.models

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import dev.flowtype.models.FileFetcher.Result
import java.io.File
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Against a server on this computer. Its plain-http address is allowed only by these tests. */
class FetcherTest {
    @get:Rule val temporary = TemporaryFolder()
    private val content = Random(1).nextBytes(2_000_000)
    private val requests = CopyOnWriteArrayList<Map<String, String>>()
    private val threads = Executors.newCachedThreadPool()
    private lateinit var server: HttpServer
    @Volatile private var answer: (HttpExchange) -> Unit = ::serve
    private lateinit var folder: File
    private lateinit var file: ModelManifest.ModelFile

    @Before
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.executor = threads
        server.createContext("/") { exchange ->
            requests += exchange.requestHeaders.entries.associate { it.key.lowercase() to it.value.joinToString() }
            exchange.use { runCatching { answer(it) } }
        }
        server.start()
        folder = temporary.newFolder()
        file = fileOf(content)
    }

    @After
    fun stop() {
        server.stop(0)
        threads.shutdownNow()
    }

    private fun sha256(bytes: ByteArray) =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun fileOf(bytes: ByteArray, path: String = "f") =
        ModelManifest.ModelFile("http://127.0.0.1:${server.address.port}/$path", bytes.size.toLong(), sha256(bytes))

    private fun fetcher() = FileFetcher(folder, Web({ it.openConnection() as HttpURLConnection }, { it.host == "127.0.0.1" }, timeoutMs = 1_500))

    private fun rangeStart(exchange: HttpExchange) =
        exchange.requestHeaders.getFirst("Range")?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0

    /** A normal server: whole files, or from the asked position on. [until] cuts the connection there. */
    private fun serve(exchange: HttpExchange) = serve(exchange, content, content.size)

    private fun serve(exchange: HttpExchange, bytes: ByteArray, until: Int) {
        val from = rangeStart(exchange)
        if (from > 0) exchange.responseHeaders["Content-Range"] = "bytes $from-${bytes.size - 1}/${bytes.size}"
        exchange.sendResponseHeaders(if (from > 0) 206 else 200, (bytes.size - from).toLong())
        exchange.responseBody.write(bytes, from, until - from)
        exchange.responseBody.flush()
    }

    private fun assertComplete() {
        assertArrayEquals(content, fetcher().complete(file).readBytes())
        assertFalse(fetcher().partial(file).exists())
    }

    @Test
    fun downloadsAndChecksAFile() {
        val seen = mutableListOf<Long>()
        assertEquals(Result.Done, fetcher().fetch(file) { seen += it })
        assertComplete()
        assertEquals(content.size.toLong(), seen.last())
        assertEquals(seen.sorted(), seen)
        // Already here: no second request.
        assertEquals(Result.Done, fetcher().fetch(file))
        assertEquals(1, requests.size)
    }

    @Test
    fun saysNothingAboutThePhoneOrTheUser() {
        fetcher().fetch(file)
        assertEquals("Futhok", requests.single()["user-agent"])
        val expected = setOf("user-agent", "accept-encoding", "host", "accept", "connection", "cache-control", "pragma")
        assertEquals(emptySet<String>(), requests.single().keys - expected)
    }

    @Test
    fun continuesAfterALostConnection() {
        answer = { serve(it, content, 700_000) }
        assertEquals(Result.Failed(Problem.NETWORK), fetcher().fetch(file))
        val here = fetcher().present(file)
        assertTrue("kept $here", here in 1..700_000)
        answer = ::serve
        assertEquals(Result.Done, fetcher().fetch(file))
        assertEquals("bytes=$here-", requests.last()["range"])
        assertComplete()
    }

    @Test
    fun startsOverWhenTheServerCannotContinue() {
        fetcher().partial(file).writeBytes(content.copyOf(500_000))
        answer = { it.sendResponseHeaders(200, content.size.toLong()); it.responseBody.write(content) }
        assertEquals(Result.Done, fetcher().fetch(file))
        assertComplete()
    }

    @Test
    fun startsOverOnceWhenTheUnfinishedFileIsDamaged() {
        fetcher().partial(file).writeBytes(ByteArray(500_000))
        assertEquals(Result.Done, fetcher().fetch(file))
        assertEquals(2, requests.size)
        assertComplete()
    }

    @Test
    fun deletesAFileWithTheWrongHash() {
        val changed = content.copyOf().also { it[1_000_000]++ }
        answer = { serve(it, changed, changed.size) }
        assertEquals(Result.Failed(Problem.BAD_FILE), fetcher().fetch(file))
        assertEquals(1, requests.size)
        assertEquals(emptyList<String>(), folder.list()!!.toList())
    }

    @Test
    fun refusesAFileOfAnotherSize() {
        for (size in listOf(content.size - 1, content.size + 1)) {
            answer = { serve(it, content.copyOf(size), size) }
            assertEquals(Result.Failed(Problem.SERVER), fetcher().fetch(file))
            assertEquals(0, fetcher().present(file))
            fetcher().partial(file).writeBytes(content.copyOf(1000))
            assertEquals(Result.Failed(Problem.SERVER), fetcher().fetch(file))
            fetcher().partial(file).delete()
        }
        // Without a length up front, it is noticed on the way.
        answer = { it.sendResponseHeaders(200, 0); it.responseBody.write(content + content) }
        assertEquals(Result.Failed(Problem.SERVER), fetcher().fetch(file))
        assertEquals(emptyList<String>(), folder.list()!!.toList())
    }

    @Test
    fun tellsPassingServerProblemsFromLastingOnes() {
        for ((code, problem) in mapOf(503 to Problem.SERVER_BUSY, 429 to Problem.SERVER_BUSY, 404 to Problem.SERVER, 403 to Problem.SERVER)) {
            answer = { it.sendResponseHeaders(code, -1) }
            assertEquals(Result.Failed(problem), fetcher().fetch(file))
        }
        server.stop(0)
        assertEquals(Result.Failed(Problem.NETWORK), fetcher().fetch(file))
    }

    @Test
    fun followsRedirectsOnlyToAllowedAddresses() {
        fun redirect(to: String): (HttpExchange) -> Unit = {
            if (it.requestURI.path == "/f") {
                it.responseHeaders["Location"] = to
                it.sendResponseHeaders(302, -1)
            } else serve(it)
        }
        for (bad in listOf("http://localhost:${server.address.port}/g", "file:///etc/passwd", "/f")) {
            answer = redirect(bad)
            assertEquals(bad, Result.Failed(Problem.SERVER), fetcher().fetch(file))
        }
        answer = redirect("/g")
        assertEquals(Result.Done, fetcher().fetch(file))
    }

    @Test
    fun onlyHttpsByDefault() {
        val strict = FileFetcher(folder, Web({ it.openConnection() as HttpURLConnection }))
        assertEquals(Result.Failed(Problem.SERVER), strict.fetch(file))
        assertEquals(0, requests.size)
    }

    @Test
    fun stopsAndKeepsWhatIsHere() {
        val fetcher = fetcher()
        assertEquals(Result.Stopped, fetcher.fetch(file) { if (it > 300_000) fetcher.stop() })
        val here = fetcher.present(file)
        assertTrue(here in 300_001 until content.size)
        assertEquals(Result.Stopped, fetcher.fetch(file))
        assertEquals(Result.Done, fetcher().fetch(file))
        assertComplete()
    }

    @Test
    fun stopsWhileTheServerIsSilent() {
        answer = { serve(it, content, 500_000); Thread.sleep(4_000) }
        val fetcher = fetcher()
        val waited = threads.submit<Long> {
            Thread.sleep(300)
            val before = System.nanoTime()
            fetcher.stop()
            (System.nanoTime() - before) / 1_000_000
        }
        assertEquals(Result.Stopped, fetcher.fetch(file))
        assertTrue("stop() returns at once", waited.get() < 200)
        assertTrue(fetcher.present(file) > 0)
    }

    @Test
    fun givesUpOnASilentServer() {
        answer = { serve(it, content, 500_000); Thread.sleep(4_000) }
        assertEquals(Result.Failed(Problem.NETWORK), fetcher().fetch(file))
    }

    @Test
    fun fetchesSmallFilesWithinALimit() {
        val web = Web({ it.openConnection() as HttpURLConnection }, { it.host == "127.0.0.1" }, timeoutMs = 1_500)
        assertArrayEquals(content, web.small(URL(file.url), content.size))
        fun problem(maxBytes: Int) = runCatching { web.small(URL(file.url), maxBytes) }.exceptionOrNull() as Web.Failure
        assertEquals(Problem.SERVER, problem(content.size - 1).problem)
        answer = { it.sendResponseHeaders(404, -1) }
        assertEquals(Problem.SERVER, problem(content.size).problem)
    }

    @Test
    fun replacesAFinishedFileOfTheWrongSize() {
        fetcher().complete(file).writeBytes(content.copyOf(100))
        assertEquals(Result.Done, fetcher().fetch(file))
        assertComplete()
    }

    @Test
    fun aBundleNeedsSpaceForWhatIsMissing() {
        fun fetch(free: Long) = BundleFetcher(folder, fetcher()) { free }.fetch(listOf(file)) { _, _ -> }
        val spare = BundleFetcher.SPARE_SPACE
        assertEquals(Result.Failed(Problem.NO_SPACE), fetch(spare + content.size - 1))
        assertEquals(0, requests.size)
        fetcher().partial(file).writeBytes(content.copyOf(1000))
        assertEquals(Result.Done, fetch(spare + content.size - 1000))
    }

    @Test
    fun aBundleCountsAllItsFilesAndSharedOnesOnce() {
        val second = Random(2).nextBytes(300_000)
        answer = { val bytes = if (it.requestURI.path == "/f") content else second; serve(it, bytes, bytes.size) }
        val files = mapOf("a" to file, "b" to fileOf(second, "g"))
        fun model(vararg ids: String) = ModelManifest.Model("M", ModelManifest.Role.SPEECH, "e",
            listOf(ModelManifest.Backend.CPU), ids.associateBy { "$it.bin" }, "MIT", "A")
        val manifest = ModelManifest(1, 1, files, mapOf("m" to model("a", "b"), "n" to model("b")), emptyMap())
        val bundle = BundleFetcher(folder, fetcher()) { Long.MAX_VALUE }
        val seen = mutableListOf<Pair<Long, Long>>()
        assertEquals(Result.Done, bundle.fetch(bundle.files(manifest, listOf("m", "n"))) { done, all -> seen += done to all })
        assertEquals(2, requests.size)
        assertEquals(2_300_000L to 2_300_000L, seen.last())
        assertEquals(seen.map { it.first }.sorted(), seen.map { it.first })
    }
}
