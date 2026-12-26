package dev.flowtype.models

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * FlowType's only way to the internet. Requests carry no cookies or identifiers: only the address,
 * the position to continue from and a fixed user agent (Java's own would name the phone's model).
 */
internal class Web(
    private val open: (URL) -> HttpURLConnection,
    private val mayOpen: (URL) -> Boolean = { it.protocol == "https" },
    /** How long a silent server is waited for. */
    private val timeoutMs: Int = 20_000,
) {
    class Failure(val problem: Problem) : Exception()
    class Stopped : Exception()

    @Volatile var stopped = false
        private set
    @Volatile private var connection: HttpURLConnection? = null

    /** Ends a running request soon, from any thread, and any later one at once. */
    fun stop() {
        stopped = true
        // Some HTTP clients wait for a running read here, so never on the caller's thread.
        connection?.let { thread(isDaemon = true, name = "stop-download") { it.disconnect() } }
    }

    fun checkStopped() {
        if (stopped) throw Stopped()
    }

    /** Opens [first], following redirects only to addresses [mayOpen] allows. */
    fun request(first: URL, from: Long = 0): HttpURLConnection {
        var url = first
        repeat(MAX_REDIRECTS + 1) {
            checkStopped()
            if (!mayOpen(url)) throw Failure(Problem.SERVER)
            val http = open(url)
            connection = http
            http.instanceFollowRedirects = false
            http.connectTimeout = timeoutMs
            http.readTimeout = timeoutMs
            http.useCaches = false
            http.setRequestProperty("User-Agent", "Futhok")
            http.setRequestProperty("Accept-Encoding", "identity")
            if (from > 0) http.setRequestProperty("Range", "bytes=$from-")
            checkStopped()
            val code = http.responseCode
            if (code !in REDIRECTS) return http
            val location = http.getHeaderField("Location") ?: throw Failure(Problem.SERVER)
            http.disconnect()
            url = try { URL(url, location) } catch (e: IOException) { throw Failure(Problem.SERVER) }
        }
        throw Failure(Problem.SERVER)
    }

    /** A small file, whole. */
    fun small(url: URL, maxBytes: Int): ByteArray {
        val http = request(url)
        try {
            val code = http.responseCode
            if (code == 408 || code == 429 || code >= 500) throw Failure(Problem.SERVER_BUSY)
            if (code != HttpURLConnection.HTTP_OK) throw Failure(Problem.SERVER)
            val bytes = ByteArrayOutputStream()
            http.inputStream.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    checkStopped()
                    val n = input.read(buffer)
                    if (n < 0) break
                    bytes.write(buffer, 0, n)
                    if (bytes.size() > maxBytes) throw Failure(Problem.SERVER)
                }
            }
            return bytes.toByteArray()
        } finally {
            http.disconnect()
        }
    }

    private companion object {
        const val MAX_REDIRECTS = 5
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}
