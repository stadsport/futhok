package dev.flowtype.models

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Why a download stopped. */
enum class Problem {
    /** No connection, or it broke. Trying again later may work. */
    NETWORK,
    /** The server is busy or broken. Trying again later may work. */
    SERVER_BUSY,
    /** The server does not have the file, or offers a different one. */
    SERVER,
    /** The file's contents do not match the signed list. It was deleted. */
    BAD_FILE,
    NO_SPACE,
    /** This FlowType has no usable list of models. */
    NO_LIST;

    val passing: Boolean get() = this == NETWORK || this == SERVER_BUSY
}

/**
 * Downloads one file of a signed manifest into [folder], named by its SHA-256. An unfinished file
 * keeps the name with ".part" and is continued next time. A file without ".part" has always had
 * its size and hash checked.
 */
internal class FileFetcher(
    private val folder: File,
    private val web: Web,
) {
    sealed interface Result {
        data object Done : Result
        data object Stopped : Result
        data class Failed(val problem: Problem) : Result
    }

    /** Ends a running [fetch] soon, from any thread, and any later one at once. */
    fun stop() = web.stop()

    fun complete(file: ModelManifest.ModelFile) = File(folder, file.sha256)
    fun partial(file: ModelManifest.ModelFile) = File(folder, "${file.sha256}.part")

    /** How much of [file] is here, finished or not. */
    fun present(file: ModelManifest.ModelFile): Long =
        if (complete(file).exists()) file.size else partial(file).length().coerceAtMost(file.size)

    /** [progress] gets the bytes of this file that are here. */
    fun fetch(file: ModelManifest.ModelFile, progress: (Long) -> Unit = {}): Result = try {
        if (complete(file).let { it.exists() && it.length() != file.size }) complete(file).delete() // damaged since
        if (!complete(file).exists()) {
            folder.mkdirs()
            val continued = partial(file).length() > 0
            // A crash can leave a damaged end on an unfinished file. Start it over once.
            if (!attempt(file, progress) && !(continued && attempt(file, progress))) throw Web.Failure(Problem.BAD_FILE)
        }
        Result.Done
    } catch (e: Web.Stopped) {
        Result.Stopped
    } catch (e: Web.Failure) {
        if (web.stopped) Result.Stopped else Result.Failed(e.problem)
    } catch (e: IOException) {
        when {
            web.stopped -> Result.Stopped
            folder.usableSpace < LOW_SPACE -> Result.Failed(Problem.NO_SPACE)
            else -> Result.Failed(Problem.NETWORK)
        }
    }

    /** Whether the finished file is the right one; if not, it is deleted. */
    private fun attempt(file: ModelManifest.ModelFile, progress: (Long) -> Unit): Boolean {
        val part = partial(file)
        if (part.length() > file.size) part.delete()
        val digest = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(BUFFER)
        if (part.exists()) part.inputStream().use { input ->
            while (true) {
                web.checkStopped()
                progress(part.length()) // large files take a while to read again
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        var here = part.length()
        progress(here)
        if (here < file.size) {
            val http = web.request(URL(file.url), here)
            try {
                val from = start(http, here, file.size)
                if (from == 0L) {
                    digest.reset()
                    here = 0
                }
                FileOutputStream(part, from > 0).use { output ->
                    http.inputStream.use { input ->
                        while (true) {
                            web.checkStopped()
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (here + n > file.size) {
                                part.delete()
                                throw Web.Failure(Problem.SERVER)
                            }
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            here += n
                            progress(here)
                        }
                    }
                    output.fd.sync()
                }
            } finally {
                http.disconnect()
            }
            if (here < file.size) throw Web.Failure(Problem.NETWORK) // the connection ended early
        }
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        if (hash != file.sha256) {
            part.delete()
            return false
        }
        if (!part.renameTo(complete(file))) throw IOException("could not rename")
        return true
    }

    /** The position the server's reply starts at: [from], or 0 when it sends the whole file. */
    private fun start(http: HttpURLConnection, from: Long, size: Long): Long {
        val code = http.responseCode
        return when {
            code == HttpURLConnection.HTTP_OK -> {
                val length = http.contentLengthLong
                if (length >= 0 && length != size) throw Web.Failure(Problem.SERVER)
                0
            }
            code == HttpURLConnection.HTTP_PARTIAL -> {
                val range = CONTENT_RANGE.matchEntire(http.getHeaderField("Content-Range").orEmpty())
                if (range == null || range.groupValues[1].toLong() != from || range.groupValues[2].toLong() != size) {
                    throw Web.Failure(Problem.SERVER)
                }
                from
            }
            code == 408 || code == 429 || code >= 500 -> throw Web.Failure(Problem.SERVER_BUSY)
            else -> throw Web.Failure(Problem.SERVER)
        }
    }

    private companion object {
        const val BUFFER = 256 * 1024
        const val LOW_SPACE = 1024L * 1024
        val CONTENT_RANGE = Regex("""bytes (\d{1,18})-\d{1,18}/(\d{1,18})""")
    }
}
